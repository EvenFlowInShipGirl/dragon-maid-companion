package com.example.dragonmaid.mixin;

import com.example.dragonmaid.compat.OldWorldEnderCompat;
import com.example.dragonmaid.item.ModItems;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

@Pseudo
@Mixin(targets = "top.theillusivec4.curios.common.capability.CurioInventoryCapability$CurioInventoryWrapper", remap = false)
abstract class CuriosSealRestoreMixin {
    @Redirect(method = "lambda$readTag$12", at = @At(value = "INVOKE", ordinal = 0,
            target = "Ltop/theillusivec4/curios/api/type/inventory/IDynamicStackHandler;isItemValid(ILnet/minecraft/world/item/ItemStack;)Z"),
            require = 0)
    private boolean dragonmaid$validateRestoredSeal(IDynamicStackHandler slots, int index, ItemStack stack) {
        // Curios validates the saved slots before publishing the restored inventory, including the ring.
        if (stack.is(ModItems.OLD_WORLD_ENDER_SEAL.get())) {
            return OldWorldEnderCompat.validateRestoredSeal(stack, () -> slots.isItemValid(index, stack));
        }
        return slots.isItemValid(index, stack);
    }
}
