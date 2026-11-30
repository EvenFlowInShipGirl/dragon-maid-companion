package com.example.dragonmaid.combat;

import com.example.dragonmaid.accessory.MiniatureForm;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import com.github.alexthe666.iceandfire.entity.IafDragonAttacks;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;

/** Starts IAF's actual airborne TACKLE; its flight manager and contact damage do the attack. */
public final class MiniaturePounce {
    private static final Map<EntityDragonBase, Flight> STARTED = new WeakHashMap<>();
    private static final class Flight {
        final long started;
        boolean finishing;
        Flight(EntityDragonBase dragon) { started = dragon.level().getGameTime(); }
    }

    private MiniaturePounce() {}

    public static boolean isPouncing(EntityDragonBase dragon) {
        return STARTED.containsKey(dragon) || nativePounce(dragon);
    }

    private static boolean nativePounce(EntityDragonBase dragon) {
        return MiniatureForm.isMatureMini(dragon) && !dragon.isPassenger() && !dragon.isVehicle()
                && !dragon.onGround() && (dragon.isTackling()
                || dragon.isFlying() && dragon.airAttack == IafDragonAttacks.Air.TACKLE && dragon.getTarget() != null);
    }

    /** Call before choosing a breath attack so the whole airborne recovery remains breath-free. */
    public static void tick(EntityDragonBase dragon) {
        Flight flight = STARTED.get(dragon);
        if (flight == null) {
            if (!nativePounce(dragon)) return;
            flight = new Flight(dragon);
            STARTED.put(dragon, flight);
        }
        if (!MiniatureForm.isMatureMini(dragon) || dragon.isNoAi() || dragon.isPassenger()
                || dragon.isVehicle() || dragon.isSleeping() || dragon.getCommand() == 1
                || HumanoidLife.isInjured(dragon) || EntityGorgon.isStoneMob(dragon)
                || dragon.isInWater()) {
            finish(dragon);
            return;
        }
        dragon.setBreathingFire(false);
        long elapsed = dragon.level().getGameTime() - flight.started;
        // A native hit clears flying and rerolls attacks. Let ordinary gravity finish the landing.
        if (dragon.onGround() && elapsed > 0) {
            finish(dragon);
        } else if (flight.finishing || !dragon.isFlying() || dragon.usingGroundAttack
                || elapsed >= 30 || dragon.horizontalCollision || dragon.getTarget() == null
                || !HumanoidTargetGoal.isEnemy(dragon, dragon.getTarget())) {
            flight.finishing = true;
            dragon.setFlying(false);
            dragon.setHovering(false);
            dragon.setTackling(false);
            dragon.usingGroundAttack = true;
            var motion = dragon.getDeltaMovement();
            dragon.setDeltaMovement(motion.x * 0.4, Math.min(0, motion.y), motion.z * 0.4);
        } else {
            limitSpeed(dragon);
        }
    }

    /** Preserve the flight manager's steering while capping accumulated tackle speed. */
    public static void limitSpeed(EntityDragonBase dragon) {
        if (!isPouncing(dragon)) return;
        var motion = dragon.getDeltaMovement();
        double cap = Math.min(MiniatureBalance.pounceSpeed.get(), MiniatureForm.movementLimit(dragon) * 3);
        if (motion.lengthSqr() > cap * cap) dragon.setDeltaMovement(motion.normalize().scale(cap));
    }

    public static boolean tryStart(EntityDragonBase dragon, LivingEntity target) {
        if (isPouncing(dragon) || !MiniatureForm.isMatureMini(dragon) || !dragon.canMove()
                || dragon.isNoAi() || !dragon.onGround() || dragon.isFlying() || dragon.isHovering()
                || dragon.isInWater() || dragon.isPassenger() || dragon.isVehicle()
                || dragon.getCommand() == 1 || dragon.isSleeping() || HumanoidLife.isInjured(dragon)
                || EntityGorgon.isStoneMob(dragon)
                || !HumanoidTargetGoal.isEnemy(dragon, target) || !dragon.hasLineOfSight(target)) return false;
        var animation = dragon.getAnimation();
        if (animation != EntityDragonBase.NO_ANIMATION
                && !(animation == EntityDragonBase.ANIMATION_BITE && dragon.getAnimationTick() < 4)) return false;
        double distance = dragon.position().distanceToSqr(target.position());
        if (MiniatureMelee.inReach(dragon,target) || distance > Math.pow(MiniatureBalance.pounceRange.get(), 2)
                || Math.abs(target.getY() - dragon.getY()) > 2
                || !dragon.level().noCollision(dragon, dragon.getBoundingBox().move(0, 0.5, 0))) return false;
        STARTED.put(dragon, new Flight(dragon));
        dragon.getNavigation().stop();
        dragon.setAnimation(EntityDragonBase.NO_ANIMATION);
        dragon.setBreathingFire(false);
        dragon.airAttack = IafDragonAttacks.Air.TACKLE;
        dragon.usingGroundAttack = false;
        dragon.flyTicks = 0;
        dragon.tacklingTicks = 0;
        dragon.setHovering(false);
        dragon.setFlying(true);
        dragon.setTackling(true);
        // Native takeoff normally follows its hover phase. Start at that flight transition,
        // then let its flight manager and each species' TACKLE acceleration move the dragon.
        dragon.setOnGround(false);
        dragon.flightManager.setFlightTarget(target.getEyePosition());
        return true;
    }

    private static void finish(EntityDragonBase dragon) {
        STARTED.remove(dragon);
        dragon.setTackling(false);
        dragon.setFlying(false);
        dragon.setHovering(false);
        dragon.usingGroundAttack = true;
    }
}
