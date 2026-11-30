package com.example.dragonmaid.mixin;

import com.example.dragonmaid.accessory.MiniatureForm;
import com.github.alexthe666.iceandfire.entity.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({EntityFireDragon.class, EntityIceDragon.class, EntityLightningDragon.class})
public abstract class MiniatureVariantCombatMixin {
    // Fire and lightning spell this shootFireAtMob; ice spells the same entry point shootIceAtMob.
    @Inject(method = {"shootFireAtMob", "shootIceAtMob"}, at = @At("HEAD"), remap = false, cancellable = true)
    private void dragonmaid$replaceMiniBreath(LivingEntity enemy, CallbackInfo ci) {
        if (MiniatureForm.isMatureMini((EntityDragonBase)(Object)this)) ci.cancel();
    }

    @Inject(method = "riderShootFire", at = @At("HEAD"), remap = false, cancellable = true)
    private void dragonmaid$replaceRiddenBreath(Entity rider, CallbackInfo ci) {
        if (MiniatureForm.isMatureMini((EntityDragonBase)(Object)this)) ci.cancel();
    }

    // Also covers aerial tryScorchTarget and delayed/native breath network messages.
    // Only the current forge intake is allowed to receive the separate block interaction.
    @Inject(method = "stimulateFire", at = @At("HEAD"), remap = false, cancellable = true)
    private void dragonmaid$stopTerrainBreath(double x, double y, double z, int sync, CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        if (!MiniatureForm.isMatureMini(dragon)) return;
        if (dragon.level().isClientSide && sync == 0) return; // already validated on the server (forge particles)
        if (dragon.burningTarget == null || sync > 2
                || Vec3.atCenterOf(dragon.burningTarget).distanceToSqr(x,y,z) > 0.0001) ci.cancel();
    }

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$noMountedMelee(Entity target, CallbackInfoReturnable<Boolean> cir) {
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        if (dragon.isPassenger() && MiniatureForm.isMatureMini(dragon)) cir.setReturnValue(false);
    }
}
