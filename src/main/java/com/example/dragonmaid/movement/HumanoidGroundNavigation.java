package com.example.dragonmaid.movement;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Path;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

public final class HumanoidGroundNavigation extends GroundPathNavigation {
    private final HumanoidDoors doors = new HumanoidDoors();
    public HumanoidGroundNavigation(Mob mob, Level level) { super(mob, level); }

    @Override protected PathFinder createPathFinder(int maxNodes) {
        nodeEvaluator = new WalkNodeEvaluator() {
            @Override public BlockPathTypes getBlockPathType(BlockGetter world, int x, int y, int z) {
                BlockPathTypes original = super.getBlockPathType(world, x, y, z);
                return HumanoidHazards.pathType(HumanoidGroundNavigation.this.mob, world, x, y, z,
                        HumanoidDoors.pathType(HumanoidGroundNavigation.this.mob, world, new BlockPos(x, y, z), original));
            }
        };
        nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(nodeEvaluator, maxNodes);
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
