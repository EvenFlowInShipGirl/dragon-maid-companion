package com.example.dragonmaid.combat;

import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** A single draw opportunity per close encounter, charged during time spent apart. */
final class DragonKatanaOpener {
    private static final double LEAVE_MARGIN = 0.5;
    private static final int APPROACH_TICKS = 12;

    private final EntityDragonBase dragon;
    private boolean close, opening;
    private long leftAt = -1, approachUntil = -1, nextPath;
    private float charge, committedCharge;
    private LivingEntity target;
    private ItemStack weapon = ItemStack.EMPTY;
    private long started;

    DragonKatanaOpener(EntityDragonBase dragon) {
        this.dragon = dragon;
    }

    void observe(LivingEntity enemy) {
        if (!(dragon instanceof EntityLightningDragon) || !SpecialWeapons.trained(dragon)
                || dragon.getCommand() == 1 || dragon.isSleeping() || dragon.isPassenger() || dragon.isModelDead()) {
            leave();
            return;
        }
        if (enemy == null || !enemy.isAlive() || enemy.level() != dragon.level()) {
            leave();
            return;
        }
        double reach = DragonCombatAccessories.clawRadius(dragon, HumanoidCombat.clawReach(dragon));
        double distance = dragon.distanceTo(enemy);
        if (close) {
            if (distance > reach + LEAVE_MARGIN) leave();
        } else if (distance <= reach) {
            long now = dragon.level().getGameTime();
            charge = leftAt < 0 ? 1 : KatanaCharge.progress(now - leftAt);
            close = opening = true;
        }
    }

    void leave() {
        if (!close) return;
        close = false;
        opening = false;
        approachUntil = -1;
        leftAt = dragon.level().getGameTime();
    }

    void consumeOpening() {
        opening = false;
        approachUntil = -1;
    }

    boolean tryStart(LivingEntity enemy, boolean visible, double distance) {
        if (!opening || !visible || !dragon.onGround() || !HumanoidTailSweep.canAct(dragon)
                || HumanoidRoar.isRoaring(dragon)) return false;
        ItemStack held = DragonHands.availableMainHand(dragon);
        if (!SpecialWeapons.isKatana(held)) return false;
        long now = dragon.level().getGameTime();
        if (distance > KatanaCharge.radius(charge)) {
            // A partially charged draw has shorter reach. Briefly close the gap,
            // then fall back to ordinary combat if the enemy cannot be reached.
            if (approachUntil < 0) {
                approachUntil = now + APPROACH_TICKS;
                nextPath = now;
            }
            if (now >= approachUntil) {
                consumeOpening();
                return false;
            }
            if (now >= nextPath) {
                nextPath = now + 6;
                dragon.getNavigation().moveTo(enemy, 0.85);
            }
            return true;
        }
        consumeOpening();
        started = now;
        committedCharge = charge;
        weapon = held;
        target = enemy;
        dragon.getNavigation().stop();
        BladeMotion.begin(dragon, BladeMotion.KATANA_CHARGE);
        int chargeTicks = Math.round(committedCharge * KatanaCharge.FULL_TICKS);
        BladeCombat.showChargeParticles(dragon, chargeTicks);
        BladeCombat.playChargeCue(dragon, KatanaCharge.stage(chargeTicks));
        return true;
    }

    boolean tick() {
        if (target == null) return false;
        long drawTick = dragon.level().getGameTime() - started - BladeMotion.KATANA_WINDUP;
        if (drawTick >= BladeMotion.KATANA_FINISH) {
            clear();
            return false;
        }
        if (!HumanoidTailSweep.canAct(dragon) || !SpecialWeapons.trained(dragon)
                || DragonHands.availableMainHand(dragon) != weapon) {
            cancel();
            return false;
        }
        boolean canAim = dragon.getTarget() == target && HumanoidTargetGoal.isEnemy(dragon, target)
                && GuardEscort.reachableTarget(dragon, target);
        if (!canAim && drawTick < 0) {
            cancel();
            return false;
        }
        if (canAim && drawTick <= BladeMotion.KATANA_HIT) dragon.getLookControl().setLookAt(target, 30, 30);
        if (drawTick == 0) BladeMotion.begin(dragon, BladeMotion.KATANA_RELEASE);
        if (drawTick == BladeMotion.KATANA_HIT && canAim) BladeCombat.draw(dragon, weapon, committedCharge);
        return true;
    }

    void cancel() {
        if (target == null) return;
        clear();
        BladeMotion.begin(dragon, BladeMotion.KATANA_CANCEL);
    }

    private void clear() {
        target = null;
        weapon = ItemStack.EMPTY;
        var state = DragonForms.state(dragon);
        int action = state.dragonmaid$getAction();
        if (action == BladeMotion.KATANA_CHARGE || action == BladeMotion.KATANA_RELEASE)
            state.dragonmaid$setAction(0);
    }
}
