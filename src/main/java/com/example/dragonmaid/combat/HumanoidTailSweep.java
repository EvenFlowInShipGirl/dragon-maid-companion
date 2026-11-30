package com.example.dragonmaid.combat;

import com.example.dragonmaid.animation.TailSweepState;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** One physical close-range attack, independent of the disabled native dragon tail attack. */
public final class HumanoidTailSweep {
    public static final int COOLDOWN_TICKS = 120;
    public static final int ACTION = 6;
    public static final float DAMAGE_MULTIPLIER = 1.5F;
    public static final double REACH_MULTIPLIER = 1.5;
    private final EntityDragonBase dragon;
    private final Set<UUID> attempted = new HashSet<>();
    private long startedAt = -1;
    private float yaw;
    private float damage;
    private int previousElapsed = -1;
    private boolean swung;
    private TailSweepState timeline;
    private LivingEntity primaryTarget;
    private LivingSealCombat.Attack sealAttack;

    public HumanoidTailSweep(EntityDragonBase dragon) { this.dragon = dragon; }

    public static double reach(EntityDragonBase dragon) {
        return HumanoidCombat.naturalClawReach(dragon) * REACH_MULTIPLIER
                * (NativeTailReach.enhanced(dragon) ? NativeTailReach.MULTIPLIER : 1.0);
    }

    public static boolean canAct(EntityDragonBase dragon) {
        return !dragon.level().isClientSide && DragonForms.isHumanoid(dragon)
                && !com.example.dragonmaid.movement.HumanoidFlight.airborne(dragon)
                && dragon.getDragonStage() >= 3 && dragon.isAlive() && !dragon.isRemoved()
                && !dragon.isModelDead() && !HumanoidLife.isInjured(dragon)
                && dragon.getCommand() != 1 && !dragon.isOrderedToSit() && !dragon.isSleeping()
                && !dragon.isPassenger() && !dragon.isNoAi() && !EntityGorgon.isStoneMob(dragon)
                && !dragon.isInWaterOrBubble() && !dragon.isInLava();
    }

    public boolean active() { return startedAt >= 0; }

