package com.example.dragonmaid.mixin;

import com.example.dragonmaid.egg.IceEggHatching;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.tile.TileEntityEggInIce;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(TileEntityEggInIce.class)
abstract class IceDragonEggMixin {
    // Native code has not removed the frozen egg or changed its block at this call.
    // Capture the enclosing tick's actual position, not a position stored during freezing.
    @Redirect(method = "tickEgg", remap = false, at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityIceDragon;setGender(Z)V", remap = false))
    private static void dragonmaid$hatchGender(EntityIceDragon dragon, boolean vanillaRandom,
            Level level, BlockPos pos, BlockState state, TileEntityEggInIce egg) {
        boolean male = switch (IceEggHatching.expected(level, pos)) {
            case MALE -> true;
            case FEMALE -> false;
            case RANDOM -> vanillaRandom;
        };
        dragon.setGender(male);
        com.example.dragonmaid.appearance.Appearance.hatch(dragon);
    }
}
