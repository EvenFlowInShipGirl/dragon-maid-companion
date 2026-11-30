package com.example.dragonmaid.accessory;

import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Optional integrations can explicitly recognize their items without a mandatory external dependency. */
@FunctionalInterface
public interface DragonAccessoryAdapter {
    /** Null means the item is unsupported; accepting it also permits it in an unlocked dragon slot. */
    @Nullable DragonAccessoryBehavior resolve(ItemStack stack);
}
