package com.example.dragonmaid.combat;

import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.animation.TailSweepState;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** A single committed thrust per enemy until combat ends or a new breath starts. */
final class HumanoidWingThrust {
    private static final int DISENGAGE_TICKS = 20;
    private final EntityDragonBase dragon;
    private final Set<UUID> opened = new HashSet<>();
    private TailSweepState timeline;
    private LivingEntity target;
    private ItemStack weapon;
    private Vec3 heading;
    private int previous;
    private double remaining;
    private long disengagingSince = -1;

    HumanoidWingThrust(EntityDragonBase dragon) { this.dragon = dragon; }

    void refresh() {
        opened.clear();
        disengagingSince = -1;
    }

    void observeCombat() {
        if (opened.isEmpty()) return;
        LivingEntity enemy = dragon.getTarget();
        boolean engaged = enemy != null && !dragon.isSleeping() && dragon.getCommand() != 1
                && !dragon.isPassenger() && !dragon.isVehicle()
                && (dragon.getCommand() != 2 || GuardEscort.owner(dragon) != null)
                && HumanoidTargetGoal.isEnemy(dragon, enemy) && GuardEscort.reachableTarget(dragon, enemy);
        long now = dragon.level().getGameTime();
        if (disengagingSince >= 0 && now - disengagingSince >= DISENGAGE_TICKS) refresh();
        else if (engaged) disengagingSince = -1;
        else if (disengagingSince < 0) disengagingSince = now;
    }

    boolean tryStart(LivingEntity enemy, boolean visible, double distance) {
        if (!visible || distance > 6 || opened.contains(enemy.getUUID()) || !SpecialWeapons.wingGuard(dragon)
                || !HumanoidTailSweep.canAct(dragon) || !dragon.onGround() || dragon.isLeashed() || dragon.isVehicle()
                || HumanoidRoar.isRoaring(dragon)) return false;
        ItemStack main = DragonHands.availableMainHand(dragon);
        if (!SpecialWeapons.eligibleForFirstThrust(main) || GuardEscort.hasChain(dragon)) return false;
        float yaw = HumanoidArmedSweep.face(dragon, enemy);
        timeline = TailSweepSync.begin(dragon, yaw, TailSweepState.THRUST);
        target = enemy;
        weapon = main;
        heading = Vec3.directionFromRotation(0, yaw);
        remaining = Math.min(3.3, Math.max(0, distance - 1.9));
        previous = 0;
        opened.add(enemy.getUUID());
        hold();
        return true;
    }

    boolean tick() {
        if (timeline == null) return false;
        long elapsed = dragon.level().getGameTime() - timeline.startedAt();
        if (!TailSweepSync.isBusy(dragon) || elapsed < previous || !HumanoidTailSweep.canAct(dragon)
                || dragon.isLeashed() || dragon.isVehicle() || !SpecialWeapons.wingGuard(dragon)
                || elapsed <= TailSweepState.THRUST_HIT && DragonHands.availableMainHand(dragon) != weapon) {
            cancel();
            return false;
        }
        if (elapsed == previous) return true;
        hold();
        if (elapsed >= 13 && elapsed < TailSweepState.THRUST_HIT && validTarget() && dragon.onGround()) {
            Vec3 toward = target.position().subtract(dragon.position());
            double step = Math.min(.36, Math.min(remaining, toward.dot(heading) - 1.9));
            if (step > 0) {
                Vec3 delta = heading.scale(step);
                if (HumanoidArmedSweep.supported(dragon, dragon.position().add(delta), dragon.getY())
                        && HumanoidArmedSweep.clear(dragon, dragon.getBoundingBox().expandTowards(delta).deflate(.01))) {
                    dragon.setDeltaMovement(delta.x, dragon.getDeltaMovement().y, delta.z);
                    dragon.hasImpulse = true;
                    remaining -= step;
                }
            }
        }
        if (elapsed == TailSweepState.THRUST_HIT) {
            dragon.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 1.1F);
            Vec3 toward = target.position().subtract(dragon.position());
            double reach = HumanoidCombat.clawReach(dragon) + .4;
            double forward = toward.dot(heading);
            if (validTarget() && toward.lengthSqr() <= reach * reach
                    && (toward.horizontalDistanceSqr() <= .25 || forward >= toward.horizontalDistance() * .5)
                    && HumanoidCombat.wingThrust(dragon, target, weapon))
                dragon.playSound(SoundEvents.PLAYER_ATTACK_STRONG, 1F, 1F);
        }
        previous = (int)elapsed;
        return true;
    }

    private boolean validTarget() {
        return target.level() == dragon.level() && HumanoidTargetGoal.isEnemy(dragon, target)
                && GuardEscort.reachableTarget(dragon, target) && dragon.hasLineOfSight(target);
    }

    private void hold() {
        dragon.setDeltaMovement(0, dragon.getDeltaMovement().y, 0);
        HumanoidArmedSweep.hold(dragon, timeline.yaw());
    }

    void cancel() {
        if (timeline == null) return;
        TailSweepSync.cancel(dragon);
        timeline = null;
        target = null;
        weapon = null;
        dragon.setDeltaMovement(0, dragon.getDeltaMovement().y, 0);
        if (DragonForms.state(dragon).dragonmaid$getAction() == HumanoidTailSweep.ACTION)
            DragonForms.state(dragon).dragonmaid$setAction(0);
    }
}
