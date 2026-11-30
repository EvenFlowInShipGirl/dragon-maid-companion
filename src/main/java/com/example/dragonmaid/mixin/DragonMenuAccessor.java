package com.example.dragonmaid.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.inventory.ContainerDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ContainerDragon.class, remap = false)
public interface DragonMenuAccessor {
    @Accessor("dragon") EntityDragonBase dragonmaid$getDragon();
}
