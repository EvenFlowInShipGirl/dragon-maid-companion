package com.example.dragonmaid.combat;

import com.example.dragonmaid.compat.HumanoidForge;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Vanilla look goals run within the humanoid goal, which owns the normal LOOK flag. */
public final class HumanoidIdleLook {
    public static final double RANGE = 6.0D;
    private final EntityDragonBase dragon;
    private final GoalSelector selector;
    private UUID lastWatched;
    private long nextAirLook, airLookUntil, nextVisibilityCheck;
    private LivingEntity airWatch;
    private Vec3 airDirection;

    public HumanoidIdleLook(EntityDragonBase dragon) {
        this.dragon = dragon;
        this.selector = new GoalSelector(() -> dragon.level().getProfiler());
        // Preserve Dragon Maid's choice of nearby living companions, while inheriting
        // vanilla's random start probability, duration, and look-control behavior.
        selector.addGoal(1, new LookAtPlayerGoal(dragon, LivingEntity.class, (float) RANGE) {
            @Override public boolean canUse() {
                if (mob.getRandom().nextFloat() >= probability) return false;
                var candidates = dragon.level().getEntitiesOfClass(LivingEntity.class,
                        dragon.getBoundingBox().inflate(RANGE, 3.0D, RANGE),
                        target -> valid(target) && dragon.hasLineOfSight(target));
                if (candidates.size() > 1 && lastWatched != null)
                    candidates.removeIf(target -> lastWatched.equals(target.getUUID()));
                if (candidates.isEmpty()) return false;
                lookAt = candidates.get(dragon.getRandom().nextInt(candidates.size()));
                lastWatched = lookAt.getUUID();
                return true;
            }
        });
        // Like the original goal, aim at an empty direction while stationary. The
        // parent goal owns MOVE, so explicitly yield if an escort starts walking.
        selector.addGoal(2, new RandomLookAroundGoal(dragon) {
            private boolean still() {
                return dragon.getNavigation().isDone()
                        && dragon.getDeltaMovement().horizontalDistanceSqr() < 0.0004D;
            }
            @Override public boolean canUse() { return still() && super.canUse(); }
            @Override public boolean canContinueToUse() { return still() && super.canContinueToUse(); }
        });
    }

    /** A glance can coexist with travel and swimming, but never with action poses. */
    public static boolean eligible(EntityDragonBase dragon) {
        return !dragon.level().isClientSide && poseAllowsLooking(dragon);
    }

    /** Shared by the server look goals and the seated client/body layers. */
    public static boolean seatedGlance(EntityDragonBase dragon) {
        return DragonForms.isSeated(dragon) && poseAllowsLooking(dragon);
    }

    /** The immobile tail-tick path runs after Mob's usual body/head update. */
    public static void limitSeatedHead(EntityDragonBase dragon) {
        dragon.yBodyRot = dragon.getYRot();
        float offset = Mth.clamp(Mth.wrapDegrees(dragon.getYHeadRot() - dragon.yBodyRot), -45, 45);
        dragon.setYHeadRot(dragon.yBodyRot + offset);
    }

    private static boolean poseAllowsLooking(EntityDragonBase dragon) {
        boolean seated = DragonForms.isSeated(dragon);
        boolean seatedSpecies = dragon instanceof EntityFireDragon || dragon instanceof EntityIceDragon;
        boolean airborne = HumanoidFlight.autonomousInAir(dragon);
        return DragonForms.isHumanoid(dragon)
                && dragon.isAlive() && !dragon.isRemoved() && !dragon.isModelDead() && !dragon.isNoAi()
                && !dragon.isSleeping() && (seated
                    ? seatedSpecies && dragon.onGround() && !dragon.isInWaterOrBubble()
                    : dragon.getCommand() != 1)
                && !dragon.isPassenger() && !dragon.isVehicle()
                && (dragon.onGround() || dragon.isInWaterOrBubble() || airborne) && !dragon.isInLava()
                && dragon.getTarget() == null && !dragon.isTackling() && !dragon.isBreathingFire()
                && dragon.burningTarget == null && DragonForms.state(dragon).dragonmaid$getAction() == 0
                && dragon.getAttackAnim(1.0F) <= 0 && !HumanoidRoar.isRoaring(dragon)
                && !TailSweepSync.isBusy(dragon) && !HumanoidForge.isWorking(dragon);
    }

