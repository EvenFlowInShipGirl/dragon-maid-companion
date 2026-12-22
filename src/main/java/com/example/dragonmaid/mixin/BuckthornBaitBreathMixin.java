package com.example.dragonmaid.mixin;

import com.example.dragonmaid.entity.BuckthornBait;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafDragonDestructionManager;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = IafDragonDestructionManager.class, remap = false)
abstract class BuckthornBaitBreathMixin {
    // Native breath and charges apply elemental effects even when hurt() rejects the hit.
    @Inject(method = "applyDragonEffect", at = @At("HEAD"), cancellable = true)
    private static void dragonmaid$protectPlacedMeal(LivingEntity victim, EntityDragonBase dragon,
                                                    int duration, CallbackInfo ci) {
        if (victim instanceof BuckthornBait) ci.cancel();
    }
}
