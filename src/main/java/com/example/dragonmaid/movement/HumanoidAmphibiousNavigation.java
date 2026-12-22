package com.example.dragonmaid.movement;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.pathfinder.AmphibiousNodeEvaluator;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** Water nodes describe feet positions, including humanoids taller than two blocks. */
public final class HumanoidAmphibiousNavigation extends AmphibiousPathNavigation {
    private final HumanoidDoors doors = new HumanoidDoors();
    public HumanoidAmphibiousNavigation(Mob mob, Level level) { super(mob, level); }
    @Override protected PathFinder createPathFinder(int maxNodes) {
        nodeEvaluator = new AmphibiousNodeEvaluator(false) {
            @Override public int getNeighbors(Node[] neighbors, Node current) {
                int count = super.getNeighbors(neighbors, current);
                // Vanilla allows vertical WATER neighbors, but excludes WATER_BORDER.
                // Every cell in a small ice opening is a border, so a tall swimmer cannot rise.
                BlockPathTypes from = getCachedBlockType(mob, current.x, current.y, current.z);
                if (from != BlockPathTypes.WATER && from != BlockPathTypes.WATER_BORDER) return count;
                double floor = getFloorLevel(new BlockPos(current.x, current.y, current.z));
                for (int dy = -1; dy <= 1; dy += 2) {
                    Direction direction = dy > 0 ? Direction.UP : Direction.DOWN;
                    Node next = findAcceptedNode(current.x, current.y + dy, current.z,
                            0, floor, direction, from);
                    if (next != null && next.type == BlockPathTypes.WATER_BORDER && isNeighborValid(next, current))
                        neighbors[count++] = next;
                }
                return from == BlockPathTypes.WATER_BORDER ? addShoreNeighbors(neighbors, current, count) : count;
            }

            private int addShoreNeighbors(Node[] neighbors, Node current, int count) {
                BlockPos source = current.asBlockPos();
                BlockPos wet = level.getFluidState(source).is(FluidTags.WATER) ? source : source.below();
                var fluid = level.getFluidState(wet);
                if (!fluid.is(FluidTags.WATER)) return count;

                double surface = wet.getY() + fluid.getHeight(level, wet);
                double radius = mob.getBbWidth() * 0.5;
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    for (int rise = 1; rise <= 2; rise++) {
                        BlockPos feet = source.relative(direction).above(rise);
                        BlockPos bank = feet.below();
                        var shape = level.getBlockState(bank).getCollisionShape(level, bank);
                        if (shape.isEmpty() || getBlockPathTypeRaw(level, bank) == BlockPathTypes.FENCE
                                || !level.getFluidState(feet).isEmpty()) continue;
                        double landing = bank.getY() + shape.max(Direction.Axis.Y);
                        if (landing <= surface || landing > surface + 1.25) continue;
                        double x = feet.getX() + 0.5, z = feet.getZ() + 0.5;
                        AABB lip = new AABB(x - radius, landing + 0.001, z - radius,
                                x + radius, landing + mob.getBbHeight(), z + radius)
                                .expandTowards(-direction.getStepX(), 0, -direction.getStepZ());
                        // This extra edge represents rising out of the water before stepping over
                        // the lip. Both the landing and the space back to the water need to fit.
                        if (!level.noCollision(mob, lip)) continue;
                        Node next = findAcceptedNode(feet.getX(), feet.getY(), feet.getZ(), 0, landing,
                                direction, BlockPathTypes.WATER_BORDER);
                        if (next == null || !isNeighborValid(next, current)) continue;
                        boolean alreadyLinked = false;
                        for (int i = 0; i < count; i++) alreadyLinked |= neighbors[i].equals(next);
                        if (!alreadyLinked) neighbors[count++] = next;
                        break;
                    }
                }
                return count;
            }

            @Override public BlockPathTypes getBlockPathType(BlockGetter world, int x, int y, int z) {
                BlockPathTypes original = super.getBlockPathType(world, x, y, z);
                return HumanoidHazards.pathType(HumanoidAmphibiousNavigation.this.mob, world, x, y, z,
                        HumanoidDoors.pathType(HumanoidAmphibiousNavigation.this.mob, world, new BlockPos(x, y, z), original));
            }
        };
        nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(nodeEvaluator, maxNodes);
    }
    @Override protected Vec3 getTempMobPos() { return mob.position(); }
    @Override protected double getGroundY(Vec3 wanted) {
        if (mob.isInWater()) return wanted.y;
        BlockPos support = BlockPos.containing(wanted).below();
        var shape = level.getBlockState(support).getCollisionShape(level, support);
        return shape.isEmpty() ? wanted.y : support.getY() + shape.max(Direction.Axis.Y);
    }

    @Override protected @Nullable Path createPath(Set<BlockPos> targets, int regionOffset, boolean includeEntity,
                                                   int accuracy, float range) {
        nodeEvaluator.setCanOpenDoors(HumanoidDoors.canOpen(mob));
        return super.createPath(targets, regionOffset, includeEntity, accuracy, range);
    }

    @Override public void tick() {
        nodeEvaluator.setCanOpenDoors(HumanoidDoors.canOpen(mob));
        doors.beforeNavigation(mob, this);
        super.tick();
        doors.afterNavigation(mob, this, speedModifier);
    }
}
