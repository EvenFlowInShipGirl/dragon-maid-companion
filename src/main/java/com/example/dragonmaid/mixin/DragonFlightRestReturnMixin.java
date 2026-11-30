package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.RestReturnGoal;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafDragonFlightManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = IafDragonFlightManager.class, remap = false)
public abstract class DragonFlightRestReturnMixin {
    @Shadow @Final private EntityDragonBase dragon;

    @Inject(method = "update", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$keepRestFlightTarget(CallbackInfo ci) {
        if (RestReturnGoal.returningInFlight(dragon)) ci.cancel();
    }
}
