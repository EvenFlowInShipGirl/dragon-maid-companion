package com.example.dragonmaid.mixin;

import java.util.UUID;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemEntity.class)
public interface ItemPickupTargetAccessor {
    // The pickup reservation; getOwner() returns the thrower instead.
    @Accessor("target") UUID dragonmaid$pickupTarget();
}
