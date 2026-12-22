package com.example.dragonmaid.client;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.network.TailSweepMessage;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A small received-action cache, isolated by world, entity id, UUID and round/revision. */
public final class ClientTailSweepAnimations {
    private static final Map<UUID, Entry> ENTRIES = new HashMap<>();
    private static ClientLevel world;
    private static long lastTime = Long.MIN_VALUE;
    private static final class Entry {
        final TailSweepTimeline timeline = new TailSweepTimeline();
        int entityId;
        long seenAt;
        boolean seenEligible, invalidated;
    }
    private ClientTailSweepAnimations() {}

    static void clear() {
        ENTRIES.clear();
        world = null;
        lastTime = Long.MIN_VALUE;
    }

    private static ClientLevel level() {
        var level = Minecraft.getInstance().level;
        if (world != level || level != null && clockReset(level.getGameTime(), lastTime)) {
            ENTRIES.clear();
            world = level;
        }
        lastTime = level == null ? Long.MIN_VALUE : level.getGameTime();
        return level;
    }

    /** Small vanilla/modded server time corrections are not a replay seek. */
    static boolean clockReset(long now, long previous) {
        return previous != Long.MIN_VALUE && now < previous && previous - now > 5;
    }

    public static void accept(TailSweepMessage message) {
        var level = level();
        if (level == null || !level.dimension().location().equals(message.dimension())) return;
        var entity = level.getEntity(message.entityId());
        if (entity != null && (!(entity instanceof EntityDragonBase) || !entity.getUUID().equals(message.uuid()))) return;
        var entry = ENTRIES.computeIfAbsent(message.uuid(), ignored -> new Entry());
        long previous = entry.timeline.state() == null ? Long.MIN_VALUE : entry.timeline.state().round();
        if (entry.timeline.accept(message.state())) {
            if (previous != message.state().round()) {
                entry.seenEligible = false;
                entry.invalidated = false;
            }
            entry.entityId = message.entityId();
            entry.seenAt = level.getGameTime();
        } else if (entry.timeline.state() == null) {
            ENTRIES.remove(message.uuid());
        }
    }

    static void tick() {
        var level = level();
        if (level == null) return;
        for (var iterator = ENTRIES.entrySet().iterator(); iterator.hasNext();) {
            var pair = iterator.next();
            var entry = pair.getValue();
            var entity = level.getEntity(entry.entityId);
            if (level.getGameTime() - entry.timeline.state().startedAt() > 100
                    || entity != null && (!(entity instanceof EntityDragonBase) || !entity.getUUID().equals(pair.getKey()))) {
                iterator.remove();
            } else if (entity instanceof EntityDragonBase dragon) {
                updateSuppression(entry, dragon);
            } else if (level.getGameTime() - entry.seenAt > 100) {
                iterator.remove();
            }
        }
    }

    private static boolean suppressed(EntityDragonBase dragon) {
        return !DragonForms.isHumanoid(dragon) || dragon.isModelDead() || HumanoidLife.isInjured(dragon)
                || dragon.isSleeping() || dragon.isPassenger() || DragonForms.isSeated(dragon)
                || dragon.isInWaterOrBubble() || dragon.isInLava();
    }

    private static void updateSuppression(Entry entry, EntityDragonBase dragon) {
        // Packets can precede that tick's vanilla form/wake metadata. Do not discard a
        // pending round until it has been observed eligible, but never play over rest/life.
        if (suppressed(dragon)) {
            if (entry.seenEligible) entry.invalidated = true;
        } else {
            entry.seenEligible = true;
        }
    }

    static TailSweepTimeline.Frame frame(EntityDragonBase dragon, float partial) {
        var level = level();
        var entry = ENTRIES.get(dragon.getUUID());
        if (level == null || dragon.level() != level || entry == null || entry.entityId != dragon.getId()) return null;
        updateSuppression(entry, dragon);
        if (entry.invalidated || suppressed(dragon)) return null;
        return entry.timeline.frame((double)level.getGameTime() + partial);
    }

    static boolean ownsPose(EntityDragonBase dragon) { return frame(dragon, 0) != null; }

    static float bodyYaw(EntityDragonBase dragon, float partial, float ordinaryYaw) {
        var frame = frame(dragon, partial);
        // The jumping entity keeps facing its target while descending. Its authored
        // Root rotation supplies the spin; never freeze its world-facing to takeoff yaw.
        // Rescue sweeps also track the attacker's position until contact.
        return frame == null || frame.armed() || frame.motion().rescue()
                ? ordinaryYaw : Mth.rotLerp(1 - frame.weight(), frame.yaw(), ordinaryYaw);
    }
}