    /** Called only when the existing melee scheduler can spend a normal attack. */
    public boolean tryStart(LivingEntity target) {
        if (target == null || !(dragon.level() instanceof ServerLevel level) || !canAct(dragon) || !dragon.onGround()
                || active() || HumanoidRoar.isRoaring(dragon)
                || !HumanoidTargetGoal.isEnemy(dragon, target)) return false;
        Vec3 direction = target.position().subtract(dragon.position());
        float candidateYaw = direction.horizontalDistanceSqr() < 1.0E-6 ? dragon.getYRot()
                : (float)(Mth.atan2(direction.z, direction.x) * (180.0 / Math.PI)) - 90F;
        List<TailSweepGeometry.Frame> frames = TailSweepGeometry.attackFrames(dragon, candidateYaw);
        boolean hasEnemy = false;
        for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class, bounds(frames),
                e -> HumanoidTargetGoal.isEnemy(dragon, e))) {
            if (!dragon.hasLineOfSight(enemy) || contact(level, dragon, enemy, frames, 0, frames.size() - 1) == null) continue;
            hasEnemy = true;
            break;
        }
        if (!hasEnemy) return false;
        primaryTarget = target;
        yaw = candidateYaw;
        startedAt = level.getGameTime();
        previousElapsed = -1;
        swung = false;
        damage = (float)dragon.getAttributeValue(Attributes.ATTACK_DAMAGE) * DAMAGE_MULTIPLIER;
        attempted.clear();
        HumanoidCombat.stopBreath(dragon);
        // Plant the feet after pursuit; later external knockback remains ordinary physics.
        dragon.setDeltaMovement(0, dragon.getDeltaMovement().y, 0);
        timeline = TailSweepSync.begin(dragon, yaw);
        holdPose();
        return true;
    }

    /** Returns true while this tick is owned by the animation, including its final recovery frame. */
    public boolean tick() {
        if (!active()) return false;
        long elapsedLong = dragon.level().getGameTime() - startedAt;
        if (!canAct(dragon) || elapsedLong < 0 || elapsedLong < previousElapsed || !TailSweepSync.isBusy(dragon)) {
            cancel();
            return false;
        }
        int elapsed = (int)elapsedLong;
        holdPose();
        if (!swung && elapsed >= timeline.swingTick() && elapsed <= timeline.hitEnd()) {
            dragon.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.9F, 0.8F);
            sealAttack = LivingSealCombat.beginAttack(dragon);
            swung = true;
        }
        // Do not replay missed impacts after an unload, time jump, or duplicate scheduler tick.
        if (elapsed >= timeline.hitStart() && elapsed <= timeline.hitEnd() && elapsed != previousElapsed
                && dragon.level() instanceof ServerLevel level) {
            List<TailSweepGeometry.Frame> frames = TailSweepGeometry.attackFrames(dragon, yaw);
            int from = timeline.hitFrameAt(elapsed - 1);
            int to = timeline.hitFrameAt(elapsed);
            wind(level, frames, from, to);
            FrostyTailParticles.humanoid(level, dragon, frames, from, to);
            hit(level, frames, from, to);
        }
        previousElapsed = elapsed;
        return true;
    }

    public void cancel() {
        if (!active()) return;
        TailSweepSync.cancel(dragon);
        startedAt = -1;
        timeline = null;
        primaryTarget = null;
        sealAttack = null;
        previousElapsed = -1;
        attempted.clear();
        if (DragonForms.state(dragon).dragonmaid$getAction() == ACTION)
            DragonForms.state(dragon).dragonmaid$setAction(0);
    }

    private void holdPose() {
        dragon.getNavigation().stop();
        dragon.setSpeed(0);
        dragon.xxa = dragon.zza = 0;
        dragon.setYRot(yaw);
        dragon.yRotO = yaw;
        dragon.yBodyRot = dragon.yBodyRotO = yaw;
        dragon.yHeadRot = dragon.yHeadRotO = yaw;
        dragon.getLookControl().setLookAt(dragon.getX() - Mth.sin(yaw * Mth.DEG_TO_RAD),
                dragon.getEyeY(), dragon.getZ() + Mth.cos(yaw * Mth.DEG_TO_RAD), 30, 30);
        DragonForms.state(dragon).dragonmaid$setAction(ACTION);
    }

    private void hit(ServerLevel level, List<TailSweepGeometry.Frame> frames, int from, int to) {
        for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class,
                bounds(frames.subList(from, to + 1)), e -> HumanoidTargetGoal.isEnemy(dragon, e))) {
            if (attempted.contains(enemy.getUUID()) || !HumanoidTargetGoal.isEnemy(dragon, enemy) || !dragon.hasLineOfSight(enemy)) continue;
            Vec3 contact = contact(level, dragon, enemy, frames, from, to);
            if (contact == null) continue;
            // Attempt exactly once, even if invulnerability or another mod rejects this damage.
            attempted.add(enemy.getUUID());
            if (!LivingSealCombat.hit(dragon, sealAttack, () -> DragonCombatAccessories.humanoidTail(
                    dragon, enemy, level.damageSources().mobAttack(dragon), damage, enemy == primaryTarget, false))) continue;
            level.sendParticles(ParticleTypes.CRIT, contact.x, contact.y, contact.z, 8, 0.12, 0.12, 0.12, 0.14);
            level.playSound(null, enemy.getX(), enemy.getY(), enemy.getZ(), SoundEvents.PLAYER_ATTACK_STRONG,
                    SoundSource.NEUTRAL, 0.65F, 0.85F);
        }
    }

    /** Only two attack ticks emit effects; the shared boundary sample is not emitted twice. */
    static void wind(ServerLevel level, List<TailSweepGeometry.Frame> frames, int from, int to) {
        int first = from == 0 ? 0 : from + 1;
        for (int index = first; index <= to; index++) {
            Vec3 point = frames.get(index).trailPoint();
            Vec3 tangent = point.subtract(frames.get(Math.max(0, index - 1)).trailPoint()).normalize().scale(0.035);
            level.sendParticles(ParticleTypes.POOF, point.x, point.y, point.z, 0,
                    tangent.x, 0.01, tangent.z, 1);
        }
        Vec3 point = frames.get((from + to) / 2).trailPoint();
        // Vanilla sweep uses x-speed as its size parameter, not as motion.
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, point.x, point.y, point.z, 0, 1.1, 0, 0, 1);
    }

    static Vec3 contact(ServerLevel level, EntityDragonBase dragon, LivingEntity enemy,
            List<TailSweepGeometry.Frame> frames, int from, int to) {
        for (int frame = from; frame <= to; frame++) {
            List<TailSweepGeometry.Sphere> current = frames.get(frame).spheres();
            List<TailSweepGeometry.Sphere> previous = frames.get(Math.max(from, frame - 1)).spheres();
            for (int part = 0; part < current.size(); part++) {
                TailSweepGeometry.Sphere a = previous.get(part), b = current.get(part);
                Vec3 contact = TailSweepCollision.contact(a.center(), b.center(), enemy.getBoundingBox(),
                        Math.max(a.radius(), b.radius()));
                if (contact == null) continue;
                // A visible head must not allow the lower sweeping tail to reach through a wall.
                Vec3 root = new Vec3(dragon.getX(), contact.y, dragon.getZ());
                if (level.clip(new ClipContext(root, contact, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, dragon)).getType() == HitResult.Type.MISS) return contact;
            }
        }
        return null;
    }

    static AABB bounds(List<TailSweepGeometry.Frame> frames) {
        AABB result = null;
        for (int frame = 0; frame < frames.size(); frame++) {
            List<TailSweepGeometry.Sphere> current = frames.get(frame).spheres();
            List<TailSweepGeometry.Sphere> previous = frames.get(Math.max(0, frame - 1)).spheres();
            List<TailSweepGeometry.Sphere> next = frames.get(Math.min(frames.size() - 1, frame + 1)).spheres();
            for (int part = 0; part < current.size(); part++) {
                TailSweepGeometry.Sphere sphere = current.get(part);
                // The narrow phase sweeps the larger endpoint radius. V2 scales the
                // tail, so its broad phase must enclose that radius at both ends too.
                double radius = Math.max(sphere.radius(), Math.max(previous.get(part).radius(), next.get(part).radius()));
                Vec3 center = sphere.center();
                AABB box = new AABB(center, center).inflate(radius);
                result = result == null ? box : result.minmax(box);
            }
        }
        return result;
    }
}
