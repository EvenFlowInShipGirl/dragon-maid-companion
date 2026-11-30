package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.compat.CompanionRelations;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.Comparator;
import java.util.EnumSet;

/** Supplies the existing short-lived companion alert to native dragon combat. */
public final class NativeCompanionTargetGoal extends Goal {
    private final EntityDragonBase dragon;
    private LivingEntity selected;
    private int nextCompanionScanTick;

    public NativeCompanionTargetGoal(EntityDragonBase dragon) {
        this.dragon = dragon;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    private boolean available() {
        return !DragonForms.isHumanoid(dragon) && CompanionDefense.canRespond(dragon)
                && WildDragonCombat.canAcquireTargets(dragon) && dragon.canMove();
    }

    private boolean eligible(LivingEntity target) {
        return CompanionDefense.canAssist(dragon, target);
    }

    @Override public boolean canUse() {
        if (!available()) return false;
        LivingEntity attacker = CompanionDefense.recentAttacker(dragon);
        LivingEntity current = dragon.getTarget();
        if (current != null && current != attacker && HumanoidTargetGoal.isEnemy(dragon, current)) return false;
        if (eligible(attacker) && dragon.hasLineOfSight(attacker)) {
            selected = attacker;
            return true;
        }

        // Match the humanoid escort's bounded, ten-tick vigilance: notice a mob
        // already targeting another companion even before its first successful hit.
        LivingEntity owner = GuardEscort.owner(dragon);
        // Wanderers stay independent of the owner, but notice threats near themselves.
        if (dragon.tickCount < nextCompanionScanTick) return false;
        if (owner == null && (dragon.getCommand() != 0 || !CompanionDefense.canRespond(dragon))) return false;
        nextCompanionScanTick = dragon.tickCount + 10;
        LivingEntity origin = owner == null ? dragon : owner;
        double range = owner == null ? 24.0
                : DragonMaidConfig.GUARD_COMBAT_RADIUS.get() + BreathProfile.forDragon(dragon).range();
        selected = dragon.level().getEntitiesOfClass(LivingEntity.class, origin.getBoundingBox().inflate(range),
                        candidate -> candidate instanceof Mob mob && mob.getTarget() != null
                                && mob.getTarget().isAlive()
                                && CompanionRelations.protectedOwners(mob.getTarget()).contains(dragon.getOwnerUUID())
                                && CompanionDefense.isThreat(dragon, candidate) && eligible(candidate)
                                && dragon.hasLineOfSight(candidate))
                .stream().min(Comparator.comparingDouble(dragon::distanceToSqr)).orElse(null);
        return selected != null;
    }

    @Override public boolean canContinueToUse() {
        if (!available() || !eligible(selected) || !CompanionDefense.isThreat(dragon, selected)) return false;
        LivingEntity current = dragon.getTarget();
        return current == null || current == selected || !HumanoidTargetGoal.isEnemy(dragon, current);
    }

    @Override public void start() {
        if (selected.getVehicle() != dragon) dragon.setTarget(selected);
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void tick() {
        // IAF clears its target while it holds prey; don't interrupt the native shake animation.
        if (selected.getVehicle() != dragon && dragon.getTarget() == null && dragon.hasLineOfSight(selected))
            dragon.setTarget(selected);
    }

    @Override public void stop() {
        // Never erase an unrelated higher-priority retaliation or owner-protection target.
        if (selected != null && dragon.getTarget() == selected
                && (dragon.getCommand() == 1 || !eligible(selected))) dragon.setTarget(null);
        selected = null;
    }
}
