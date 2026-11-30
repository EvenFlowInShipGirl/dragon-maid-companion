package com.example.dragonmaid.combat;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Walks or flies back to the point where a rest order was interrupted. */
public final class RestReturnGoal extends Goal {
    private static final int PATH_INTERVAL = 20;
    private static final int STUCK_TICKS = 160;
    private final EntityDragonBase dragon;
    private Spot spot;
    private boolean returning;
    private int nextPathTick;
    private int lastProgressTick;
    private double closestDistance;

    public RestReturnGoal(EntityDragonBase dragon) {
        this.dragon = dragon;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    public record Spot(ResourceLocation dimension, Vec3 position) {
        public static Spot at(EntityDragonBase dragon) {
            return new Spot(dragon.level().dimension().location(), dragon.position());
        }

        public CompoundTag save() {
            var tag = new CompoundTag();
            tag.putString("Dimension", dimension.toString());
            tag.putDouble("X", position.x);
            tag.putDouble("Y", position.y);
            tag.putDouble("Z", position.z);
            return tag;
        }

        public static Spot load(CompoundTag tag) {
            ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
            if (dimension == null || !tag.contains("X", Tag.TAG_ANY_NUMERIC) || !tag.contains("Y", Tag.TAG_ANY_NUMERIC)
                    || !tag.contains("Z", Tag.TAG_ANY_NUMERIC)) return null;
            var pos = new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
            return Double.isFinite(pos.lengthSqr()) ? new Spot(dimension, pos) : null;
        }
    }

    public Spot spot() { return spot; }

    public void interrupt(Spot spot) {
        if (returning) {
            dragon.getNavigation().stop();
            if (dragon.isFlying() || dragon.isHovering()) dragon.flightManager.setFlightTarget(null);
        }
        returning = false;
        this.spot = spot;
    }

    public boolean returning() { return returning; }

    public static boolean returningInFlight(EntityDragonBase dragon) {
        return (dragon.isFlying() || dragon.isHovering())
                && DragonForms.state(dragon).dragonmaid$isReturningToRest();
    }

    /** False tells the owner of the command to settle where the dragon is. */
    public boolean begin() {
        if (!(dragon.level() instanceof ServerLevel level) || spot == null
                || !spot.dimension.equals(level.dimension().location())) return false;
        BlockPos destination = BlockPos.containing(spot.position);
        if (!level.isInWorldBounds(destination) || !level.getWorldBorder().isWithinBounds(destination)
                || !level.hasChunkAt(destination) || arrived()) return false;
        returning = true;
        lastProgressTick = nextPathTick = dragon.tickCount;
        closestDistance = dragon.distanceToSqr(spot.position);
        dragon.getNavigation().stop();
        return true;
    }

    private boolean arrived() {
        return dragon.onGround() && dragon.distanceToSqr(spot.position) <= 1
                && !dragon.isFlying() && !dragon.isHovering();
    }

    @Override public boolean canUse() {
        return returning && dragon.isAlive() && !dragon.isModelDead() && !dragon.isNoAi()
                && !HumanoidLife.isInjured(dragon) && !EntityGorgon.isStoneMob(dragon)
                && !dragon.isPassenger() && !dragon.isVehicle() && dragon.getTarget() == null;
    }

    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void tick() {
        // GoalSelector can tick once more before it processes a new command.
        if (!returning || spot == null) return;
        Vec3 destination = spot.position;
        double distance = dragon.distanceToSqr(destination);
        if ((dragon.isFlying() || dragon.isHovering()) && (dragon.onGround() || distance <= 2.25)) {
            dragon.setFlying(false);
            dragon.setHovering(false);
            dragon.flightManager.setFlightTarget(null);
        }
        if (arrived() || dragon.tickCount - lastProgressTick >= STUCK_TICKS
                || !dragon.level().hasChunkAt(BlockPos.containing(destination))) {
            dragon.setCommand(1);
            if (dragon.onGround()) dragon.setDeltaMovement(0, dragon.getDeltaMovement().y, 0);
            return;
        }
        if (distance + .25 < closestDistance) {
            closestDistance = distance;
            lastProgressTick = dragon.tickCount;
        }
        if (dragon.isFlying() || dragon.isHovering()) {
            dragon.flightManager.setFlightTarget(destination);
        } else if (dragon.getNavigation().isDone()) {
            // Navigators stop within a size-dependent margin. Take the last few
            // steps toward the saved feet position if the ground is flat and clear.
            Vec3 offset = destination.subtract(dragon.position());
            double directReach = Math.min(6, Math.max(2.5, dragon.getBbWidth() * 1.5));
            if (dragon.onGround() && Math.abs(offset.y) < .25 && distance <= directReach * directReach
                    && clearGroundApproach(offset)) {
                dragon.getMoveControl().setWantedPosition(destination.x, dragon.getY(), destination.z, 1);
            } else if (dragon.tickCount >= nextPathTick) {
                nextPathTick = dragon.tickCount + PATH_INTERVAL;
                dragon.getNavigation().moveTo(destination.x, destination.y, destination.z, 1);
            }
        }
    }

    private boolean clearGroundApproach(Vec3 offset) {
        Vec3 horizontal = new Vec3(offset.x, 0, offset.z);
        AABB swept = dragon.getBoundingBox().expandTowards(horizontal);
        if (!dragon.level().hasChunksAt(BlockPos.containing(swept.minX, swept.minY, swept.minZ),
                BlockPos.containing(swept.maxX, swept.maxY, swept.maxZ))
                || !dragon.level().noCollision(dragon, swept)) return false;
        // Keep direct steering off ledges. The navigator owns uneven terrain.
        int steps = (int) Math.ceil(horizontal.length() * 2);
        for (int step = 1; step <= steps; step++) {
            Vec3 point = dragon.position().add(horizontal.scale((double) step / steps));
            BlockPos ground = BlockPos.containing(point.add(0, -.1, 0));
            if (!dragon.level().hasChunkAt(ground)
                    || !dragon.level().getBlockState(ground).isFaceSturdy(dragon.level(), ground, Direction.UP))
                return false;
        }
        return true;
    }
}
