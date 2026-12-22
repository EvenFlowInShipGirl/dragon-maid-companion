package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.Comparator;
import java.util.EnumSet;

/** Only supplies a wild-dragon target; native dragon movement and attacks remain in charge. */
public final class WildDragonTargetGoal extends Goal {
    private final EntityDragonBase dragon;
    private EntityDragonBase selected;
    private int nextScanTick;
    private int unseenTicks;

    public WildDragonTargetGoal(EntityDragonBase dragon) {
        this.dragon = dragon;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    private boolean available() {
        if (DragonForms.isHumanoid(dragon) || !WildDragonCombat.canAcquireTargets(dragon)) return false;
        if (dragon.getCommand() != 2) return true;
        LivingEntity owner = GuardEscort.owner(dragon);
        double radius = com.example.dragonmaid.accessory.MiniatureForm.hasDragonEffect(dragon)
                ? MiniatureEscortGoal.combatRadius() : DragonMaidConfig.GUARD_COMBAT_RADIUS.get();
        // Only this proactively selected fight is leashed. Native emergency retaliation stays untouched.
        return owner != null && dragon.distanceToSqr(owner) <= radius * radius;
    }

    @Override public boolean canUse() {
        if (!available()) return false;
        LivingEntity current = dragon.getTarget();
        // Existing retaliation and owner-assist goals have priority, including neutral aggressors.
        if (current != null && HumanoidTargetGoal.isEnemy(dragon, current)) return false;
        if (dragon.tickCount < nextScanTick) return false;
        nextScanTick = dragon.tickCount + 10;
        LivingEntity owner = GuardEscort.owner(dragon);
        LivingEntity origin = owner == null ? dragon : owner;
        double range = WildDragonCombat.targetRange();
        selected = dragon.level().getEntitiesOfClass(EntityDragonBase.class,
                origin.getBoundingBox().inflate(range), target -> WildDragonCombat.isHostileWildDragon(dragon, target)
                        && HumanoidTargetGoal.isEnemy(dragon, target)
                        && WildDragonCombat.distanceToSqr(dragon, origin, target) <= range * range
                        && WildDragonCombat.withinTargetRange(dragon, target)
                        && GuardEscort.reachableTarget(dragon, target) && dragon.hasLineOfSight(target))
                .stream().min(Comparator.comparingDouble(target -> WildDragonCombat.distanceToSqr(dragon, dragon, target)))
                .orElse(null);
        return selected != null;
    }

    @Override public boolean canContinueToUse() {
        return selected != null && dragon.getTarget() == selected && available()
                && WildDragonCombat.isHostileWildDragon(dragon, selected)
                && HumanoidTargetGoal.isEnemy(dragon, selected)
                && WildDragonCombat.withinTargetRange(dragon, selected)
                && GuardEscort.reachableTarget(dragon, selected) && unseenTicks <= 40;
    }

    @Override public void start() {
        unseenTicks = 0;
        dragon.setTarget(selected);
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void tick() {
        unseenTicks = selected != null && dragon.hasLineOfSight(selected) ? 0 : unseenTicks + 1;
    }

    @Override public void stop() {
        // Do not erase a target assigned by a higher-priority native protection goal.
        if (selected != null && dragon.getTarget() == selected) {
            dragon.setTarget(null);
            // Discard the outgoing pursuit path so native escort movement can return to the owner.
            if (dragon.getCommand() == 2) dragon.getNavigation().stop();
        }
        selected = null;
        unseenTicks = 0;
    }
}
