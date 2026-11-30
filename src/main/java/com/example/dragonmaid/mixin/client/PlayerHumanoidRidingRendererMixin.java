package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.HumanoidRidingPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerRenderer.class)
abstract class PlayerHumanoidRidingRendererMixin {
    @Inject(method = "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFF)V",
            at = @At("HEAD"), cancellable = true)
    private void dragonmaid$ridingBasis(AbstractClientPlayer player, PoseStack pose, float bob, float yaw,
            float partial, CallbackInfo ci) {
        if (HumanoidRidingPose.placePlayer(player, pose, partial)) ci.cancel();
    }
}
