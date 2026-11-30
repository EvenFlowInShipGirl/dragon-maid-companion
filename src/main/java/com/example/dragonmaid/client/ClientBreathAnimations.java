package com.example.dragonmaid.client;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.network.BreathAnimationMessage;
import com.example.dragonmaid.network.BreathForecastMessage;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** UUID + dimension/world isolation; also retains a short pending snapshot before entity spawn. */
public final class ClientBreathAnimations {
    private static final Map<UUID, Entry> ENTRIES = new HashMap<>();
    private static ClientLevel world;
    private static final class Entry {
        final BreathTimeline timeline = new BreathTimeline();
        int entityId;
        long seenAt;
        boolean seenEligible;
    }
    private ClientBreathAnimations() {}
    private static ClientLevel level() {
        var level = Minecraft.getInstance().level;
        if (world != level) { ENTRIES.clear(); world = level; }
        return level;
    }
    public static void accept(BreathAnimationMessage message) {
        var level = level();
        if (level == null || !level.dimension().location().equals(message.dimension())) return;
        var entity = level.getEntity(message.entityId());
        if (entity != null && (!entity.getUUID().equals(message.uuid()) || !(entity instanceof EntityDragonBase))) return;
        var entry = ENTRIES.computeIfAbsent(message.uuid(), ignored -> new Entry());
        long previousRound = entry.timeline.state() == null ? -1 : entry.timeline.state().round();
        if (entry.timeline.accept(message.state())) {
            if (previousRound != message.state().round()) entry.seenEligible = false;
            entry.entityId = message.entityId();
            entry.seenAt = level.getGameTime();
        }
    }
    public static void forecast(BreathForecastMessage message) {
        var level = level();
        if (level == null || !level.dimension().location().equals(message.dimension())) return;
        var entry = ENTRIES.get(message.uuid());
        if (entry != null && entry.entityId == message.entityId())
            entry.timeline.forecast(message.round(), message.revision(), message.sequence(), message.fireAt(), level.getGameTime());
    }
    static BreathTimeline.EyeFrame eye(EntityDragonBase dragon, float partial) {
        var level = level();
        var entry = ENTRIES.get(dragon.getUUID());
        if (level == null || entry == null || entry.entityId != dragon.getId() || suppressed(dragon)
                || DragonForms.state(dragon).dragonmaid$getAction() == 5) return BreathTimeline.EyeFrame.OPEN;
        return entry.timeline.eye(level.getGameTime() + partial);
    }
    static void tick() {
        var level = level();
        if (level == null) return;
        for (var iterator = ENTRIES.entrySet().iterator(); iterator.hasNext();) {
            var pair = iterator.next(); var entry = pair.getValue();
            var entity = level.getEntity(entry.entityId);
            if (entity == null) {
                if (level.getGameTime() - entry.seenAt > 100) iterator.remove();
            } else if (!(entity instanceof EntityDragonBase dragon) || !dragon.getUUID().equals(pair.getKey())) {
                iterator.remove();
            } else {
                entry.seenAt = level.getGameTime();
                updateSuppression(entry, dragon, level.getGameTime());
            }
        }
    }
    private static boolean suppressed(EntityDragonBase dragon) {
        return !DragonForms.isHumanoid(dragon) || dragon.isModelDead() || dragon.isSleeping()
                || dragon.isPassenger() || dragon.getCommand() == 1;
    }
    private static void updateSuppression(Entry entry, EntityDragonBase dragon, double now) {
        // A new-round packet can precede that tick's vanilla entity metadata (e.g. waking up).
        // Only invalidate an observed live round; until then the model's sleep/death branch wins.
        if (suppressed(dragon)) {
            if (entry.seenEligible) entry.timeline.cancel(now);
        } else {
            entry.seenEligible = true;
            if (ClientTailSweepAnimations.ownsPose(dragon)) entry.timeline.cancel(now);
        }
    }
    static BreathTimeline.Frame frame(EntityDragonBase dragon, float partial) {
        var level = level();
        var entry = ENTRIES.get(dragon.getUUID());
        if (level == null || entry == null || entry.entityId != dragon.getId()) return null;
        double now = level.getGameTime() + partial;
        updateSuppression(entry, dragon, now);
        return entry.timeline.frame(now);
    }
}
