package com.example.dragonmaid.movement;

import com.github.alexthe666.iceandfire.block.BlockIceSpikes;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.pathfinder.BlockPathTypes;

/** Species rules evaluated only for navigation candidates and existing teleport attempts. */
public final class HumanoidHazards {
    private HumanoidHazards() {}

    public static float malus(Mob dragon, BlockPathTypes type, float original) {
        if (type == BlockPathTypes.LAVA) return dragon instanceof EntityFireDragon ? 0 : -1;
        if (dragon instanceof EntityFireDragon
                && (type == BlockPathTypes.DAMAGE_FIRE || type == BlockPathTypes.DANGER_FIRE)) return 0;
        return original;
    }

    public static BlockPathTypes pathType(Mob dragon, BlockGetter world, int x, int y, int z, BlockPathTypes original) {
        BlockPos pos = new BlockPos(x, y, z);
        boolean avoidSpikes = !(dragon instanceof EntityIceDragon);
        if (avoidSpikes && (spikes(world, pos) || spikes(world, pos.below()))) return BlockPathTypes.BLOCKED;
        if (!(dragon instanceof EntityFireDragon) && world.getFluidState(pos).is(FluidTags.LAVA))
            return BlockPathTypes.BLOCKED;
        // Leave walls, doors, other hazards and physical stepping intact.
        if (original != BlockPathTypes.WALKABLE && original != BlockPathTypes.WATER
                && original != BlockPathTypes.WATER_BORDER
                && original != BlockPathTypes.DANGER_FIRE) return original;
        BlockPos.MutableBlockPos nearby = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            for (int dy = -1; dy <= 0; dy++) {
                nearby.set(x + dx, y + dy, z + dz);
                // BLOCKED above handles contact; this margin also prevents corner cutting.
                if (avoidSpikes && spikes(world, nearby)) return BlockPathTypes.DANGER_OTHER;
                if (!(dragon instanceof EntityFireDragon) && world.getFluidState(nearby).is(FluidTags.LAVA))
                    return BlockPathTypes.DANGER_FIRE;
            }
        }
        return original;
    }

    private static boolean spikes(BlockGetter world, BlockPos pos) {
        return world.getBlockState(pos).getBlock() instanceof BlockIceSpikes;
    }
}
