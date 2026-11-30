package com.example.dragonmaid.egg;

import com.github.alexthe666.iceandfire.entity.DragonType;
import com.github.alexthe666.iceandfire.entity.EntityDragonEgg;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** A current-condition prediction, never an egg's stored or predetermined gender. */
public final class FireEggHatching {
    public enum ExpectedSex { MALE, FEMALE, RANDOM }
    private FireEggHatching() {}

    public static ExpectedSex expected(EntityDragonEgg egg) {
        if (egg.getEggType().dragonType != DragonType.FIRE) return ExpectedSex.RANDOM;
        var pos = egg.blockPosition();
        var level = egg.level();
        var flame = incubationPos(egg, level.getBlockState(pos), pos);
        return expected(level.dimension(), level.getBlockState(flame).is(Blocks.SOUL_FIRE));
    }

    public static BlockPos incubationPos(EntityDragonEgg egg, BlockState feet, BlockPos pos) {
        // Soul sand supports the egg below the block boundary while its body overlaps the cell above.
        return feet.is(Blocks.SOUL_SAND) && egg.getBoundingBox().maxY > pos.getY() + 1.0 ? pos.above() : pos;
    }

    public static boolean isHeated(EntityDragonEgg egg, BlockState state, BlockGetter level, BlockPos pos) {
        BlockPos flame = incubationPos(egg, state, pos);
        BlockState heat = flame.equals(pos) ? state : level.getBlockState(flame);
        return heat.isBurning(level, flame) || heat.is(Blocks.SOUL_FIRE);
    }

    public static ExpectedSex expected(ResourceKey<Level> dimension, boolean soulFire) {
        if (!soulFire) return ExpectedSex.RANDOM;
        if (dimension.equals(Level.OVERWORLD) || dimension.equals(Level.END)) return ExpectedSex.MALE;
        if (dimension.equals(Level.NETHER)) return ExpectedSex.FEMALE;
        return ExpectedSex.RANDOM;
    }
}
