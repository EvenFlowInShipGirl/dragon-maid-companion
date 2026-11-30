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
