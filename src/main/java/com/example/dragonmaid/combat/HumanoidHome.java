package com.example.dragonmaid.combat;

import com.github.alexthe666.iceandfire.IafConfig;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.util.DragonUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** The human movement goal owns navigation, so the native dragon roost goal cannot run. */
final class HumanoidHome {
    private static final int PATH_INTERVAL = 40;
    private static final int MAX_FAILED_PATHS = 3;
    private static final int NO_PROGRESS_TICKS = 200;
    private final EntityDragonBase dragon;
    private BlockPos home;
    private boolean navigating;
    private int nextPathTick;
    private int failedPaths;
    private int lastProgressTick;
    private int quietSinceTick;
    private double closestDistance;
    private Boolean previousSleepTime;

    HumanoidHome(EntityDragonBase dragon) { this.dragon = dragon; }

    /** Stop only navigation created by this controller, not a combat or escort path. */
    void reset() {
        if (navigating) dragon.getNavigation().stop();
        navigating = false;
        home = null;
        failedPaths = 0;
        nextPathTick = 0;
        quietSinceTick = dragon.tickCount;
        previousSleepTime = null;
    }

    private BlockPos currentHome() {
        return dragon.isTame() && dragon.hasHomePosition && dragon.homePos != null
                && DragonUtils.isInHomeDimension(dragon) ? dragon.homePos.getPosition() : null;
    }

    /** Return true when home navigation has claimed this tick. Called only without a target. */
    boolean move() {
        BlockPos current = currentHome();
        if (current == null || dragon.getCommand() != 0 || dragon.isPassenger() || dragon.isVehicle()) {
            reset();
            return false;
        }
        if (!current.equals(home)) {
            reset();
            home = current.immutable();
            closestDistance = dragon.distanceToSqr(Vec3.atCenterOf(home));
            lastProgressTick = dragon.tickCount;
        }
        boolean sleepTime = IafConfig.doDragonsSleep && !dragon.isTimeToWake();
        if (previousSleepTime == null || previousSleepTime != sleepTime) {
            failedPaths = 0;
            previousSleepTime = sleepTime;
        }
        Vec3 destination = Vec3.atCenterOf(home);
        double distance = dragon.distanceToSqr(destination);
        // Native roost logic treats this squared distance as its arrival threshold.
        double arrival = Math.max(1.0, dragon.getBbWidth() * 10.0);
        double wanderRadius = Math.max(1.0, dragon.getRestrictRadius());
        boolean returning = sleepTime ? distance > arrival : distance > wanderRadius * wanderRadius;
        if (!returning) {
            if (navigating) dragon.getNavigation().stop();
            navigating = false;
            failedPaths = 0;
            closestDistance = distance;
            lastProgressTick = dragon.tickCount;
            return false;
        }
        if (distance + 1.0 < closestDistance) {
            closestDistance = distance;
            lastProgressTick = dragon.tickCount;
            failedPaths = 0;
        }
        if (navigating && (dragon.getNavigation().isDone()
                || dragon.tickCount - lastProgressTick >= NO_PROGRESS_TICKS)) {
            dragon.getNavigation().stop();
            navigating = false;
            failedPaths++;
        }
        if (failedPaths >= MAX_FAILED_PATHS) {
            // The normal IAF roost flag otherwise prevents sleeping forever when no path exists.
            // Match its ground/water/target/passenger and quiet-time checks; the existing mixin
            // additionally vetoes sleep during the post-combat awake window and recovery rest.
            if (sleepTime && dragon.tickCount - quietSinceTick >= 20 && dragon.onGround()
                    && !dragon.isInWater() && !dragon.isFlying() && !dragon.isHovering()
                    && dragon.getTarget() == null && dragon.getPassengers().isEmpty()) {
                dragon.setInSittingPose(true);
                if (dragon.isSleeping()) return true;
            }
            // Retry a blocked daytime trip occasionally; do not search every tick.
            if (!sleepTime && dragon.tickCount >= nextPathTick + NO_PROGRESS_TICKS) {
                failedPaths = 0;
            }
            return false;
        }
        if (!navigating && dragon.tickCount >= nextPathTick) {
            nextPathTick = dragon.tickCount + PATH_INTERVAL;
            if (!(dragon.level() instanceof ServerLevel level)) {
                failedPaths++;
            } else {
                // Long paths use bounded, already-loaded local waypoints, even when home is unloaded.
                Vec3 waypoint = distance > 24 * 24 ? localWaypoint(level, destination) : destination;
                if (waypoint == null || !level.hasChunkAt(BlockPos.containing(waypoint))
                        || !dragon.getNavigation().moveTo(waypoint.x, waypoint.y, waypoint.z, 1.0)) {
                    failedPaths++;
                } else {
                    navigating = true;
                    lastProgressTick = dragon.tickCount;
                }
            }
        }
        return true;
    }

    private Vec3 localWaypoint(ServerLevel level, Vec3 destination) {
        Vec3 origin = dragon.position();
        Vec3 direction = destination.subtract(origin);
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        if (horizontal < 0.01) return null;
        double forwardX = direction.x / horizontal, forwardZ = direction.z / horizontal;
        double[] offsets = {0, 0.45, -0.45};
        for (int i = 0; i < offsets.length; i++) {
            double side = offsets[(i + failedPaths) % offsets.length];
            double x = origin.x + forwardX * 12 - forwardZ * 12 * side;
            double z = origin.z + forwardZ * 12 + forwardX * 12 * side;
            Vec3 point = new Vec3(x, origin.y + Math.max(-3, Math.min(3, direction.y)), z);
            if (level.hasChunkAt(BlockPos.containing(point))) return point;
        }
        return null;
    }

    /** Ignore random wandering candidates outside the original dragon's configured home radius. */
    Vec3 limitWander(Vec3 position) {
        BlockPos current = currentHome();
        if (position == null || current == null) return position;
        double radius = Math.max(1.0, dragon.getRestrictRadius());
        return position.distanceToSqr(Vec3.atCenterOf(current)) <= radius * radius ? position : null;
    }
}
