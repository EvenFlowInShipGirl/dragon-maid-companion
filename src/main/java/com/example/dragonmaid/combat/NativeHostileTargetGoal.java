package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;

import java.util.Comparator;
import java.util.EnumSet;

/** Learned vigilance fills the native escort's deliberate gap in proactive targeting. */
public final class NativeHostileTargetGoal extends Goal {
    private final EntityDragonBase dragon;
    private LivingEntity selected;
    private int nextScan;
    private int unseenTicks;

    public NativeHostileTargetGoal(EntityDragonBase dragon) {
        this.dragon = dragon;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    private boolean available() {
        return !DragonForms.isHumanoid(dragon) && DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() >= 1
                && WildDragonCombat.canAcquireTargets(dragon) && dragon.canMove()
                && dragon.getControllingPassenger() == null;
    }

    private boolean eligible(LivingEntity candidate) {
        return candidate instanceof Enemy && HumanoidTargetGoal.isEnemy(dragon, candidate)
                && GuardEscort.reachableTarget(dragon, candidate)
                && (GuardEscort.owner(dragon) != null || dragon.distanceToSqr(candidate) <= 24 * 24);
    }

    @Override public boolean canUse() {
        if (!available() || dragon.getTarget() != null || dragon.tickCount < nextScan) return false;
        nextScan = dragon.tickCount + 10;
        LivingEntity owner = GuardEscort.owner(dragon);
        LivingEntity origin = owner == null ? dragon : owner;
        double range = owner == null ? 24.0
                : com.example.dragonmaid.accessory.MiniatureForm.hasDragonEffect(dragon) ? MiniatureEscortGoal.combatRadius()
                : DragonMaidConfig.GUARD_COMBAT_RADIUS.get() + BreathProfile.forDragon(dragon).range();
        selected = dragon.level().getEntitiesOfClass(Mob.class, origin.getBoundingBox().inflate(range),
                        candidate -> eligible(candidate) && dragon.hasLineOfSight(candidate))
                .stream().min(Comparator.comparingDouble(dragon::distanceToSqr)).orElse(null);
        return selected != null;
    }

    @Override public void start() {
        unseenTicks = 0;
        dragon.setTarget(selected);
    }

    @Override public boolean canContinueToUse() {
        return available() && eligible(selected) && unseenTicks <= 40
                && (dragon.getTarget() == selected || selected.getVehicle() == dragon);
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void tick() {
        unseenTicks = dragon.hasLineOfSight(selected) ? 0 : unseenTicks + 1;
    }

    @Override public void stop() {
        if (dragon.getTarget() == selected) dragon.setTarget(null);
        selected = null;
    }
}
