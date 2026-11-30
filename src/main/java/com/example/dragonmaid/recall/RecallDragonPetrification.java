package com.example.dragonmaid.recall;

import com.example.dragonmaid.petrification.PetrificationLedger;
import com.example.dragonmaid.petrification.DragonDepetrifiedEvent;
import com.example.dragonmaid.petrification.BasicDragonPetrification;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityStoneStatue;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.world.DragonPosWorldData;
import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

/** Server-side transfer between an eligible dragon and the original IAF stone statue. */
public final class RecallDragonPetrification {
    public static final String MARKER = "DragonMaidPetrification";
    private static final Logger LOGGER = LogUtils.getLogger();
    private record Pending(EntityDragonBase dragon, UUID token, CompoundTag snapshot) {}
    private static final Map<EntityStoneStatue, Pending> PENDING = new WeakHashMap<>();
    private static final ThreadLocal<EntityDragonBase> RESTORING = new ThreadLocal<>();
    private static final Map<EntityStoneStatue, ServerLevel> JOINED = new WeakHashMap<>();

    private RecallDragonPetrification() {}

    public static boolean isRestoring(EntityDragonBase dragon) { return RESTORING.get() == dragon; }

    /** Deliberately independent of isRemoved: the gorgon calls remove again after the transfer. */
    public static boolean protects(Entity entity) {
        return entity instanceof EntityDragonBase dragon && isEligibleDragon(dragon);
    }

    /** Shared capture/restoration rule; wild humanoids are supported without spawning or taming them. */
    public static boolean isEligibleDragon(EntityDragonBase dragon) {
        boolean owned = dragon.isTame() && dragon.getOwnerUUID() != null;
        boolean wildHumanoid = !dragon.isTame() && dragon.getOwnerUUID() == null
                && DragonForms.isHumanoid(dragon);
        return (owned || wildHumanoid) && !DragonForms.state(dragon).dragonmaid$isExecuted()
                && (!dragon.isModelDead() || HumanoidLife.isInjured(dragon));
    }

    public static EntityStoneStatue buildStatue(LivingEntity target) {
        EntityStoneStatue statue = EntityStoneStatue.buildStatueEntity(target);
        if (!protects(target) || !(target.level() instanceof ServerLevel)) return statue;
        EntityDragonBase dragon = (EntityDragonBase) target;
        UUID token = UUID.randomUUID();
        CompoundTag snapshot = null;
        try {
            snapshot = dragon.saveWithoutId(new CompoundTag());
            // Riders are detached, never recreated from the dragon's snapshot.
            snapshot.remove("Passengers");
            CompoundTag trapped = snapshot.copy();
            CompoundTag marker = new CompoundTag();
            marker.putUUID("Dragon", dragon.getUUID());
            marker.putUUID("Token", token);
            marker.putInt("Version", 1);
            trapped.put(MARKER, marker);
            statue.setTrappedTag(trapped);
        } catch (RuntimeException ex) {
            LOGGER.error("Could not preserve dragon {} for petrification; keeping the dragon", dragon.getUUID(), ex);
        }
        PENDING.put(statue, new Pending(dragon, token, snapshot));
        return statue;
    }

