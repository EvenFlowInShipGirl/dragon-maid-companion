package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.accessory.MiniatureForm;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/** Native combat normally suspends escort entirely. Small guards must still come home. */
public final class MiniatureEscortGoal extends Goal {
    private final EntityDragonBase dragon;
    private final GuardEscort escort;
    private boolean returning;
    private int nextPathTick;

    public static double combatRadius() { return MiniatureBalance.guardRadius.get(); }

    public MiniatureEscortGoal(EntityDragonBase dragon) {
        this.dragon = dragon;
        escort = new GuardEscort(dragon);
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private LivingEntity owner() {
        return MiniatureForm.hasDragonEffect(dragon) && WildDragonCombat.canAcquireTargets(dragon)
                && dragon.getControllingPassenger() == null ? GuardEscort.owner(dragon) : null;
    }

    private boolean needsReturn() {
        LivingEntity owner = owner();
        if (owner == null) return returning = false;
        double radius = combatRadius();
        double distance = dragon.distanceToSqr(owner);
        if (distance > radius * radius) returning = true;
        // Flying dragons turn in a wide arc. Reaching the inner air band is enough;
        // never force an orbiting dragon to touch the owner's four-block ground radius.
        boolean airborne = dragon.isFlying() || dragon.isHovering() || !dragon.onGround() && !dragon.isInWaterOrBubble();
        double close = airborne ? radius * (5.0 / 6.0) : Math.min(4, radius * 0.5);
        if (distance <= close * close) returning = false;
        return returning;
    }

    public boolean rejects(LivingEntity target) {
        LivingEntity owner = owner();
        if (owner == null || target == null) return false;
        double radius = combatRadius();
        return needsReturn() || !DragonRetaliation.isAttacker(dragon, target)
                && WildDragonCombat.distanceToSqr(dragon, owner, target) > radius * radius;
    }

    public void checkTarget() {
        if (dragon.getTarget() != null && rejects(dragon.getTarget())) dragon.setTarget(null);
    }

    @Override public boolean canUse() { return needsReturn(); }
    @Override public boolean canContinueToUse() { return needsReturn(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void start() { nextPathTick = 0; dragon.getNavigation().stop(); }
    @Override public void tick() {
        LivingEntity owner = owner();
        if (owner == null) return;
        dragon.setTarget(null);
        dragon.setBreathingFire(false);
        // Give the 24-block combat band room to return by flight before the old
        // humanoid teleport threshold (default 16) can pull the dragon out of the air.
        double teleportDistance = Math.max(DragonMaidConfig.GUARD_TELEPORT_DISTANCE.get(), combatRadius() + 8);
        if (dragon.distanceToSqr(owner) > teleportDistance * teleportDistance) escort.tryTeleport(owner);
        if (dragon.tickCount < nextPathTick) return;
        nextPathTick = dragon.tickCount + 10;
        if (dragon.isFlying() || dragon.isHovering()) dragon.flightManager.setFlightTarget(owner.getEyePosition());
        else dragon.getNavigation().moveTo(owner, 1.2);
    }
    @Override public void stop() {
        returning = false;
        escort.reset();
        // Native combat flight resumes as soon as a new target is acquired. Ground
        // escort may finish its current approach instead of braking on the boundary.
    }
}
