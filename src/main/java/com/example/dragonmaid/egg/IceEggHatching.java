package com.example.dragonmaid.egg;

import com.github.alexthe666.iceandfire.block.IafBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;

/** Read only the current block directly below the frozen egg. No environment history. */
public final class IceEggHatching {
    public enum ExpectedSex { MALE, FEMALE, RANDOM }
    private IceEggHatching() {}

    public static ExpectedSex expected(BlockGetter level, BlockPos eggPos) {
        var support = level.getBlockState(eggPos.below());
        if (support.is(IafBlockRegistry.DRAGON_ICE.get())) return ExpectedSex.MALE;
        if (support.is(Blocks.BLUE_ICE)) return ExpectedSex.FEMALE;
        return ExpectedSex.RANDOM;
    }
}
