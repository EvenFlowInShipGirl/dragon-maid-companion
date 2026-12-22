package com.example.dragonmaid.combat;

import com.example.dragonmaid.compat.HumanoidForge;
import com.example.dragonmaid.data.CompanionAffinity;
import com.example.dragonmaid.data.CompanionBond;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import java.util.EnumSet;

/** A single walk to where a returning owner was seen. Never turn wandering into escort. */
public final class ReunionGoal extends Goal {
    static final int REQUIRED_AFFINITY = CompanionBond.REUNION_AFFINITY;
    private static final String MEMORY = "DragonMaidLastMeeting";
    private static final int SEE_RANGE = 32;
    private final EntityDragonBase dragon;
    private Player owner;
    private Path path;
    private int nextCheck, deadline;

    public ReunionGoal(EntityDragonBase dragon) {
        this.dragon = dragon;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean idle() {
        return dragon.getCommand() == 0 && !dragon.isOrderedToSit() && !dragon.isSleeping()
                && !dragon.isFlying() && !dragon.isHovering() && dragon.onGround()
                && !dragon.isInWaterOrBubble() && !dragon.isInLava() && !dragon.isLeashed() && !GuardEscort.hasChain(dragon)
                && dragon.getTarget() == null && !dragon.isBreathingFire() && !dragon.isUsingItem()
                && !HumanoidLife.isInjured(dragon) && CompanionDefense.canRespond(dragon)
                && !dragon.isVehicle() && !TailSweepSync.isBusy(dragon) && !HumanoidForge.isWorking(dragon)
                && !DragonForms.state(dragon).dragonmaid$isReturningToRest()
                && !DragonForms.state(dragon).dragonmaid$isCombatInterruptedRest()
                && DragonForms.state(dragon).dragonmaid$getAction() == 0;
    }

    private double stopDistance() {
        return Math.max(2.5, dragon.getBbWidth() * 0.5 + 1.5);
    }

    @Override public boolean canUse() {
        if (dragon.tickCount < nextCheck || !dragon.isTame()) return false;
        nextCheck = dragon.tickCount + 10;
        if (!(dragon.getOwner() instanceof Player player) || !player.isAlive() || player.isSpectator()
                || player.level() != dragon.level() || dragon.distanceToSqr(player) >= SEE_RANGE * SEE_RANGE) return false;

        // MCA 7.7.1-beta.5 GreetPlayerTask.shouldGreet uses calendar days, not a real-time timer.
        long day = dragon.level().getDayTime() / CompanionBond.TICKS_PER_DAY;
        var data = dragon.getPersistentData();
        var seen = data.getCompound(MEMORY);
        boolean known = seen.hasUUID("Owner") && player.getUUID().equals(seen.getUUID("Owner"));
        long last = seen.getLong("Day");
        if (known && last == day || !dragon.hasLineOfSight(player)) return false;
        seen.putUUID("Owner", player.getUUID());
        seen.putLong("Day", day);
        data.put(MEMORY, seen);
        if (!CompanionBond.missedFullDay(known, last, day) || !idle()
                || CompanionAffinity.value(dragon) < REQUIRED_AFFINITY) return false;

        Vec3 offset = dragon.position().subtract(player.position()).multiply(1, 0, 1);
        if (offset.lengthSqr() <= stopDistance() * stopDistance()) return false;
        Vec3 destination = player.position().add(offset.normalize().scale(stopDistance()));
        Path route = dragon.getNavigation().createPath(destination.x, destination.y, destination.z, 0);
        if (route == null || !route.canReach() || route.isDone()) return false;
        owner = player;
        path = route;
        return true;
    }

    @Override public void start() {
        deadline = dragon.tickCount + 120;
        dragon.getNavigation().moveTo(path, 1.0);
    }

    @Override public boolean canContinueToUse() {
        return owner != null && owner == dragon.getOwner() && idle() && dragon.tickCount < deadline
                && dragon.getNavigation().getPath() == path && !dragon.getNavigation().isDone()
                && dragon.distanceToSqr(owner) > stopDistance() * stopDistance()
                && dragon.distanceToSqr(owner) < SEE_RANGE * SEE_RANGE
                && CompanionAffinity.value(dragon) >= REQUIRED_AFFINITY;
    }

    @Override public void tick() { dragon.getLookControl().setLookAt(owner, 20, 15); }

    @Override public void stop() {
        if (dragon.getNavigation().getPath() == path) dragon.getNavigation().stop();
        owner = null;
        path = null;
    }
}
