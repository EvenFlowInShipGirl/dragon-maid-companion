package com.example.dragonmaid.petrification;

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
public final class BasicDragonPetrification {
    public static final String MARKER = "DragonMaidPetrification";
    private static final Logger LOGGER = LogUtils.getLogger();
    private record Pending(EntityDragonBase dragon, UUID token, CompoundTag snapshot) {}
    private static final Map<EntityStoneStatue, Pending> PENDING = new WeakHashMap<>();
    private static final ThreadLocal<EntityDragonBase> RESTORING = new ThreadLocal<>();

    private BasicDragonPetrification() {}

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

    /** Independent stone custody used in the release without the recall altar. */
    public static boolean addStatue(Level world, Entity entity) {
        Pending pending = entity instanceof EntityStoneStatue statue ? PENDING.remove(statue) : null;
        if (pending == null) return world.addFreshEntity(entity);
        if (!(world instanceof ServerLevel level) || pending.snapshot() == null || pending.dragon().isRemoved()) return false;
        EntityDragonBase dragon = pending.dragon();
        PetrificationLedger ledger = PetrificationLedger.get(level);
        if (ledger.active(dragon.getUUID()) || !ledger.reserve(dragon.getUUID())) return false;
        PetrificationLedger.Entry previous = ledger.entry(dragon.getUUID());
        boolean committed = false;
        try {
            if (!level.addFreshEntity(entity) || entity.isRemoved()) return false;
            ledger.capture(new PetrificationLedger.Entry(dragon.getUUID(), pending.token(),
                    ForgeRegistries.ENTITY_TYPES.getKey(dragon.getType()).toString(), pending.snapshot().copy(), true));
            dragon.ejectPassengers();
            dragon.stopRiding();
            dragon.remove(Entity.RemovalReason.DISCARDED);
            committed = true;
            DragonPosWorldData.get(level).removeDragon(dragon.getUUID());
            return true;
        } catch (RuntimeException ex) {
            if (committed || dragon.isRemoved()) {
                LOGGER.warn("Dragon {} transferred, but statue cleanup failed", dragon.getUUID(), ex);
                return true;
            }
            ledger.rollbackCapture(dragon.getUUID(), previous);
            if (!entity.isRemoved()) entity.discard();
            LOGGER.error("Could not petrify dragon {}; preserving the original", dragon.getUUID(), ex);
            return false;
        } finally { ledger.release(dragon.getUUID()); }
    }

    public static void preventDuplicateDragon(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof EntityDragonBase dragon) || RESTORING.get() == dragon) return;
        if (PetrificationLedger.get(level).active(dragon.getUUID())) event.setCanceled(true);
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
        if (entry == null || !entry.active() || !entry.token().equals(marker.getUUID("Token"))) return fail(player, "duplicate");
        if (!ledger.reserve(id)) return fail(player, "blocked");
        EntityDragonBase restored = null;
        boolean committed = false;
        try {
            for (ServerLevel dimension : level.getServer().getAllLevels()) {
                if (dimension.getEntity(id) != null) return fail(player, "blocked");
            }
            EntityType<?> type = EntityType.byString(entry.type()).orElse(null);
            Entity created = type == null ? null : type.create(level);
            if (!(created instanceof EntityDragonBase dragon)) return fail(player, "corrupt");
            restored = dragon;
            dragon.load(entry.snapshot().copy());
            if (!id.equals(dragon.getUUID()) || !protects(dragon)) return fail(player, "corrupt");
            // load() already restored health using the saved/current form multipliers.
            dragon.moveTo(statue.getX(), statue.getY(), statue.getZ(), statue.getYRot(), 0);
            dragon.yBodyRot = dragon.yBodyRotO = dragon.yHeadRot = dragon.yHeadRotO = statue.getYRot();
            dragon.setDeltaMovement(Vec3.ZERO);
            dragon.fallDistance = 0;
            dragon.refreshDimensions();
            if (!clearSpace(level, dragon, dragon.getBoundingBox())) return fail(player, "blocked");
            RESTORING.set(dragon);
            boolean added;
            try { added = level.addFreshEntity(dragon); }
            finally { RESTORING.remove(); }
            if (!added || dragon.isRemoved()) return fail(player, "blocked");
            ledger.complete(entry);
            committed = true;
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
            if (!committed && restored != null && level.getEntity(id) == restored) restored.discard();
            if (!committed && !ledger.active(id)) ledger.capture(entry);
            if (restored != null && level.getEntity(id) != restored) restored.removeParts();
            ledger.release(id);
        }
    }

    /** Read the saved statue body once; the native item otherwise overwrites it with the outer item tag. */
    public static InteractionResult placeStatue(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || player.isSpectator() || context.getClickedFace() != Direction.UP) return InteractionResult.FAIL;
        if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.FAIL;
        ItemStack stack = context.getItemInHand();
        if (stack.isEmpty() || player.getItemInHand(context.getHand()) != stack) return InteractionResult.FAIL;
        CompoundTag nbt = stack.getOrCreateTag().getCompound("IAFStoneStatueNBT");
        CompoundTag marker = nbt.getCompound("StatueEntityTag").getCompound(MARKER);
        if (!marker.hasUUID("Dragon") || !marker.hasUUID("Token")) return fail(player, "corrupt");
        PetrificationLedger.Entry entry = PetrificationLedger.get(level).entry(marker.getUUID("Dragon"));
        if (entry == null || !entry.active() || !entry.token().equals(marker.getUUID("Token"))) return fail(player, "duplicate");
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
        if (!clearSpace(level, statue, box) || !level.addFreshEntity(statue) || statue.isRemoved()) return fail(player, "blocked");
        consumePlacedStatue(player, context.getHand(), stack);
        return InteractionResult.CONSUME;
    }

    /** The legacy statue item represents one actual dragon, even in creative mode. */
    public static void consumePlacedStatue(Player player, InteractionHand hand, ItemStack original) {
        ItemStack remainder = original.copy();
        remainder.shrink(1);
        // Creative's ServerPlayerGameMode restores the count of the object passed to useOn.
        // Replacing the held stack keeps that restoration from reviving the consumed item.
        player.setItemInHand(hand, remainder);
        player.getInventory().setChanged();
    }

    public static void serverStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        PENDING.entrySet().removeIf(e -> e.getValue().dragon().level() instanceof ServerLevel level
                && level.getServer() == event.getServer());
        RESTORING.remove();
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
