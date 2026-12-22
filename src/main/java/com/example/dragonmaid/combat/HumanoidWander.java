package com.example.dragonmaid.combat;

import com.example.dragonmaid.data.HumanoidWater;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Owns only the occasional idle route, so escort, combat and pickup can use navigation separately. */
final class HumanoidWander {
    private static final int ROUTE_INTERVAL = 80;
    private static final int LAND_SEARCH_RADIUS = 8;
    private static final int SAMPLE_INTERVAL = 10;
    private static final int STALL_TICKS = 40;
    private static final int BLOCKED_TICKS = 160;
    private static final double WATER_RADIUS_SQUARED = 8 * 8;
    private final EntityDragonBase dragon;
    private Path route;
    private Vec3 waterOrigin;
    private BlockPos blockedNode;
    private int blockedUntil;
    private int previousNode;
    private int nextSample;
    private int lastProgress;
    private double bestDistance;

    HumanoidWander(EntityDragonBase dragon) {
        this.dragon = dragon;
    }

    void reset() {
        if (route != null && dragon.getNavigation().getPath() == route) dragon.getNavigation().stop();
        route = null;
        waterOrigin = null;
        blockedNode = null;
    }

    void tick(HumanoidHome home) {
        var navigation = dragon.getNavigation();
        int now = dragon.tickCount;
        boolean wet = HumanoidWater.active(dragon);
        if (!wet) waterOrigin = null;
        else if (waterOrigin == null) waterOrigin = dragon.position();

        if (route != null && route == navigation.getPath() && !route.isDone()) {
            if (now >= nextSample) measureProgress(now);
            return;
        }
        route = null;
        if (!navigation.isDone() || now % ROUTE_INTERVAL != 0) return;

        Vec3 destination = home.limitWander(wet ? waterDestination() : landDestination(false));
        if (destination == null || !dragon.level().hasChunkAt(BlockPos.containing(destination))) return;
        Path candidate = navigation.createPath(destination.x, destination.y, destination.z, 0);
        if (candidate == null || !candidate.canReach()) return;
        if (blockedNode != null && now < blockedUntil) {
            for (int i = candidate.getNextNodeIndex(); i < candidate.getNodeCount(); i++) {
                if (blockedNode.equals(candidate.getNode(i).asBlockPos())) return;
            }
        }
        if (navigation.moveTo(candidate, 0.8)) {
            route = navigation.getPath();
            previousNode = -1;
            measureProgress(now);
        }
    }

    private Vec3 waterDestination() {
        Vec3 destination = dragon.getFluidHeight(FluidTags.WATER) > 0.9 ? HumanoidWater.wander(dragon) : null;
        if (destination == null || destination.distanceToSqr(waterOrigin) > WATER_RADIUS_SQUARED)
            destination = landDestination(true);
        return destination != null && destination.distanceToSqr(waterOrigin) <= WATER_RADIUS_SQUARED
                ? destination : null;
    }

    private Vec3 landDestination(boolean dryOnly) {
        BlockPos feet = dragon.blockPosition();
        int r = LAND_SEARCH_RADIUS;
        if (!dragon.level().hasChunksAt(feet.getX() - r, feet.getZ() - r, feet.getX() + r, feet.getZ() + r))
            return null;
        return dryOnly ? LandRandomPos.getPos(dragon, r, 4) : DefaultRandomPos.getPos(dragon, r, 4);
    }

    private void measureProgress(int now) {
        int node = route.getNextNodeIndex();
        double distance = dragon.distanceToSqr(route.getNextEntityPos(dragon));
        nextSample = now + SAMPLE_INTERVAL;
        if (node != previousNode || distance + 0.09 < bestDistance) {
            previousNode = node;
            bestDistance = distance;
            lastProgress = now;
        } else if (now - lastProgress >= STALL_TICKS) {
            blockedNode = route.getNextNode().asBlockPos();
            blockedUntil = now + BLOCKED_TICKS;
            dragon.getNavigation().stop();
            route = null;
        }
    }
}
