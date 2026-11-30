package com.example.dragonmaid.mixin;

import com.github.alexthe666.iceandfire.entity.tile.TileEntityDragonforge;
import com.github.alexthe666.iceandfire.entity.tile.TileEntityDragonforgeInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The exact core that the native input will power, including its normal cache. */
@Mixin(value = TileEntityDragonforgeInput.class, remap = false)
public interface DragonForgeInputAccessor {
    @Accessor(value = "core", remap = false)
    TileEntityDragonforge dragonmaid$getForgeCore();
}
