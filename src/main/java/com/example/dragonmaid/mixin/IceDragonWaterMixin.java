package com.example.dragonmaid.mixin;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidWater;
import com.example.dragonmaid.data.HumanoidGroundMount;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityIceDragon.class)
public abstract class IceDragonWaterMixin {
    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$humanWaterTravel(Vec3 movement, CallbackInfo ci) {
        EntityIceDragon dragon = (EntityIceDragon)(Object)this;
        if (!DragonForms.isHumanoid(dragon)) return;
        if (HumanoidFlight.airborne(dragon)) {
            HumanoidFlight.of(dragon).travel(movement);
            ci.cancel();
        } else if (!HumanoidGroundMount.active(dragon) && HumanoidWater.travel(dragon, movement)) ci.cancel();
    }

    @Inject(method = "useFlyingPathFinder", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$keepAmphibiousNavigation(CallbackInfoReturnable<Boolean> cir) {
        if (DragonForms.isHumanoid((EntityIceDragon)(Object)this)) cir.setReturnValue(false);
    }
}
