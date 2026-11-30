package com.example.dragonmaid.recall;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Event-driven tracking. Only dirty identities are visited; no global entity or inventory scan. */
public final class RecallTracking {
    public static final String GENERATION = "DragonMaidRecallGeneration";
    public static final String TOKEN = "DragonMaidRecallToken";
    public static final String DRAGON = "DragonMaidRecallDragon";
    private static final Map<MinecraftServer, Map<UUID, EntityDragonBase>> DIRTY = new WeakHashMap<>();
    private static final Map<MinecraftServer, Map<UUID, Entity>> JOIN_RECOVERY = new WeakHashMap<>();
    private RecallTracking() {}

    public static boolean supported(Entity entity) {
        return entity instanceof EntityDragonBase && (entity.getType() == IafEntityRegistry.FIRE_DRAGON.get()
                || entity.getType() == IafEntityRegistry.ICE_DRAGON.get()
                || entity.getType() == IafEntityRegistry.LIGHTNING_DRAGON.get());
    }

    public static void stamp(Entity entity, RecallLedger.Entry entry) { stampData(entity.getPersistentData(), entry); }
    public static void stamp(CompoundTag snapshot, RecallLedger.Entry entry) {
        CompoundTag data = snapshot.getCompound("ForgeData");
        stampData(data, entry); snapshot.put("ForgeData", data);
    }
    private static void stampData(CompoundTag data, RecallLedger.Entry entry) {
        data.putLong(GENERATION, entry.generation()); data.putUUID(TOKEN, entry.token()); data.putUUID(DRAGON, entry.dragon());
    }
    public static boolean matches(Entity entity, RecallLedger.Entry entry) {
        return matchesData(entity.getPersistentData(), entry);
    }
    public static boolean matches(CompoundTag snapshot, RecallLedger.Entry entry) {
        return matchesData(snapshot.getCompound("ForgeData"), entry);
    }
    private static boolean matchesData(CompoundTag data, RecallLedger.Entry entry) {
        return data.hasUUID(TOKEN) && data.getUUID(TOKEN).equals(entry.token())
                && data.getLong(GENERATION) == entry.generation()
                && data.hasUUID(DRAGON) && data.getUUID(DRAGON).equals(entry.dragon());
    }

    public static boolean authorized(Entity entity, UUID dragon) {
        if (!(entity.level() instanceof ServerLevel level)) return true;
        RecallLedger.Entry entry = RecallLedger.get(level).entry(dragon);
        return entry == null || entry.state() != RecallLedger.State.DEAD && matches(entity, entry);
    }

    public static RecallLedger.Entry observe(EntityDragonBase dragon) {
        return !dragon.isRemoved() && dragon.level() instanceof ServerLevel level && level.getEntity(dragon.getUUID()) == dragon
                ? RecallLedger.get(level).observe(dragon) : null;
    }

    public static void changed(EntityDragonBase dragon) {
        if (dragon.level() instanceof ServerLevel level && supported(dragon))
            DIRTY.computeIfAbsent(level.getServer(), ignored -> new HashMap<>()).put(dragon.getUUID(), dragon);
    }

    /** Retry only an already accepted transaction target, at most once per second. */
    public static void retryCommit(Entity entity, UUID dragon) {
        if (entity.level() instanceof ServerLevel level) {
            RecallLedger.Transfer transfer = RecallLedger.get(level).pending(dragon);
            if (transfer != null && matches(entity, transfer.after()))
                JOIN_RECOVERY.computeIfAbsent(level.getServer(), ignored -> new HashMap<>()).put(dragon, entity);
        }
    }