    public static boolean addStatue(Level world, Entity entity) {
        Pending pending = entity instanceof EntityStoneStatue statue ? PENDING.remove(statue) : null;
        if (pending == null) return world.addFreshEntity(entity);
        if (!(world instanceof ServerLevel level) || pending.snapshot() == null
                || pending.dragon().isRemoved()) return false;
        EntityDragonBase dragon = pending.dragon();
        PetrificationLedger ledger = PetrificationLedger.get(level);
        if (ledger.active(dragon.getUUID()) || !ledger.reserve(dragon.getUUID())) return false;
        PetrificationLedger.Entry previous = ledger.entry(dragon.getUUID());
        RecallLedger recall = RecallLedger.get(level);
        boolean owned = dragon.getOwnerUUID() != null;
        boolean recallReserved = false;
        RecallLedger.Transfer transfer = null;
        boolean committed = false;
        try {
            if (owned) {
                RecallLedger.Entry identity = recall.observe(dragon);
                if (identity == null || identity.state() != RecallLedger.State.WORLD
                        || !RecallTracking.matches(dragon, identity)) return false;
                recallReserved = recall.reserve(dragon.getUUID());
                if (!recallReserved) return false;
                CompoundTag outer = entity.saveWithoutId(new CompoundTag());
                outer.putString("id", ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()).toString());
                transfer = recall.prepareTransfer(dragon.getUUID(), RecallLedger.State.STONE,
                        level.dimension().location().toString(), entity.blockPosition(), entity.getUUID(), outer);
                stampRecallStatue((EntityStoneStatue) entity, transfer.after());
            }
            ledger.capture(new PetrificationLedger.Entry(dragon.getUUID(), pending.token(),
                    ForgeRegistries.ENTITY_TYPES.getKey(dragon.getType()).toString(), pending.snapshot().copy(), true));
            if (owned) ledger.flush();
            if (!level.addFreshEntity(entity) || entity.isRemoved()) throw new IllegalStateException("Statue rejected");
            if (transfer != null) RecallPersistence.checkpoint(level, transfer.after());
            else {
                RecallPersistence.saveEntityChunk(level, entity.chunkPosition());
                ledger.flush();
            }
            dragon.ejectPassengers();
            dragon.stopRiding();
            // A transfer, not a death: keep native armor, accessories and storage inside the snapshot.
            dragon.remove(Entity.RemovalReason.DISCARDED);
            if (!dragon.isRemoved()) throw new IllegalStateException("Petrified dragon was not removed");
            if (transfer != null) recall.commitTransfer(transfer);
            committed = true;
            DragonPosWorldData.get(level).removeDragon(dragon.getUUID());
            return true;
        } catch (RuntimeException ex) {
            if (committed || dragon.isRemoved()) {
                if (transfer != null && recall.pending(dragon.getUUID()) != null) {
                    try { recall.commitTransfer(transfer); } catch (RuntimeException suppressed) { ex.addSuppressed(suppressed); }
                }
                LOGGER.warn("Dragon {} was transferred, but petrification cleanup failed", dragon.getUUID(), ex);
                return true;
            }
            if (!entity.isRemoved()) {
                try { entity.discard(); } catch (RuntimeException suppressed) { ex.addSuppressed(suppressed); }
            }
            if (!entity.isRemoved()) {
                // Keep the after-generation and both durable snapshots while cleanup is uncertain.
                LOGGER.error("Could not remove failed petrification target; preserving pending transfer", ex);
                return false;
            }
            ledger.rollbackCapture(dragon.getUUID(), previous);
            try { ledger.flush(); } catch (RuntimeException suppressed) { ex.addSuppressed(suppressed); }
            if (transfer != null && recall.pending(dragon.getUUID()) != null) {
                try { recall.rollbackTransfer(transfer); } catch (RuntimeException suppressed) { ex.addSuppressed(suppressed); }
            }
            LOGGER.error("Could not transfer dragon {}; preserving the original", dragon.getUUID(), ex);
            return false;
        } finally {
            ledger.release(dragon.getUUID());
            if (recallReserved) recall.release(dragon.getUUID());
        }
    }

    public static void preventDuplicateDragon(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (event.getEntity() instanceof EntityStoneStatue statue) {
            CompoundTag marker = statue.getTrappedTag().getCompound(MARKER);
            if (!marker.hasUUID("Dragon") || !marker.hasUUID("Token")) return;
            UUID id = marker.getUUID("Dragon");
            RecallLedger recall = RecallLedger.get(level);
            RecallLedger.Entry tracked = recall.entry(id);
            if (tracked != null) {
                if (tracked.state() != RecallLedger.State.STONE || !statue.getUUID().equals(tracked.holder())
                        || !RecallTracking.matches(statue, tracked)) { event.setCanceled(true); return; }
                repairPreparedPetrification(statue, tracked);
            }
            PetrificationLedger.Entry petrified = PetrificationLedger.get(level).entry(id);
            if (petrified == null || !petrified.active() || !petrified.token().equals(marker.getUUID("Token"))) {
                event.setCanceled(true); return;
            }
            if (tracked == null && petrified.snapshot().hasUUID("Owner")) {
                tracked = recall.observeStone(id, petrified.snapshot().getUUID("Owner"), petrified.type(), petrified.snapshot(), statue);
                stampRecallStatue(statue, tracked);
            }
            JOINED.put(statue, level);
            return;
        }
        if (!(event.getEntity() instanceof EntityDragonBase dragon) || RESTORING.get() == dragon) return;
        // Includes an old entity chunk loaded after capture; it must not coexist with its live statue record.
        PetrificationLedger ledger = PetrificationLedger.get(level);
        if (ledger.active(dragon.getUUID())) {
            RecallLedger.Entry tracked = RecallLedger.get(level).entry(dragon.getUUID());
            if (tracked != null && tracked.state() == RecallLedger.State.WORLD && RecallTracking.matches(dragon, tracked)) {
                ledger.complete(ledger.entry(dragon.getUUID()));
                ledger.flush();
            } else event.setCanceled(true);
        }
    }

    public static InteractionResult restore(Player player, InteractionHand hand, EntityStoneStatue statue) {
        if (player.level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player.level() instanceof ServerLevel level) || statue.level() != level || statue.isRemoved()
                || player.isSpectator() || !player.getItemInHand(hand).is(ModItems.PETRIFICATION_REMEDY.get())
                || !inReach(player, statue)) return InteractionResult.FAIL;
        CompoundTag marker = statue.getTrappedTag().getCompound(MARKER);
        if (!statue.getTrappedTag().contains(MARKER, Tag.TAG_COMPOUND)) {
            return fail(player, (statue.getTrappedEntityType() == IafEntityRegistry.FIRE_DRAGON.get()
                    || statue.getTrappedEntityType() == IafEntityRegistry.ICE_DRAGON.get()
                    || statue.getTrappedEntityType() == IafEntityRegistry.LIGHTNING_DRAGON.get()) ? "legacy" : "unsupported");
        }
        if (!marker.hasUUID("Dragon") || !marker.hasUUID("Token")) return fail(player, "corrupt");
        UUID id = marker.getUUID("Dragon");
        PetrificationLedger ledger = PetrificationLedger.get(level);
        PetrificationLedger.Entry entry = ledger.entry(id);
        if (entry == null || !entry.active() || !entry.token().equals(marker.getUUID("Token")))
            return fail(player, "duplicate");
        RecallLedger recall = RecallLedger.get(level);
        RecallLedger.Entry tracked = recall.entry(id);
        if (tracked == null && entry.snapshot().hasUUID("Owner")) {
            tracked = recall.observeStone(id, entry.snapshot().getUUID("Owner"), entry.type(), entry.snapshot(), statue);
            stampRecallStatue(statue, tracked);
        }
        if (tracked != null && !validRecallStatue(statue, tracked)) return fail(player, "duplicate");
        if (!ledger.reserve(id)) return fail(player, "blocked");
        EntityDragonBase restored = null;
        boolean committed = false;
        boolean targetInsertionAttempted = false;
        boolean recallReserved = false;
        RecallLedger.Transfer transfer = null;
        try {
            if (tracked != null) {
                recallReserved = recall.reserve(id);
                if (!recallReserved) return fail(player, "blocked");
            }
            for (ServerLevel dimension : level.getServer().getAllLevels()) {
                if (dimension.getEntity(id) != null) return fail(player, "blocked");
            }
            EntityType<?> type = EntityType.byString(entry.type()).orElse(null);
            Entity created = type == null ? null : type.create(level);
            if (!(created instanceof EntityDragonBase dragon)) return fail(player, "corrupt");
            restored = dragon;
            dragon.load(entry.snapshot().copy());
            if (statue.getTrappedTag().contains("Hunger", Tag.TAG_INT)) dragon.setHunger(statue.getTrappedTag().getInt("Hunger"));
            if (!id.equals(dragon.getUUID()) || !protects(dragon)) return fail(player, "corrupt");
            // load() already restored health using the saved/current form multipliers.
            dragon.moveTo(statue.getX(), statue.getY(), statue.getZ(), statue.getYRot(), 0);
            dragon.yBodyRot = dragon.yBodyRotO = dragon.yHeadRot = dragon.yHeadRotO = statue.getYRot();
            dragon.setDeltaMovement(Vec3.ZERO);
            dragon.fallDistance = 0;
            dragon.refreshDimensions();
            if (!clearSpace(level, dragon, dragon.getBoundingBox())) return fail(player, "blocked");
            if (tracked != null) {
                CompoundTag snapshot = dragon.saveWithoutId(new CompoundTag());
                snapshot.putString("id", entry.type());
                transfer = recall.prepareTransfer(id, RecallLedger.State.WORLD, level.dimension().location().toString(),
                        dragon.blockPosition(), id, snapshot);
                RecallTracking.stamp(dragon, transfer.after());
            }
            RESTORING.set(dragon);
            boolean added;
            try { targetInsertionAttempted = true; added = level.addFreshEntity(dragon); }
            finally { RESTORING.remove(); }
            if (!added || dragon.isRemoved()) return fail(player, "blocked");
            if (transfer != null) {
                recall.commitTransfer(transfer);
                committed = true;
            } else RecallPersistence.saveEntityChunk(level, dragon.chunkPosition());
            ledger.complete(entry);
            ledger.flush();
            committed = true;
            // After this point the live dragon is authoritative and the old token can never be reused.
            if (!player.getAbilities().instabuild) player.getItemInHand(hand).shrink(1);
            statue.discard();
            notifyRestored(player, dragon);
            DragonPosWorldData.get(level).addDragon(id, dragon.blockPosition());
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, dragon.getX(), dragon.getY() + 0.7,
                    dragon.getZ(), 12, 0.4, 0.5, 0.4, 0);
            level.playSound(null, dragon.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1, 1);
            player.displayClientMessage(Component.translatable("message.dragonmaid.petrification.success"), true);
            return InteractionResult.CONSUME;
        } catch (RuntimeException ex) {
            if (committed) {
                if (!statue.isRemoved()) statue.discard();
                LOGGER.warn("Dragon {} restored; a post-restoration notification or cleanup failed", id, ex);
                return InteractionResult.CONSUME;
            }
            LOGGER.error("Could not restore petrified dragon {}", id, ex);
            return fail(player, "corrupt");
        } finally {
            RESTORING.remove();
            boolean targetGone = restored == null || !targetInsertionAttempted || restored.isRemoved();
            if (!committed && !targetGone) {
                // addFreshEntity can accept an entity before the UUID lookup indexes it. The
                // candidate itself, not the index, determines whether rollback is safe.
                try { restored.discard(); }
                catch (RuntimeException ex) { LOGGER.error("Could not remove failed stone restoration target", ex); }
                targetGone = restored.isRemoved();
            }
            if (!committed) {
                if (!ledger.active(id)) {
                    ledger.capture(entry);
                    try { ledger.flush(); } catch (RuntimeException ex) { LOGGER.error("Could not retain stone identity", ex); }
                }
                if (targetGone && transfer != null && recall.pending(id) != null) {
                    try { recall.rollbackTransfer(transfer); } catch (RuntimeException ex) { LOGGER.error("Could not roll back stone restoration", ex); }
                }
            }
            // Unregistered candidates may have created multipart children while reading their age/form.
            if (restored != null && !targetInsertionAttempted) restored.removeParts();
            ledger.release(id);
            if (recallReserved) recall.release(id);
        }
    }

    /** Native IAF placement reads the outer item tag a second time; managed statues only read the nested data. */
    public static InteractionResult placeStatue(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || context.getClickedFace() != Direction.UP) return InteractionResult.FAIL;
        if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.FAIL;
        ItemStack stack = context.getItemInHand();
        if (stack.isEmpty() || player.getItemInHand(context.getHand()) != stack) return InteractionResult.FAIL;
        CompoundTag nbt = stack.getOrCreateTag().getCompound("IAFStoneStatueNBT");
        CompoundTag marker = nbt.getCompound("StatueEntityTag").getCompound(MARKER);
        if (!marker.hasUUID("Dragon") || !marker.hasUUID("Token")) return fail(player, "corrupt");
        PetrificationLedger.Entry entry = PetrificationLedger.get(level).entry(marker.getUUID("Dragon"));
        if (entry == null || !entry.active() || !entry.token().equals(marker.getUUID("Token")))
            return fail(player, "duplicate");
        RecallLedger recall = RecallLedger.get(level);
        RecallLedger.Entry tracked = recall.entry(entry.dragon());
        if (tracked != null && (tracked.state() != RecallLedger.State.STONE || !markerMatches(marker, tracked)))
            return fail(player, "duplicate");
        if (tracked != null) for (ServerLevel dimension : level.getServer().getAllLevels()) {
            Entity existing = dimension.getEntity(tracked.holder());
            if (existing != null && !existing.isRemoved() && RecallTracking.matches(existing, tracked))
                return fail(player, "blocked");
        }
        EntityStoneStatue statue = IafEntityRegistry.STONE_STATUE.get().create(level);
        if (statue == null) return fail(player, "blocked");
        statue.readAdditionalSaveData(nbt);
        statue.setTrappedEntityTypeString(entry.type());
        float yaw = player.getYRot() + 180;
        statue.moveTo(context.getClickedPos().getX() + 0.5, context.getClickedPos().getY() + 1,
                context.getClickedPos().getZ() + 0.5, yaw, 0);
        statue.yBodyRot = statue.yBodyRotO = statue.yHeadRot = statue.yHeadRotO = yaw;
        statue.setCrackAmount(0);
        double radius = statue.getTrappedWidth() / 2.0;
        AABB box = new AABB(statue.getX() - radius, statue.getY(), statue.getZ() - radius,
                statue.getX() + radius, statue.getY() + statue.getTrappedHeight(), statue.getZ() + radius);
        if (!clearSpace(level, statue, box)) return fail(player, "blocked");
        if (tracked == null && entry.snapshot().hasUUID("Owner")) {
            tracked = recall.observeStone(entry.dragon(), entry.snapshot().getUUID("Owner"), entry.type(), entry.snapshot(), statue);
            stampRecallStatue(statue, tracked);
            // If placement later rolls back, the original legacy item must retain the newly
            // imported credential so the player can retry it without going to an altar.
            marker.putLong("RecallGeneration", tracked.generation());
            marker.putUUID("RecallToken", tracked.token());
            nbt.getCompound("StatueEntityTag").put(MARKER, marker);
            stack.getOrCreateTag().put("IAFStoneStatueNBT", nbt);
        }
        boolean reserved = tracked != null && recall.reserve(entry.dragon());
        if (tracked != null && !reserved) return fail(player, "blocked");
        RecallLedger.Transfer transfer = null;
        boolean committed = false;
        try {
            if (tracked != null) {
                CompoundTag outer = statue.saveWithoutId(new CompoundTag());
                outer.putString("id", ForgeRegistries.ENTITY_TYPES.getKey(statue.getType()).toString());
                transfer = recall.prepareTransfer(entry.dragon(), RecallLedger.State.STONE,
                        level.dimension().location().toString(), statue.blockPosition(), statue.getUUID(), outer);
                stampRecallStatue(statue, transfer.after());
            }
            if (!level.addFreshEntity(statue) || statue.isRemoved()) throw new IllegalStateException("Statue placement rejected");
            if (transfer != null) recall.commitTransfer(transfer);
            else RecallPersistence.saveEntityChunk(level, statue.chunkPosition());
            committed = true;
            BasicDragonPetrification.consumePlacedStatue(player, context.getHand(), stack);
            if (tracked != null) {
                recall.observeStone(entry.dragon(), tracked.owner(), entry.type(), entry.snapshot(), statue);
                recall.flush();
            }
            return InteractionResult.CONSUME;
        } catch (RuntimeException ex) {
            if (committed) return InteractionResult.CONSUME;
            if (!statue.isRemoved()) {
                try { statue.discard(); } catch (RuntimeException suppressed) { ex.addSuppressed(suppressed); }
            }
            if (statue.isRemoved() && transfer != null && recall.pending(entry.dragon()) != null) {
                try { recall.rollbackTransfer(transfer); } catch (RuntimeException suppressed) { ex.addSuppressed(suppressed); }
            }
            LOGGER.error("Could not place managed dragon statue", ex);
            return fail(player, "blocked");
        } finally { if (reserved) recall.release(entry.dragon()); }
    }

    /** The marker survives IAF's statue item, which omits outer ForgeData when picked up. */
    public static void stampRecallStatue(EntityStoneStatue statue, RecallLedger.Entry entry) {
        RecallTracking.stamp(statue, entry);
        CompoundTag trapped = statue.getTrappedTag().copy();
        CompoundTag marker = trapped.getCompound(MARKER);
        marker.putLong("RecallGeneration", entry.generation());
        marker.putUUID("RecallToken", entry.token());
        trapped.put(MARKER, marker);
        statue.setTrappedTag(trapped);
    }

    private static boolean markerMatches(CompoundTag marker, RecallLedger.Entry entry) {
        return marker.hasUUID("RecallToken") && marker.getUUID("RecallToken").equals(entry.token())
                && marker.getLong("RecallGeneration") == entry.generation();
    }

    public static boolean validRecallStatue(EntityStoneStatue statue, RecallLedger.Entry entry) {
        if (!(statue.level() instanceof ServerLevel level) || entry.state() != RecallLedger.State.STONE
                || !statue.getUUID().equals(entry.holder()) || !RecallTracking.matches(statue, entry)) return false;
        CompoundTag marker = statue.getTrappedTag().getCompound(MARKER);
        if (!marker.hasUUID("Dragon") || !entry.dragon().equals(marker.getUUID("Dragon"))
                || !marker.hasUUID("Token") || !markerMatches(marker, entry)) return false;
        PetrificationLedger.Entry p = PetrificationLedger.get(level).entry(entry.dragon());
        return p != null && p.active() && p.token().equals(marker.getUUID("Token"))
                && p.snapshot().hasUUID("Owner") && entry.owner().equals(p.snapshot().getUUID("Owner"));
    }

    public static EntityStoneStatue createRecallStatue(ServerLevel level, RecallLedger.Entry entry) {
        if (entry.state() != RecallLedger.State.STONE || entry.snapshot().isEmpty()) return null;
        EntityStoneStatue statue = IafEntityRegistry.STONE_STATUE.get().create(level);
        if (statue == null) return null;
        statue.load(entry.snapshot().copy());
        statue.setUUID(entry.holder());
        stampRecallStatue(statue, entry);
        repairPreparedPetrification(statue, entry);
        return validRecallStatue(statue, entry) ? statue : null;
    }

    /** A capture's durable outer snapshot repairs the small gap before the petrification ledger write. */
    private static void repairPreparedPetrification(EntityStoneStatue statue, RecallLedger.Entry entry) {
        if (!(statue.level() instanceof ServerLevel level)) return;
        RecallLedger.Transfer pending = RecallLedger.get(level).pending(entry.dragon());
        if (pending == null || pending.before().state() != RecallLedger.State.WORLD
                || pending.after().state() != RecallLedger.State.STONE) return;
        CompoundTag trapped = statue.getTrappedTag();
        CompoundTag marker = trapped.getCompound(MARKER);
        if (!marker.hasUUID("Dragon") || !marker.hasUUID("Token") || !entry.dragon().equals(marker.getUUID("Dragon"))
                || !trapped.hasUUID("Owner") || !entry.owner().equals(trapped.getUUID("Owner"))) return;
        PetrificationLedger ledger = PetrificationLedger.get(level);
        PetrificationLedger.Entry p = ledger.entry(entry.dragon());
        if (p != null && p.active() && p.token().equals(marker.getUUID("Token"))) return;
        CompoundTag snapshot = trapped.copy(); snapshot.remove(MARKER);
        ledger.capture(new PetrificationLedger.Entry(entry.dragon(), marker.getUUID("Token"), entry.type(), snapshot, true));
        ledger.flush();
    }

    public static void prepareRecalledStatue(EntityStoneStatue statue) {
        if (!(statue.level() instanceof ServerLevel level)) return;
        CompoundTag marker = statue.getTrappedTag().getCompound(MARKER);
        if (!marker.hasUUID("Dragon")) return;
        RecallLedger recall = RecallLedger.get(level);
        RecallLedger.Entry tracked = recall.entry(marker.getUUID("Dragon"));
        if (tracked == null || !validRecallStatue(statue, tracked)) return;
        PetrificationLedger ledger = PetrificationLedger.get(level);
        PetrificationLedger.Entry p = ledger.entry(tracked.dragon());
        CompoundTag snapshot = p.snapshot().copy(); snapshot.putInt("Hunger", 50);
        ledger.capture(new PetrificationLedger.Entry(p.dragon(), p.token(), p.type(), snapshot, true));
        ledger.flush();
        recall.observeStone(p.dragon(), tracked.owner(), p.type(), snapshot, statue);
        recall.flush();
    }

    public static void statueMoved(net.minecraftforge.event.entity.EntityEvent.EnteringSection event) {
        if (event.didChunkChange() && event.getEntity() instanceof EntityStoneStatue statue
                && statue.level() instanceof ServerLevel level && statue.getTrappedTag().contains(MARKER)) JOINED.put(statue, level);
    }

    public static void finishStatueJoin(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        for (var task : new java.util.ArrayList<>(JOINED.entrySet())) {
            EntityStoneStatue statue = task.getKey(); ServerLevel level = task.getValue();
            if (level.getServer() != event.getServer()) continue;
            JOINED.remove(statue);
            if (statue.isRemoved() || level.getEntity(statue.getUUID()) != statue) continue;
            CompoundTag marker = statue.getTrappedTag().getCompound(MARKER);
            if (!marker.hasUUID("Dragon")) continue;
            RecallLedger recall = RecallLedger.get(level);
            RecallLedger.Entry tracked = recall.entry(marker.getUUID("Dragon"));
            if (tracked == null || recall.isReserved(tracked.dragon()) || !validRecallStatue(statue, tracked)) continue;
            try {
                RecallLedger.Transfer pending = recall.pending(tracked.dragon());
                if (pending != null) {
                    if (!RecallService.safeToFinalizeRecovery(event.getServer(), pending)) {
                        JOINED.put(statue, level);
                        continue;
                    }
                    recall.commitTransfer(pending);
                }
                PetrificationLedger.Entry p = PetrificationLedger.get(level).entry(tracked.dragon());
                recall.observeStone(tracked.dragon(), tracked.owner(), p.type(), p.snapshot(), statue);
                recall.flush();
            } catch (RuntimeException ex) { LOGGER.error("Could not checkpoint a managed statue", ex); }
        }
    }

    public static void serverStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        JOINED.entrySet().removeIf(e -> e.getValue().getServer() == event.getServer());
        PENDING.entrySet().removeIf(e -> e.getValue().dragon().level().getServer() == event.getServer());
    }

    private static boolean clearSpace(ServerLevel level, Entity entity, AABB box) {
        return box.minY >= level.getMinBuildHeight() && box.maxY <= level.getMaxBuildHeight()
                && level.getWorldBorder().isWithinBounds(box)
                && !level.getBlockCollisions(entity, box.deflate(0.0001)).iterator().hasNext();
    }

    private static boolean inReach(Player player, EntityStoneStatue statue) {
        Vec3 eye = player.getEyePosition();
        AABB box = statue.getBoundingBox();
        double x = Math.max(box.minX, Math.min(box.maxX, eye.x));
        double y = Math.max(box.minY, Math.min(box.maxY, eye.y));
        double z = Math.max(box.minZ, Math.min(box.maxZ, eye.z));
        return eye.distanceToSqr(x, y, z) <= 64;
    }

    /** Future relationship systems may observe a completed rescue; they cannot roll back the transfer. */
    private static void notifyRestored(Player player, EntityDragonBase dragon) {
        try {
            MinecraftForge.EVENT_BUS.post(new DragonDepetrifiedEvent(player, dragon));
        } catch (RuntimeException ex) {
            LOGGER.warn("Dragon {} restored, but a rescue listener failed", dragon.getUUID(), ex);
        }
    }

    private static InteractionResult fail(Player player, String reason) {
        player.displayClientMessage(Component.translatable("message.dragonmaid.petrification." + reason), true);
        return InteractionResult.FAIL;
    }
}
