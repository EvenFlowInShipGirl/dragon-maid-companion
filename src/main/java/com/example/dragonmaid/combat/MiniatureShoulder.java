package com.example.dragonmaid.combat;

import com.example.dragonmaid.accessory.MiniatureForm;
import com.example.dragonmaid.compat.CompanionRelations;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.network.MiniatureAimMessage;
import com.example.dragonmaid.network.DragonNetwork;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Shoulder dragons share the nearby threat search. The cache retains no entities or levels. */
@Mod.EventBusSubscriber(modid = "dragonmaid")
public final class MiniatureShoulder {
    public interface AimHolder {
        int dragonmaid$shoulderAim();
        void dragonmaid$shoulderAim(int id);
    }
    private record Nearby(long sampled, double range, List<UUID> threats) {}
    private static final Map<Player, Nearby> NEARBY = new WeakHashMap<>();
    private MiniatureShoulder() {}

    public static LivingEntity target(EntityDragonBase dragon, double range) {
        if (!(dragon.level() instanceof ServerLevel)) return null;
        LivingEntity selected = select(dragon, range);
        int id = selected == null ? -1 : selected.getId();
        AimHolder holder = (AimHolder) dragon;
        if (id != holder.dragonmaid$shoulderAim()) {
            holder.dragonmaid$shoulderAim(id);
            DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon),
                    MiniatureAimMessage.of(dragon, id));
        }
        return selected;
    }

    @SubscribeEvent public static void track(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof EntityDragonBase dragon
                && dragon.getVehicle() instanceof Player && ((AimHolder) dragon).dragonmaid$shoulderAim() >= 0)
            DragonNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    MiniatureAimMessage.of(dragon, ((AimHolder) dragon).dragonmaid$shoulderAim()));
    }

    /** Native updateRiding sets the passive hatchling's facing to the carrier's every tick.
     * Keep its shoulder position but turn an active turret toward the actual firing line. */
    public static void faceTarget(EntityDragonBase dragon) {
        int id = ((AimHolder) dragon).dragonmaid$shoulderAim();
        if (id < 0 || !MiniatureForm.isMatureMini(dragon) || dragon.isSleeping()
                || !(dragon.getVehicle() instanceof Player) || dragon.burningTarget != null
                || !(dragon.level().getEntity(id) instanceof LivingEntity enemy) || !enemy.isAlive()) return;
        var delta = enemy.getBoundingBox().getCenter().subtract(dragon.getEyePosition());
        float yaw = (float)Math.toDegrees(Mth.atan2(-delta.x, delta.z));
        float pitch = (float)-Math.toDegrees(Mth.atan2(delta.y, delta.horizontalDistance()));
        dragon.setYRot(Mth.approachDegrees(dragon.yRotO, yaw, 45));
        dragon.setYHeadRot(dragon.getYRot());
        dragon.setYBodyRot(dragon.getYRot());
        dragon.setXRot(Mth.approachDegrees(dragon.xRotO, pitch, 30));
    }

    private static LivingEntity select(EntityDragonBase dragon, double range) {
        if (!(dragon.level() instanceof ServerLevel level) || !(dragon.getVehicle() instanceof Player owner)
                || !owner.isAlive() || owner.isSpectator() || !dragon.isOwnedBy(owner)
                || !MiniatureForm.isMatureMini(dragon) || dragon.isNoAi() || dragon.isSleeping()
                || dragon.getCommand() == 1 || dragon.isOrderedToSit()
                || EntityGorgon.isStoneMob(dragon)) return null;
        double reach = range * range;
        LivingEntity threat = owner.getLastHurtByMob();
        if (recent(owner, owner.getLastHurtByMobTimestamp()) && eligible(dragon, threat, reach)) return threat;
        threat = owner.getLastHurtMob();
        if (recent(owner, owner.getLastHurtMobTimestamp()) && eligible(dragon, threat, reach)) return threat;
        threat = CompanionDefense.recentAttacker(dragon);
        if (eligible(dragon, threat, reach)) return threat;
        long now = level.getGameTime();
        Nearby nearby = NEARBY.get(owner);
        if (nearby == null || now < nearby.sampled() || now - nearby.sampled() >= 10 || range > nearby.range()) {
            // The carrier's nearby cache is shared, but each perched dragon has its own rules.
            List<UUID> attackers = level.getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(range + 2))
                    .stream().map(Mob::getUUID).toList();
            nearby = new Nearby(now, range, attackers);
            NEARBY.put(owner, nearby);
        }
        LivingEntity best = null;
        double bestDistance = reach;
        for (UUID id : nearby.threats()) {
            if (level.getEntity(id) instanceof Mob mob
                    && (threatensOwnerOrPet(mob, owner) || HumanoidTargetGoal.patrolCandidate(dragon, mob)
                        && DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() >= 1)
                    && eligible(dragon, mob, bestDistance)) {
                best = mob;
                bestDistance = dragon.distanceToSqr(mob);
            }
        }
        return best;
    }

    private static boolean recent(LivingEntity actor, int timestamp) {
        int age = actor.tickCount - timestamp;
        return age >= 0 && age <= 100;
    }

    private static boolean threatensOwnerOrPet(Mob mob, Player owner) {
        LivingEntity victim = mob.getTarget();
        return victim == owner || victim != null && victim.isAlive()
                && CompanionRelations.protectedOwners(victim).contains(owner.getUUID());
    }

    private static boolean eligible(EntityDragonBase dragon, LivingEntity enemy, double distanceSqr) {
        return enemy != null && !enemy.isRemoved() && dragon.distanceToSqr(enemy) <= distanceSqr
                && HumanoidTargetGoal.isEnemy(dragon, enemy) && dragon.hasLineOfSight(enemy);
    }
}