    private boolean valid(LivingEntity target) {
        return target != dragon && target.level() == dragon.level() && target.isAlive()
                && !target.isRemoved() && !target.isSpectator() && !target.isInvisible()
                && target.canBeSeenByAnyone() && dragon.distanceToSqr(target) <= RANGE * RANGE;
    }

    public boolean tick() {
        if (!eligible(dragon)) { reset(); return false; }
        if (HumanoidFlight.autonomousInAir(dragon)) return tickAirLook();
        // Mob.serverAiStep schedules the selector every other tick, while goals
        // requesting every-tick updates continue on intervening ticks.
        if ((dragon.level().getServer().getTickCount() + dragon.getId()) % 2 != 0 && dragon.tickCount > 1)
            selector.tickRunningGoals(false);
        else selector.tick();
        boolean looking = selector.getRunningGoals().findAny().isPresent();
        DragonForms.state(dragon).dragonmaid$setIdleLooking(looking);
        return looking;
    }

    private boolean tickAirLook() {
        long now = dragon.level().getGameTime();
        var random = dragon.getRandom();
        if (nextAirLook == 0) nextAirLook = now + 16 + random.nextInt(41);
        if (now >= nextAirLook) {
            airWatch = null;
            int choice = random.nextInt(3);
            LivingEntity owner = dragon.getOwner();
            if (choice == 0 && owner != null && valid(owner)
                    && dragon.hasLineOfSight(owner)) {
                airWatch = owner;
            } else if (choice != 2) {
                var candidates = dragon.level().getEntitiesOfClass(LivingEntity.class,
                        dragon.getBoundingBox().inflate(RANGE, 3, RANGE),
                        target -> valid(target) && dragon.hasLineOfSight(target));
                if (candidates.size() > 1 && lastWatched != null)
                    candidates.removeIf(target -> lastWatched.equals(target.getUUID()));
                if (!candidates.isEmpty()) airWatch = candidates.get(random.nextInt(candidates.size()));
            }
            if (airWatch != null) lastWatched = airWatch.getUUID();
            nextVisibilityCheck = now + 8;
            airDirection = airWatch == null ? Vec3.directionFromRotation(random.nextFloat() * 30 - 15,
                    dragon.getYRot() + random.nextFloat() * 160 - 80) : null;
            airLookUntil = now + 20 + random.nextInt(21);
            nextAirLook = airLookUntil + 40 + random.nextInt(81);
        }
        Vec3 lookAt = null;
        if (now < airLookUntil) {
            if (airWatch != null && valid(airWatch) && airWatchVisible(now))
                lookAt = airWatch.getEyePosition();
            else if (airDirection != null) lookAt = dragon.getEyePosition().add(airDirection.scale(RANGE));
        }
        if (lookAt != null) HumanoidFlight.of(dragon).glance(lookAt, false);
        else {
            airWatch = null;
            airDirection = null;
        }
        DragonForms.state(dragon).dragonmaid$setIdleLooking(lookAt != null);
        return lookAt != null;
    }

    private boolean airWatchVisible(long now) {
        if (now < nextVisibilityCheck) return true;
        nextVisibilityCheck = now + 8;
        return dragon.getSensing().hasLineOfSight(airWatch);
    }

    public void reset() {
        if (!dragon.level().isClientSide) {
            selector.getRunningGoals().forEach(Goal::stop);
            nextAirLook = airLookUntil = 0;
            airWatch = null;
            airDirection = null;
            DragonForms.state(dragon).dragonmaid$setIdleLooking(false);
        }
    }
}
