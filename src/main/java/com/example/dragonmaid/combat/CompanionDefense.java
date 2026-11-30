package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.compat.CompanionRelations;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Local, short-lived alerts from actual companion damage; never scans the world's pets. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class CompanionDefense {
    private static final int MEMORY_TICKS = 100;
    private static final int MAX_ATTACKERS = 16;
    private record Threat(UUID attacker, UUID victim, ResourceKey<Level> dimension, long time, long revision) {}
    private static final class Alerts {
        final Map<UUID, Threat> attackers = new LinkedHashMap<>();
        Threat latest;
    }
    // Values hold no entity/world references, allowing disconnected players and unloaded dragons to disappear.
    private static final Map<Player, Alerts> ALERTS = new WeakHashMap<>();
    private static final Map<EntityDragonBase, Long> NOTIFIED = new WeakHashMap<>();
    private static long revision;

    private CompanionDefense() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void companionDamaged(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level) || victim instanceof Player || event.getAmount() <= 0
                || !(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == victim) return;
        for (UUID ownerId : CompanionRelations.protectedOwners(victim)) {
            Player owner = level.getPlayerByUUID(ownerId);
            if (owner == null || !owner.isAlive() || owner.isSpectator() || attacker == owner
                    || owner.isAlliedTo(attacker) || CompanionRelations.protectedOwners(attacker).contains(ownerId)) continue;
            Alerts alerts = ALERTS.computeIfAbsent(owner, ignored -> new Alerts());
            long now = level.getGameTime();
            alerts.attackers.values().removeIf(threat -> !recent(threat, level));
            Threat threat = new Threat(attacker.getUUID(), victim.getUUID(), level.dimension(), now, ++revision);
            alerts.attackers.remove(attacker.getUUID());
            alerts.attackers.put(attacker.getUUID(), threat);
            while (alerts.attackers.size() > MAX_ATTACKERS)
                alerts.attackers.remove(alerts.attackers.keySet().iterator().next());
            alerts.latest = threat;
        }
    }

    private static boolean recent(Threat threat, Level level) {
        long age = level.getGameTime() - threat.time;
        return threat.dimension.equals(level.dimension()) && age >= 0 && age <= MEMORY_TICKS;
    }

    private static Alerts alerts(EntityDragonBase dragon) {
        if (!(dragon.level() instanceof ServerLevel)) return null;
        return dragon.getOwner() instanceof Player owner && owner.isAlive() && !owner.isSpectator()
                && owner.level() == dragon.level() ? ALERTS.get(owner) : null;
    }

    private static boolean valid(EntityDragonBase dragon, Threat threat) {
        if (threat == null || threat.victim.equals(dragon.getUUID()) || !recent(threat, dragon.level())
                || !(dragon.level() instanceof ServerLevel level)) return false;
        // A killed/unloaded companion can still be avenged briefly, but a transferred companion is no longer ours.
        var victim = level.getEntity(threat.victim);
        return victim == null || victim instanceof LivingEntity living
                && CompanionRelations.protectedOwners(living).contains(dragon.getOwnerUUID());
    }

    public static long revision(EntityDragonBase dragon, LivingEntity attacker) {
        Alerts alerts = alerts(dragon);
        Threat threat = alerts == null ? null : alerts.attackers.get(attacker.getUUID());
        return valid(dragon, threat) ? threat.revision : -1;
    }

    public static boolean isThreat(EntityDragonBase dragon, LivingEntity attacker) {
        if (dragon.getOwnerUUID() == null) return false;
        // A mob already targeting a companion is an immediate threat, even before its first successful hit.
        if (attacker instanceof Mob mob) {
            LivingEntity victim = mob.getTarget();
            if (victim != null && victim.isAlive() && victim.level() == dragon.level()
                    && CompanionRelations.protectedOwners(victim).contains(dragon.getOwnerUUID())) return true;
        }
        return revision(dragon, attacker) >= 0;
    }

    public static LivingEntity recentAttacker(EntityDragonBase dragon) {
        Alerts alerts = alerts(dragon);
        if (alerts == null || !valid(dragon, alerts.latest)) return null;
        var attacker = ((ServerLevel) dragon.level()).getEntity(alerts.latest.attacker);
        return attacker instanceof LivingEntity living ? living : null;
    }

    /** The same threat and distance checks used when a new alert wakes the dragon. */
    public static boolean canAssist(EntityDragonBase dragon, LivingEntity attacker) {
        return attacker != null && !attacker.isRemoved() && HumanoidTargetGoal.isEnemy(dragon, attacker)
                && GuardEscort.reachableTarget(dragon, attacker)
                && (GuardEscort.owner(dragon) != null || dragon.distanceToSqr(attacker) <= 576);
    }

    /** Frozen, injured, mounted or ownerless dragons must not have their orders changed by an alert. */
    public static boolean canRespond(EntityDragonBase dragon) {
        return dragon.level() instanceof ServerLevel && dragon.isTame() && dragon.isAlive()
                && !dragon.isRemoved() && !dragon.isModelDead() && !dragon.isNoAi()
                && !dragon.isPassenger() && dragon.getControllingPassenger() == null
                && !EntityGorgon.isStoneMob(dragon)
                && dragon.getOwner() instanceof Player owner && owner.isAlive() && !owner.isSpectator()
                && owner.level() == dragon.level();
    }

    /** Reuses the existing dragon tick and wake/rest rules; at most one notification per new alert. */
    public static void tick(EntityDragonBase dragon) {
        if (!canRespond(dragon)) return;
        Alerts alerts = alerts(dragon);
        if (alerts == null || alerts.latest == null || NOTIFIED.getOrDefault(dragon, -1L) == alerts.latest.revision) return;
        if (!valid(dragon, alerts.latest)) {
            NOTIFIED.put(dragon, alerts.latest.revision);
            return;
        }
        LivingEntity attacker = recentAttacker(dragon);
        if (canAssist(dragon, attacker)) {
            NOTIFIED.put(dragon, alerts.latest.revision);
            DragonForms.state(dragon).dragonmaid$wakeForCompanionDamage(attacker);
        }
    }
}
