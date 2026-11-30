package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.HumanoidRidingPose;
import net.minecraft.client.Camera;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class HumanoidRidingCameraMixin {
    @Shadow protected abstract void setPosition(Vec3 position);

    @Inject(method = "setup", at = @At("TAIL"))
    private void dragonmaid$carrierEyeLevel(BlockGetter level, Entity entity, boolean detached,
            boolean inverse, float partial, CallbackInfo ci) {
        if (!detached && entity instanceof AbstractClientPlayer player) {
            Vec3 eyes = HumanoidRidingPose.carrierEyes(player, partial);
            if (eyes != null) setPosition(eyes);
        }
    }
}
