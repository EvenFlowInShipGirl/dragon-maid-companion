package com.example.dragonmaid.recall;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.combat.HumanoidCombat;
import com.example.dragonmaid.combat.TailSweepSync;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.entity.EntityStoneStatue;
import com.github.alexthe666.iceandfire.world.DragonPosWorldData;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

/** On-demand recalls. The tick callback only visits requests that currently hold temporary tickets. */
public final class RecallService {
    public enum Status { SUCCESS, PENDING, FAILED }
    public record RequestResult(Status status, Component message) {}
    private record Pending(MinecraftServer server, UUID player, ResourceKey<Level> destination, BlockPos altar,
                           UUID dragon, int cost, ServerLevel source, ChunkPos chunk, int deadline,
                           RecallLedger.Transfer recovery, ServerLevel target, ChunkPos targetChunk) {}
    private static final Logger LOGGER = LogUtils.getLogger();
    private enum RecoverySafety { READY, ROLLED_BACK, WAIT }

    /** A source left alive by a failed rollback must never coexist with a restored snapshot. */
    private static boolean hasWorldSource(RecallLedger.Transfer transfer) {
        return (transfer.before().state() == RecallLedger.State.WORLD || transfer.before().state() == RecallLedger.State.STONE)
                && (transfer.after().state() == RecallLedger.State.WORLD || transfer.after().state() == RecallLedger.State.STONE);
    }

