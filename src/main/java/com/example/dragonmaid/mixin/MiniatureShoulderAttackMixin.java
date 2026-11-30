package com.example.dragonmaid.mixin;

import com.example.dragonmaid.accessory.MiniatureForm;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafDragonLogic;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = IafDragonLogic.class, remap = false)
public abstract class MiniatureShoulderAttackMixin {
    @Shadow @Final private EntityDragonBase dragon;
    // This is also used by a native tackle or previously started bite that carries across mounting.
    @Inject(method = "attackTarget", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$turretOnly(Entity victim, Player rider, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (dragon.isPassenger() && MiniatureForm.isMatureMini(dragon)) cir.setReturnValue(false);
    }
}
