package com.example.dragonmaid.mixin;

import com.example.dragonmaid.petrification.DragonPetrification;
import com.github.alexthe666.iceandfire.item.ItemStoneStatue;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps managed statue identity intact when moving it with the original stone-statue item. */
@Mixin(ItemStoneStatue.class)
public abstract class StoneStatueItemMixin {
    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$placeManagedDragonStatue(UseOnContext context,
            CallbackInfoReturnable<InteractionResult> cir) {
        CompoundTag tag = context.getItemInHand().getTag();
        if (tag != null && tag.getCompound("IAFStoneStatueNBT").getCompound("StatueEntityTag")
                .contains("DragonMaidPetrification")) {
            cir.setReturnValue(DragonPetrification.placeStatue(context));
        }
    }
}