    public static boolean safeToFinalizeRecovery(MinecraftServer server, RecallLedger.Transfer transfer) {
        if (!hasWorldSource(transfer)) return true;
        RecallLedger.Entry before = transfer.before();
        ResourceKey<Level> sourceKey = dimension(before.dimension());
        ServerLevel source = sourceKey == null ? null : server.getLevel(sourceKey);
        if (source == null || !source.areEntitiesLoaded(new ChunkPos(before.pos()).toLong())) return false;
        UUID holder = before.state() == RecallLedger.State.STONE ? before.holder() : before.dragon();
        if (holder == null) return false;
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(holder);
            if (entity != null && !entity.isRemoved() && !RecallTracking.matches(entity, transfer.after())) return false;
        }
        return true;
    }

    private static RecoverySafety resolveWorldRecovery(MinecraftServer server, RecallLedger ledger, RecallLedger.Transfer transfer) {
        if (!hasWorldSource(transfer)) return RecoverySafety.READY;
        ResourceKey<Level> afterKey = dimension(transfer.after().dimension());
        ServerLevel afterLevel = afterKey == null ? null : server.getLevel(afterKey);
        if (afterLevel == null || !afterLevel.areEntitiesLoaded(new ChunkPos(transfer.after().pos()).toLong()))
            return RecoverySafety.WAIT;
        Entity source = findLoaded(server, transfer.before());
        if (source != null) {
            // Do not roll back if an accepted target is also loaded: both must be resolved safely.
            if (findLoaded(server, transfer.after()) != null) return RecoverySafety.WAIT;
            ledger.rollbackTransfer(transfer);
            return RecoverySafety.ROLLED_BACK;
        }
        return safeToFinalizeRecovery(server, transfer) ? RecoverySafety.READY : RecoverySafety.WAIT;
    }

    private static RecoverySafety resolveVoidRecovery(MinecraftServer server, RecallLedger ledger, RecallLedger.Transfer transfer) {
        Entity source = findLoaded(server, transfer.before());
        if (source != null) {
            ledger.rollbackTransfer(transfer);
            return RecoverySafety.ROLLED_BACK;
        }
        ResourceKey<Level> key = dimension(transfer.before().dimension());
        ServerLevel level = key == null ? null : server.getLevel(key);
        if (level == null || !level.areEntitiesLoaded(new ChunkPos(transfer.before().pos()).toLong())) return RecoverySafety.WAIT;
        for (ServerLevel dimension : server.getAllLevels()) {
            Entity entity = dimension.getEntity(transfer.before().dragon());
            if (entity != null && !entity.isRemoved()) return RecoverySafety.WAIT;
        }
        return RecoverySafety.READY;
    }
    private static final ResourceLocation ALTAR = new ResourceLocation(DragonMaid.MODID, "dragon_recall_altar");
    private static final TicketType<UUID> LOAD_TICKET = TicketType.create("dragonmaid_recall", Comparator.<UUID>naturalOrder());
    private static final Map<UUID, Pending> WAITING = new HashMap<>();
    private static BiConsumer<ServerPlayer, RequestResult> completion = (player, result) -> {};

    private RecallService() {}

    public static void setCompletionListener(BiConsumer<ServerPlayer, RequestResult> listener) {
        completion = java.util.Objects.requireNonNull(listener);
    }

    public static void cancel(ServerPlayer player) {
        for (Pending pending : new ArrayList<>(WAITING.values()))
            if (pending.server() == player.server && pending.player().equals(player.getUUID())) finishPending(pending);
    }

    /** The owner index is the only list source. No chunks/entities are scanned to open a menu. */
    public static List<RecallLedger.Entry> query(ServerPlayer player, int page, int pageSize) {
        int size = Math.max(1, Math.min(64, pageSize));
        List<RecallLedger.Entry> owned = RecallLedger.get(player.serverLevel()).owned(player.getUUID());
        long offset = (long) Math.max(0, page) * size;
        if (offset >= owned.size()) return List.of();
        return List.copyOf(owned.subList((int) offset, Math.min(owned.size(), (int) offset + size)));
    }

    /** -1 means the player has no available identity. Cost must be confirmed again if it changes. */
    public static int quote(ServerPlayer player, BlockPos altar, UUID dragon) {
        return quoteDetails(player, altar, dragon).cost();
    }

    /** Resolve location once for both the quoted price and its displayed distance. */
    public static RecallQuote quoteDetails(ServerPlayer player, BlockPos altar, UUID dragon) {
        RecallLedger.Entry entry = RecallLedger.get(player.serverLevel()).entry(dragon);
        if (!owned(player, entry)) return RecallQuote.unknown(-1);
        Entity live = findLoaded(player.server, entry);
        ResourceKey<Level> dimension = live == null ? dimension(entry.dimension()) : live.level().dimension();
        if (dimension == null) return RecallQuote.unknown(RecallCosts.isFree(player) ? 0 : -1);
        BlockPos source = live == null ? entry.pos() : live.blockPosition();
        int cost = RecallCosts.isFree(player) ? 0 : RecallCosts.quote(player.serverLevel(), altar, dimension, source);
        return RecallQuote.at(cost, altar, player.serverLevel().dimension(), dimension, source, live == null);
    }

    public static RequestResult request(ServerPlayer player, BlockPos altar, UUID dragon, int quotedCost) {
        RequestResult invalid = checkAltar(player, player.serverLevel(), altar);
        if (invalid != null) return invalid;
        RecallLedger ledger = RecallLedger.get(player.serverLevel());
        RecallLedger.Entry entry = ledger.entry(dragon);
        if (!owned(player, entry)) return fail("not_owned");
        if (WAITING.containsKey(dragon) || WAITING.values().stream().anyMatch(p -> p.player().equals(player.getUUID())))
            return fail("busy");
        int price = quote(player, altar, dragon);
        if (price < 0) return fail("unavailable");
        if (price != quotedCost) return fail("price_changed", price);
        if (RecallCosts.availablePoints(player) < price) return fail("insufficient_xp", price);
        RecallLedger.Transfer recovery = ledger.pending(dragon);
        boolean reserved = recovery == null ? ledger.reserve(dragon) : ledger.reserveRecovery(dragon);
        if (!reserved) return fail("busy");
        boolean deferred = false;
        try {
            if (recovery != null && entry.state() == RecallLedger.State.VOID
                    && recovery.before().state() == RecallLedger.State.WORLD) {
                RecoverySafety safety = resolveVoidRecovery(player.server, ledger, recovery);
                if (safety == RecoverySafety.WAIT) {
                    ResourceKey<Level> key = dimension(recovery.before().dimension());
                    ServerLevel source = key == null ? null : player.server.getLevel(key);
                    if (source == null) return fail("missing");
                    ChunkPos chunk = new ChunkPos(recovery.before().pos());
                    source.getChunkSource().addRegionTicket(LOAD_TICKET, chunk, 2, dragon);
                    WAITING.put(dragon, new Pending(player.server, player.getUUID(), player.level().dimension(), altar.immutable(),
                            dragon, price, source, chunk, player.server.getTickCount() + RecallConfig.LOAD_TIMEOUT_TICKS.get(), recovery, null, null));
                    deferred = true;
                    return result(Status.PENDING, "loading");
                }
                if (safety == RecoverySafety.READY) ledger.commitTransfer(recovery);
                recovery = null;
                entry = ledger.entry(dragon);
            }
            if (recovery != null && hasWorldSource(recovery)) {
                RecoverySafety safety = resolveWorldRecovery(player.server, ledger, recovery);
                if (safety == RecoverySafety.ROLLED_BACK) {
                    recovery = null;
                    entry = ledger.entry(dragon);
                } else if (safety == RecoverySafety.WAIT) {
                    ResourceKey<Level> key = dimension(recovery.before().dimension());
                    ServerLevel source = key == null ? null : player.server.getLevel(key);
                    if (source == null) return fail("missing");
                    ChunkPos chunk = new ChunkPos(recovery.before().pos());
                    source.getChunkSource().addRegionTicket(LOAD_TICKET, chunk, 2, dragon);
                    ResourceKey<Level> targetKey = dimension(recovery.after().dimension());
                    ServerLevel target = targetKey == null ? null : player.server.getLevel(targetKey);
                    if (target == null) {
                        source.getChunkSource().removeRegionTicket(LOAD_TICKET, chunk, 2, dragon);
                        return fail("missing");
                    }
                    ChunkPos targetChunk = new ChunkPos(recovery.after().pos());
                    if (target == source && targetChunk.equals(chunk)) { target = null; targetChunk = null; }
                    else target.getChunkSource().addRegionTicket(LOAD_TICKET, targetChunk, 2, dragon);
                    WAITING.put(dragon, new Pending(player.server, player.getUUID(), player.level().dimension(), altar.immutable(),
                            dragon, price, source, chunk, player.server.getTickCount() + RecallConfig.LOAD_TIMEOUT_TICKS.get(), recovery, target, targetChunk));
                    deferred = true;
                    return result(Status.PENDING, "loading");
                } else {
                    Entity target = findLoaded(player.server, entry);
                    if (target != null) {
                        ledger.commitTransfer(recovery);
                        entry = ledger.entry(dragon);
                        return execute(player, altar, entry, target, price, null);
                    }
                    return execute(player, altar, entry, null, price, recovery);
                }
            }
            // A horn capture may still have its old world entity alive after a failed remove or
            // rollback. Resolve that source before finalizing escrow or spawning a snapshot.
            if (recovery != null && entry.state() == RecallLedger.State.HORN
                    && recovery.before().state() == RecallLedger.State.WORLD) {
                RecallHorn.CaptureRecovery state = RecallHorn.recoverCapture(player.serverLevel(), ledger, recovery);
                if (state == RecallHorn.CaptureRecovery.ROLLED_BACK) {
                    recovery = null;
                    entry = ledger.entry(dragon);
                } else if (state == RecallHorn.CaptureRecovery.WAIT) {
                    ServerLevel source = RecallHorn.captureSource(player.serverLevel(), recovery);
                    if (source == null) return fail("missing");
                    ChunkPos chunk = new ChunkPos(recovery.before().pos());
                    source.getChunkSource().addRegionTicket(LOAD_TICKET, chunk, 2, dragon);
                    WAITING.put(dragon, new Pending(player.server, player.getUUID(), player.level().dimension(), altar.immutable(),
                            dragon, price, source, chunk, player.server.getTickCount() + RecallConfig.LOAD_TIMEOUT_TICKS.get(), recovery, null, null));
                    deferred = true;
                    return result(Status.PENDING, "loading");
                }
            }
            // Only a safely resolved horn/void escrow can be finalized.
            if (recovery != null && (entry.state() == RecallLedger.State.HORN || entry.state() == RecallLedger.State.VOID)) {
                ledger.commitTransfer(recovery);
                recovery = null;
                entry = ledger.entry(dragon);
            }
            Entity live = findLoaded(player.server, entry);
            if (live != null && recovery != null) {
                ledger.commitTransfer(recovery);
                recovery = null;
                entry = ledger.entry(dragon);
            }
            if (live != null || entry.state() == RecallLedger.State.HORN || entry.state() == RecallLedger.State.VOID)
                return execute(player, altar, entry, live, price, recovery);
            ResourceKey<Level> sourceKey = dimension(entry.dimension());
            ServerLevel source = sourceKey == null ? null : player.server.getLevel(sourceKey);
            if (source == null) return fail("missing");
            ChunkPos chunk = new ChunkPos(entry.pos());
            source.getChunkSource().addRegionTicket(LOAD_TICKET, chunk, 2, dragon);
            WAITING.put(dragon, new Pending(player.server, player.getUUID(), player.level().dimension(), altar.immutable(),
                    dragon, price, source, chunk, player.server.getTickCount() + RecallConfig.LOAD_TIMEOUT_TICKS.get(), recovery, null, null));
            deferred = true;
            return result(Status.PENDING, "loading");
        } catch (RuntimeException ex) {
            LOGGER.error("Could not begin recall of {}", dragon, ex);
            return fail("failed");
        } finally {
            if (!deferred) ledger.release(dragon);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || WAITING.isEmpty()) return;
        for (Pending pending : new ArrayList<>(WAITING.values())) {
            if (pending.server() != event.getServer()) continue;
            ServerPlayer player = pending.server().getPlayerList().getPlayer(pending.player());
            ServerLevel destination = pending.server().getLevel(pending.destination());
            RecallLedger ledger = RecallLedger.get(pending.source());
            RequestResult result = null;
            try {
                if (player == null || destination == null || player.serverLevel() != destination) result = fail("too_far");
                else result = checkAltar(player, destination, pending.altar());
                RecallLedger.Entry entry = ledger.entry(pending.dragon());
                if (result == null && !owned(player, entry)) result = fail("unavailable");
                if (result == null) {
                    boolean expired = pending.server().getTickCount() >= pending.deadline();
                    RecallLedger.Transfer recovery = ledger.pending(pending.dragon());
                    if (recovery != null && entry.state() == RecallLedger.State.VOID
                            && recovery.before().state() == RecallLedger.State.WORLD) {
                        RecoverySafety safety = resolveVoidRecovery(pending.server(), ledger, recovery);
                        if (safety == RecoverySafety.WAIT) {
                            if (expired) result = fail("missing");
                        } else {
                            if (safety == RecoverySafety.READY) ledger.commitTransfer(recovery);
                            entry = ledger.entry(pending.dragon());
                            Entity live = findLoaded(pending.server(), entry);
                            result = execute(player, pending.altar(), entry, live, pending.cost(), null);
                        }
                    } else if (recovery != null && hasWorldSource(recovery)) {
                        RecoverySafety safety = resolveWorldRecovery(pending.server(), ledger, recovery);
                        if (safety == RecoverySafety.WAIT) {
                            if (expired) result = fail("missing");
                        } else {
                            entry = ledger.entry(pending.dragon());
                            Entity live = findLoaded(pending.server(), entry);
                            if (safety == RecoverySafety.READY && live != null) {
                                ledger.commitTransfer(recovery);
                                entry = ledger.entry(pending.dragon());
                            }
                            result = execute(player, pending.altar(), entry, live, pending.cost(),
                                    safety == RecoverySafety.READY && live == null ? recovery : null);
                        }
                    } else if (recovery != null && entry.state() == RecallLedger.State.HORN
                            && recovery.before().state() == RecallLedger.State.WORLD) {
                        RecallHorn.CaptureRecovery state = RecallHorn.recoverCapture(pending.source(), ledger, recovery);
                        if (state == RecallHorn.CaptureRecovery.WAIT) {
                            if (expired) result = fail("missing");
                        } else {
                            if (state == RecallHorn.CaptureRecovery.READY) ledger.commitTransfer(recovery);
                            entry = ledger.entry(pending.dragon());
                            Entity live = findLoaded(pending.server(), entry);
                            result = execute(player, pending.altar(), entry, live, pending.cost(), null);
                        }
                    } else {
                        Entity live = findLoaded(pending.server(), entry);
                        if (live != null) {
                            if (recovery != null) {
                                ledger.commitTransfer(recovery);
                                entry = ledger.entry(pending.dragon());
                            }
                            result = execute(player, pending.altar(), entry, live, pending.cost(), null);
                        } else if (expired) {
                            // An interrupted transfer has a fresh authoritative snapshot. Ordinary
                            // WORLD entries deliberately do not: an absent dragon is never cloned.
                            boolean ready = pending.source().isPositionEntityTicking(entry.pos())
                                    && pending.source().areEntitiesLoaded(pending.chunk().toLong());
                            boolean escrow = entry.state() == RecallLedger.State.STONE || pending.recovery() != null;
                            result = ready && escrow
                                ? execute(player, pending.altar(), entry, null, pending.cost(), pending.recovery())
                                : fail("missing");
                        }
                    }
                }
            } catch (RuntimeException ex) {
                LOGGER.error("Recall request for {} failed", pending.dragon(), ex);
                result = fail("failed");
            }
            if (result != null) {
                finishPending(pending);
                if (player != null) {
                    player.displayClientMessage(result.message(), false);
                    try { completion.accept(player, result); }
                    catch (RuntimeException ex) { LOGGER.warn("Could not refresh recall screen", ex); }
                }
            }
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        for (Pending pending : new ArrayList<>(WAITING.values()))
            if (pending.server() == event.getServer()) finishPending(pending);
    }

    private static void finishPending(Pending pending) {
        WAITING.remove(pending.dragon());
        pending.source().getChunkSource().removeRegionTicket(LOAD_TICKET, pending.chunk(), 2, pending.dragon());
        if (pending.target() != null)
            pending.target().getChunkSource().removeRegionTicket(LOAD_TICKET, pending.targetChunk(), 2, pending.dragon());
        RecallLedger.get(pending.source()).release(pending.dragon());
    }

    private static RequestResult execute(ServerPlayer player, BlockPos altar, RecallLedger.Entry entry, Entity source,
                                         int quotedCost, RecallLedger.Transfer recovery) {
        RequestResult outcome = executeTransfer(player, altar, entry, source, quotedCost, recovery);
        if (outcome.status() == Status.SUCCESS) {
            // IAF's dragon horn capture sound; broadcast at the altar to every nearby player.
            // Sound is cosmetic and must never turn a committed transfer into a failure.
            try {
                player.serverLevel().playSound(null, altar, SoundEvents.ZOMBIE_VILLAGER_CONVERTED,
                        SoundSource.NEUTRAL, 3.0F, 0.75F);
            } catch (RuntimeException exception) {
                LOGGER.warn("Recall completed but its sound could not be played", exception);
            }
        }
        return outcome;
    }

    private static RequestResult executeTransfer(ServerPlayer player, BlockPos altar, RecallLedger.Entry entry, Entity source,
                                         int quotedCost, RecallLedger.Transfer recovery) {
        ServerLevel destination = player.serverLevel();
        RecallLedger ledger = RecallLedger.get(destination);
        if (!owned(player, entry)) return fail("not_owned");
        int price = quote(player, altar, entry.dragon());
        if (price != quotedCost) return fail("price_changed", price);
        if (RecallCosts.availablePoints(player) < price) return fail("insufficient_xp", price);
        if (source != null && !validSource(player, entry, source)) return fail("unavailable");
        if (source == null && entry.state() == RecallLedger.State.WORLD && recovery == null) return fail("missing");
        Entity candidate = source == null ? restoreCandidate(destination, entry) : source;
        if (candidate == null) return fail("corrupt");
        if (!validSource(player, entry, candidate)) { cleanCandidate(candidate, source); return fail("corrupt"); }
        candidate.refreshDimensions();
        Vec3 landing = safeLanding(destination, altar, candidate);
        if (landing == null) { cleanCandidate(candidate, source); return fail("no_space"); }

        Vec3 originalPosition = candidate.position();
        float originalYaw = candidate.getYRot();
        float originalPitch = candidate.getXRot();
        int originalHunger = candidate instanceof EntityDragonBase dragon ? dragon.getHunger() : 50;
        int originalCommand = candidate instanceof EntityDragonBase dragon ? dragon.getCommand() : 0;
        boolean originalOrderedSit = candidate instanceof EntityDragonBase dragon && dragon.isOrderedToSit();
        boolean originalSleeping = candidate instanceof EntityDragonBase dragon && dragon.isSleeping();
        boolean originalInterruptedRest = candidate instanceof EntityDragonBase dragon
                && DragonForms.state(dragon).dragonmaid$isCombatInterruptedRest();
        var originalRestSpot = candidate instanceof EntityDragonBase dragon
                ? DragonForms.state(dragon).dragonmaid$getInterruptedRestSpot() : null;
        boolean originalBreathing = candidate instanceof EntityDragonBase dragon && dragon.isBreathingFire();
        int originalBreathTicks = candidate instanceof EntityDragonBase dragon
                ? DragonForms.state(dragon).dragonmaid$getNativeBreathTicks() : 0;
        boolean originalLightningTarget = candidate instanceof EntityLightningDragon dragon && dragon.hasLightningTarget();
        boolean originalTackling = candidate instanceof EntityDragonBase dragon && dragon.isTackling();
        boolean originalFlying = candidate instanceof EntityDragonBase dragon && dragon.isFlying();
        boolean originalHovering = candidate instanceof EntityDragonBase dragon && dragon.isHovering();
        int originalAction = candidate instanceof EntityDragonBase dragon ? DragonForms.state(dragon).dragonmaid$getAction() : 0;
        BlockPos originalBurningTarget = candidate instanceof EntityDragonBase dragon ? dragon.burningTarget : null;
        net.minecraft.world.entity.LivingEntity originalTarget = candidate instanceof EntityDragonBase dragon ? dragon.getTarget() : null;
        CompoundTag originalTrapped = candidate instanceof EntityStoneStatue statue ? statue.getTrappedTag().copy() : null;
        RecallLedger.Transfer transfer = recovery;
        Entity arrived = null;
        Entity[] stagedDimensionTarget = new Entity[1];
        boolean committed = false;
        try {
            // Record the real source position before preparing an escrow, including statues
            // which may have been pushed since they were first recorded.
            if (transfer == null && source instanceof EntityDragonBase dragon) {
                entry = ledger.observe(dragon);
            } else if (transfer == null && source instanceof EntityStoneStatue statue) {
                var stone = com.example.dragonmaid.petrification.PetrificationLedger.get(destination).entry(entry.dragon());
                if (stone == null || !stone.active()) return fail("unavailable");
                entry = ledger.observeStone(entry.dragon(), entry.owner(), stone.type(), stone.snapshot(), statue);
            }
            CompoundTag snapshot = candidate.saveWithoutId(new CompoundTag());
            snapshot.putString("id", ForgeRegistries.ENTITY_TYPES.getKey(candidate.getType()).toString());
            snapshot.remove("Passengers");
            if (candidate instanceof EntityDragonBase) {
                // The pending record must already contain the post-recall order, even if
                // an interrupted transaction is reconstructed from this snapshot later.
                snapshot.putInt("Command", 1);
                snapshot.putBoolean("Sitting", true);
                snapshot.putBoolean("Sleeping", false);
                snapshot.putBoolean("FireBreathing", false);
                snapshot.putBoolean("Tackle", false);
                snapshot.putBoolean("Flying", false);
                snapshot.putBoolean("Hovering", false);
                CompoundTag state = snapshot.getCompound("DragonMaid");
                state.putBoolean("CombatInterruptedRest", false);
                state.remove("InterruptedRestSpot");
                snapshot.put("DragonMaid", state);
            }
            RecallLedger.State targetState = candidate instanceof EntityStoneStatue ? RecallLedger.State.STONE : RecallLedger.State.WORLD;
            if (transfer == null) transfer = ledger.prepareTransfer(entry.dragon(), targetState,
                    destination.dimension().location().toString(), BlockPos.containing(landing), candidate.getUUID(), snapshot);
            else if (candidate instanceof EntityDragonBase)
                transfer = ledger.retargetRecovery(transfer, destination.dimension().location().toString(),
                        BlockPos.containing(landing), candidate.getUUID(), snapshot);
            else transfer = ledger.retargetRecovery(transfer, destination.dimension().location().toString(),
                    BlockPos.containing(landing), candidate.getUUID());
            candidate.ejectPassengers();
            candidate.stopRiding();
            float yaw = player.getYRot() + 180;
            if (source == null) {
                candidate.moveTo(landing.x, landing.y, landing.z, yaw, 0);
                stamp(candidate, transfer.after());
                settle(candidate);
                stagedDimensionTarget[0] = candidate;
                if (!destination.addFreshEntity(candidate) || candidate.isRemoved()) throw new IllegalStateException("Target spawn rejected");
                arrived = candidate;
            } else if (source.level() == destination) {
                source.teleportTo(landing.x, landing.y, landing.z);
                source.setYRot(yaw);
                source.setXRot(0);
                stamp(source, transfer.after());
                arrived = source;
                settle(arrived);
            } else {
                // Forge's normal cross-dimension lifecycle, but failed target insertion must
                // throw before Entity.changeDimension removes the authoritative source.
                RecallLedger.Entry authorized = transfer.after();
                arrived = source.changeDimension(destination, new ITeleporter() {
                    @Override public PortalInfo getPortalInfo(Entity entity, ServerLevel dest,
                                                              Function<ServerLevel, PortalInfo> ignored) {
                        return new PortalInfo(landing, Vec3.ZERO, yaw, 0);
                    }
                    @Override public Entity placeEntity(Entity entity, ServerLevel origin, ServerLevel dest,
                                                         float ignored, Function<Boolean, Entity> vanilla) {
                        Entity copy = entity.getType().create(dest);
                        if (copy == null) throw new IllegalStateException("Unable to construct transfer target");
                        copy.restoreFrom(entity);
                        stamp(copy, authorized);
                        copy.moveTo(landing.x, landing.y, landing.z, yaw, 0);
                        settle(copy);
                        stagedDimensionTarget[0] = copy;
                        if (!dest.addFreshEntity(copy) || copy.isRemoved()) {
                            cleanCandidate(copy, null);
                            throw new IllegalStateException("Dimension target rejected");
                        }
                        return copy;
                    }
                });
                if (arrived == null || arrived.isRemoved()) throw new IllegalStateException("Dimension travel denied");
                if (source instanceof EntityDragonBase dragon) dragon.removeParts();
            }
            if (arrived instanceof EntityDragonBase dragon) dragon.setHunger(50);
            else if (arrived instanceof EntityStoneStatue statue) {
                CompoundTag trapped = statue.getTrappedTag().copy();
                trapped.putInt("Hunger", 50);
                statue.setTrappedTag(trapped);
            }
            ledger.commitTransfer(transfer);
            committed = true;
            if (arrived instanceof EntityDragonBase dragon) {
                // Cancellation is sent only after commit; a failed transfer must not cancel
                // the original dragon's in-flight tail sweep on the client.
                try { TailSweepSync.cancel(dragon); }
                catch (RuntimeException ex) { LOGGER.warn("Recall completed but tail animation cancellation failed", ex); }
            }
            if (price != 0) player.giveExperiencePoints(-price);
            if (arrived instanceof EntityDragonBase dragon) {
                RecallTracking.observe(dragon);
                if (source != null && source.level() instanceof ServerLevel origin && origin != destination)
                    DragonPosWorldData.get(origin).removeDragon(dragon.getUUID());
                DragonPosWorldData.get(destination).addDragon(dragon.getUUID(), dragon.blockPosition());
            } else if (arrived instanceof EntityStoneStatue statue) {
                RecallDragonPetrification.prepareRecalledStatue(statue);
            }
            return result(Status.SUCCESS, "success");
        } catch (RuntimeException ex) {
            LOGGER.error("Recall transfer for {} could not finish", entry.dragon(), ex);
            if (committed) return result(Status.SUCCESS, "success");
            if (arrived == null && stagedDimensionTarget[0] != null && !stagedDimensionTarget[0].isRemoved())
                arrived = stagedDimensionTarget[0];
            // Once dimension travel removed the source, keep the accepted target and durable
            // pending snapshot. Rolling back that identity could revive an old horn or chunk.
            if (source != null && source.isRemoved() && arrived != null && !arrived.isRemoved()) {
                RecallTracking.retryCommit(arrived, entry.dragon());
                return fail("failed");
            }
            if (arrived != null && arrived != source) {
                try { arrived.discard(); }
                catch (RuntimeException removal) { LOGGER.error("Could not remove failed recall target; retaining pending transfer", removal); }
                if (!arrived.isRemoved()) return fail("failed");
                cleanCandidate(arrived, source);
            }
            if (source != null && !source.isRemoved()) {
                source.moveTo(originalPosition.x, originalPosition.y, originalPosition.z, originalYaw, originalPitch);
                if (source instanceof EntityDragonBase dragon) {
                    dragon.setHunger(originalHunger);
                    dragon.setCommand(originalCommand);
                    dragon.setOrderedToSit(originalOrderedSit);
                    dragon.setInSittingPose(originalSleeping);
                    DragonForms.state(dragon).dragonmaid$setCombatInterruptedRest(originalInterruptedRest, originalRestSpot);
                    dragon.setFlying(originalFlying);
                    dragon.setHovering(originalHovering);
                    dragon.setTackling(originalTackling);
                    dragon.setBreathingFire(originalBreathing);
                    DragonForms.state(dragon).dragonmaid$setNativeBreathTicks(originalBreathTicks);
                    if (dragon instanceof EntityLightningDragon lightning) lightning.setHasLightningTarget(originalLightningTarget);
                    dragon.burningTarget = originalBurningTarget;
                    DragonForms.state(dragon).dragonmaid$setAction(originalAction);
                    dragon.setTarget(originalTarget);
                }
                else if (source instanceof EntityStoneStatue statue && originalTrapped != null) statue.setTrappedTag(originalTrapped);
                stamp(source, entry);
            }
            if (recovery == null && transfer != null && ledger.pending(entry.dragon()) != null) {
                try { ledger.rollbackTransfer(transfer); }
                catch (RuntimeException rollback) { LOGGER.error("Recall rollback retained transaction for recovery", rollback); }
            }
            return fail("failed");
        } finally {
            if (source == null && !committed && arrived != candidate) cleanCandidate(candidate, null);
        }
    }

    private static Entity restoreCandidate(ServerLevel level, RecallLedger.Entry entry) {
        if (entry.snapshot().isEmpty()) return null;
        if (entry.state() == RecallLedger.State.STONE) return RecallDragonPetrification.createRecallStatue(level, entry);
        EntityType<?> type = EntityType.byString(entry.type()).orElse(null);
        Entity entity = type == null ? null : type.create(level);
        if (!(entity instanceof EntityDragonBase dragon)) return null;
        CompoundTag snapshot = entry.snapshot().copy();
        snapshot.remove("Passengers");
        dragon.load(snapshot);
        RecallTracking.stamp(dragon, entry);
        // load() has restored zero-HP injuries and reconciled the saved form health multiplier.
        // Reapplying raw snapshot Health here would undo a changed multiplier.
        dragon.refreshDimensions();
        return dragon;
    }

    private static boolean validSource(ServerPlayer player, RecallLedger.Entry entry, Entity entity) {
        if (entity.isRemoved() || !RecallTracking.matches(entity, entry)) return false;
        if (entity instanceof EntityDragonBase dragon) return entry.dragon().equals(dragon.getUUID())
                && player.getUUID().equals(dragon.getOwnerUUID()) && RecallTracking.supported(dragon)
                && !DragonForms.state(dragon).dragonmaid$isExecuted() && (dragon.isAlive() || HumanoidLife.isInjured(dragon));
        return entity instanceof EntityStoneStatue statue && RecallDragonPetrification.validRecallStatue(statue, entry);
    }

    private static void settle(Entity entity) {
        entity.setDeltaMovement(Vec3.ZERO);
        entity.fallDistance = 0;
        entity.setNoGravity(false);
        entity.clearFire();
        if (entity instanceof EntityDragonBase dragon) {
            dragon.getNavigation().stop();
            if (com.example.dragonmaid.movement.HumanoidFlight.phase(dragon)
                    != com.example.dragonmaid.movement.HumanoidFlight.Phase.GROUND)
                com.example.dragonmaid.movement.HumanoidFlight.of(dragon).reset();
            dragon.setTarget(null);
            dragon.setFlying(false);
            dragon.setHovering(false);
            dragon.setTackling(false);
            HumanoidCombat.stopBreath(dragon);
            dragon.burningTarget = null;
            DragonForms.state(dragon).dragonmaid$setAction(0);
            dragon.setInSittingPose(false);
            dragon.setCommand(1);
            dragon.yBodyRot = dragon.yBodyRotO = dragon.yHeadRot = dragon.yHeadRotO = dragon.getYRot();
        }
    }

    private static void stamp(Entity entity, RecallLedger.Entry entry) {
        if (entity instanceof EntityStoneStatue statue) RecallDragonPetrification.stampRecallStatue(statue, entry);
        else RecallTracking.stamp(entity, entry);
    }

    private static void cleanCandidate(Entity candidate, Entity source) {
        if (candidate != null && candidate != source && candidate instanceof EntityDragonBase dragon) dragon.removeParts();
    }

    private static Entity findLoaded(MinecraftServer server, RecallLedger.Entry entry) {
        UUID holder = entry.state() == RecallLedger.State.STONE ? entry.holder() : entry.dragon();
        if (holder == null) return null;
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(holder);
            if (entity != null && !entity.isRemoved() && RecallTracking.matches(entity, entry)) return entity;
        }
        return null;
    }

    private static ResourceKey<Level> dimension(String key) {
        ResourceLocation id = ResourceLocation.tryParse(key);
        return id == null ? null : ResourceKey.create(Registries.DIMENSION, id);
    }

    private static boolean owned(ServerPlayer player, RecallLedger.Entry entry) {
        return player != null && entry != null && entry.state() != RecallLedger.State.DEAD
                && player.getUUID().equals(entry.owner());
    }

    private static RequestResult checkAltar(ServerPlayer player, ServerLevel level, BlockPos altar) {
        if (player.isSpectator() || !player.isAlive() || player.serverLevel() != level
                || player.distanceToSqr(Vec3.atCenterOf(altar)) > 64) return fail("too_far");
        if (!level.hasChunkAt(altar) || !ALTAR.equals(ForgeRegistries.BLOCKS.getKey(level.getBlockState(altar).getBlock()))
                || !RecallActivation.isActive(level, altar, player)) return fail("inactive");
        return null;
    }

    /** Bounded local search using the entity's actual collision dimensions, never a fixed humanoid box. */
    private static Vec3 safeLanding(ServerLevel level, BlockPos altar, Entity entity) {
        double width = entity instanceof EntityStoneStatue statue ? statue.getTrappedWidth() : entity.getBbWidth();
        double height = entity instanceof EntityStoneStatue statue ? statue.getTrappedHeight() : entity.getBbHeight();
        if (!Double.isFinite(width) || !Double.isFinite(height) || width <= 0 || height <= 0 || width > 64 || height > 64) return null;
        double half = width / 2.0;
        int start = Math.max(2, (int) Math.ceil(half) + 1);
        int radius = RecallConfig.SEARCH_RADIUS.get();
        int[][] directions = {{1,0},{0,1},{-1,0},{0,-1},{1,1},{-1,1},{-1,-1},{1,-1}};
        int[] heights = {1,0,2,-1,3,-2,4,-3,5,-4};
        for (int distance = start; distance <= radius; distance += 2) {
            for (int[] direction : directions) {
                double x = altar.getX() + 0.5 + direction[0] * distance;
                double z = altar.getZ() + 0.5 + direction[1] * distance;
                for (int dy : heights) {
                    double y = altar.getY() + dy;
                    if (!level.areEntitiesLoaded(new ChunkPos(BlockPos.containing(x, y, z)).toLong())) continue;
                    AABB box = new AABB(x-half, y, z-half, x+half, y+height, z+half);
                    if (box.minY <= level.getMinBuildHeight() || box.maxY >= level.getMaxBuildHeight()
                            || !level.getWorldBorder().isWithinBounds(box)
                            || !level.hasChunksAt(BlockPos.containing(box.minX, box.minY - 1, box.minZ),
                                    BlockPos.containing(box.maxX, box.maxY, box.maxZ))) continue;
                    if (!supportedFloor(level, x, y, z, half)) continue;
                    if (!level.noCollision(entity, box.deflate(0.01)) || level.containsAnyLiquid(box)) continue;
                    return new Vec3(x, y, z);
                }
            }
        }
        return null;
    }

    private static boolean supportedFloor(ServerLevel level, double x, double y, double z, double half) {
        double inset = Math.max(0, half - 0.1);
        double[][] points = {{0,0},{inset,inset},{inset,-inset},{-inset,inset},{-inset,-inset}};
        for (double[] point : points) {
            BlockPos foot = BlockPos.containing(x + point[0], y - 0.05, z + point[1]);
            BlockState floor = level.getBlockState(foot);
            if (!floor.isFaceSturdy(level, foot, Direction.UP) || dangerous(floor) || !floor.getFluidState().isEmpty()
                    || dangerous(level.getBlockState(foot.above()))) return false;
        }
        return true;
    }

    private static boolean dangerous(BlockState state) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        return state.is(BlockTags.FIRE) || state.is(Blocks.CACTUS) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE) || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE) || id != null && id.getPath().contains("dragon_ice_spikes");
    }

    private static RequestResult fail(String suffix, Object... args) { return result(Status.FAILED, suffix, args); }
    private static RequestResult result(Status status, String suffix, Object... args) {
        return new RequestResult(status, Component.translatable("message.dragonmaid.recall." + suffix, args));
    }
}
