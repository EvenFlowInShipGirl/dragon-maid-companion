package com.example.dragonmaid.mixin;

import com.example.dragonmaid.item.BoneSealAnvil;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AnvilMenu.class)
abstract class BoneSealAnvilMixin extends ItemCombinerMenu {
    protected BoneSealAnvilMixin(MenuType<?> menu, int id, Inventory inventory, ContainerLevelAccess access) {
        super(menu, id, inventory, access);
    }

    // Forge's event can set a cost only when it supplies a nonempty result.
    @Inject(method = "createResult", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$rejectCappedBoneSeal(CallbackInfo ci) {
        if (!BoneSealAnvil.capped(inputSlots.getItem(0), inputSlots.getItem(1))) return;
        resultSlots.setItem(0, ItemStack.EMPTY);
        ((AnvilMenu)(Object)this).setMaximumCost(BoneSealAnvil.TOO_EXPENSIVE);
        broadcastChanges();
        ci.cancel();
    }
}
