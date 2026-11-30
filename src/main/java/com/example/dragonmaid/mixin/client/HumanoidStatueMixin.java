package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.HumanoidStatueRenderer;
import com.github.alexthe666.iceandfire.client.render.entity.RenderStoneStatue;
import com.github.alexthe666.iceandfire.entity.EntityStoneStatue;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderStoneStatue.class)
public abstract class HumanoidStatueMixin {
    @Inject(method = "render(Lcom/github/alexthe666/iceandfire/entity/EntityStoneStatue;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$humanStoneModel(EntityStoneStatue statue, float yaw, float partial,
            PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (HumanoidStatueRenderer.render(statue, yaw, partial, pose, buffers, light)) ci.cancel();
    }
}
