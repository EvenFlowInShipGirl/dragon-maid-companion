package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.PerchWingMotion;
import com.github.alexthe666.citadel.client.model.TabulaModel;
import com.github.alexthe666.iceandfire.client.model.animator.DragonTabulaModelAnimator;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DragonTabulaModelAnimator.class)
abstract class PerchWingAnimatorMixin {
    @Shadow(remap = false) protected TabulaModel[] flyPoses;

    @Inject(method = "setRotationAngles(Lcom/github/alexthe666/citadel/client/model/TabulaModel;Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;FFFFFF)V",
            at = @At("TAIL"), remap = false)
    private void dragonmaid$flapWhileCarrying(TabulaModel model, EntityDragonBase dragon, float swing,
            float amount, float age, float yaw, float pitch, float scale, CallbackInfo ci) {
        if (dragon.isPassenger()) PerchWingMotion.apply(model, flyPoses, dragon, age);
    }
}