    /** Called before execution drops inventory; the tombstone is durable before irreversible death. */
    public static void executed(EntityDragonBase dragon) {
        if (!(dragon.level() instanceof ServerLevel level) || !supported(dragon)) return;
        RecallLedger ledger = RecallLedger.get(level);
        ledger.observe(dragon);
        ledger.markDead(dragon.getUUID());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof EntityDragonBase dragon)
                || !supported(dragon) || dragon.getOwnerUUID() == null) return;
        RecallLedger ledger = RecallLedger.get(level);
        RecallLedger.Entry entry = ledger.entry(dragon.getUUID());
        if (RecallDragonPetrification.isRestoring(dragon)) return;
        if (entry != null && entry.state() == RecallLedger.State.WORLD && entry.generation() == 0
                && !dragon.getPersistentData().hasUUID(TOKEN)) stamp(dragon, entry);
        if (entry != null && (entry.state() != RecallLedger.State.WORLD || !matches(dragon, entry))) {
            event.setCanceled(true);
            return;
        }
        ledger.observe(dragon);
        // A prepared target may have reached the entity save before the ledger commit. It is
        // authoritative; finalizing the generation prevents the old source being admitted later.
        RecallLedger.Transfer pending = ledger.pending(dragon.getUUID());
        if (pending != null && !ledger.isReserved(dragon.getUUID()) && matches(dragon, pending.after()))
            JOIN_RECOVERY.computeIfAbsent(level.getServer(), ignored -> new HashMap<>()).put(dragon.getUUID(), dragon);
    }

    @SubscribeEvent
    public static void section(EntityEvent.EnteringSection event) {
        if (event.didChunkChange() && event.getEntity() instanceof EntityDragonBase dragon) changed(dragon);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof EntityDragonBase dragon && event.getLevel() instanceof ServerLevel)
            observe(dragon);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof EntityDragonBase dragon && supported(dragon)
                && dragon.getOwnerUUID() != null && !HumanoidLife.isInjured(dragon)) executed(dragon);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Map<UUID, Entity> recovered = JOIN_RECOVERY.get(event.getServer());
        if (recovered != null && event.getServer().getTickCount() % 20 == 0) recovered.entrySet().removeIf(task -> {
            Entity entity = task.getValue(); UUID id = task.getKey();
            if (!(entity.level() instanceof ServerLevel level) || entity.isRemoved()) return true;
            RecallLedger ledger = RecallLedger.get(level);
            RecallLedger.Transfer transfer = ledger.pending(id);
            if (transfer == null) return true;
            if (ledger.isReserved(id)) return false;
            if (!matches(entity, transfer.after())) return true;
            if (!RecallService.safeToFinalizeRecovery(event.getServer(), transfer)) return false;
            try {
                ledger.commitTransfer(transfer);
                if (entity instanceof EntityDragonBase dragon) ledger.observe(dragon);
                else if (entity instanceof com.github.alexthe666.iceandfire.entity.EntityStoneStatue statue)
                    RecallDragonPetrification.prepareRecalledStatue(statue);
                return true;
            }
            catch (RuntimeException notReady) { return false; }
        });
        Map<UUID, EntityDragonBase> changes = DIRTY.remove(event.getServer());
        if (changes == null) return;
        for (EntityDragonBase dragon : changes.values()) {
            if (dragon.level() instanceof ServerLevel level && level.getEntity(dragon.getUUID()) == dragon)
                RecallLedger.get(level).observe(dragon);
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        DIRTY.remove(event.getServer());
        JOIN_RECOVERY.remove(event.getServer());
    }

    /** Invoked solely by vanilla's existing below-world path, once before removal. */
    public static boolean rescueVoid(EntityDragonBase dragon) {
        if (!(dragon.level() instanceof ServerLevel level) || !supported(dragon) || dragon.getOwnerUUID() == null
                || DragonForms.state(dragon).dragonmaid$isExecuted()
                || !dragon.isAlive() && !HumanoidLife.isInjured(dragon)) return false;
        RecallLedger ledger = RecallLedger.get(level);
        if (!ledger.reserve(dragon.getUUID())) return true;
        RecallLedger.Transfer transfer = null;
        try {
            if (!HumanoidLife.isInjured(dragon)) {
                dragon.setHealth(0);
                dragon.setModelDead(true);
                if (HumanoidLife.isInjured(dragon))
                    com.example.dragonmaid.data.InjuryAnnouncement.notifyOwner(dragon);
            }
            dragon.ejectPassengers(); dragon.stopRiding(); dragon.setTarget(null); dragon.getNavigation().stop();
            ledger.observe(dragon);
            CompoundTag snapshot = new CompoundTag();
            if (!dragon.save(snapshot)) return true;
            transfer = ledger.prepareTransfer(dragon.getUUID(), RecallLedger.State.VOID,
                    level.dimension().location().toString(), dragon.blockPosition(), dragon.getUUID(), snapshot);
            dragon.discard();
            if (!dragon.isRemoved()) throw new IllegalStateException("Void source was not removed");
            ledger.commitTransfer(transfer);
            return true;
        } catch (RuntimeException failure) {
            if (transfer != null && ledger.pending(dragon.getUUID()) != null) {
                try {
                    if (dragon.isRemoved()) ledger.commitTransfer(transfer);
                    else ledger.rollbackTransfer(transfer);
                } catch (RuntimeException storageFailure) {
                    failure.addSuppressed(storageFailure);
                }
            }
            com.mojang.logging.LogUtils.getLogger().error("Void rescue could not finish; dragon or pending snapshot retained", failure);
            return true;
        } finally { ledger.release(dragon.getUUID()); }
    }
}
