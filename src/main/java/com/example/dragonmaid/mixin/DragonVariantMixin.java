package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.DragonCombatAccessories;
import com.example.dragonmaid.combat.NativeTailReach;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.*;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({EntityFireDragon.class, EntityIceDragon.class, EntityLightningDragon.class})
public abstract class DragonVariantMixin {
    // Keep the base living tick, but stop the large dragon's extra attack/swim/flight code.
    @Inject(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;aiStep()V",
            shift = At.Shift.AFTER), cancellable = true)
    private void dragonmaid$smallBody(CallbackInfo ci) {
        if (DragonForms.isHumanoid((Entity) (Object) this)) ci.cancel();
    }

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$customMelee(Entity target, CallbackInfoReturnable<Boolean> cir) {
        var dragon = (EntityDragonBase) (Object) this;
        if (DragonForms.isHumanoid(dragon)) {
            cir.setReturnValue(false);
            return;
        }
        // Both the melee goal and the species' own contact check enter here.
        if (dragon.groundAttack == IafDragonAttacks.Ground.FIRE && dragon.onGround()
                && dragon.getControllingPassenger() == null && DragonCombatAccessories.wild(dragon)
                && dragon.distanceTo(target) < NativeTailReach.baseStrikeRadius(dragon)
                && dragon.hasLineOfSight(target)) {
            dragon.groundAttack = IafDragonAttacks.Ground.BITE;
            dragon.usingGroundAttack = true;
        }
    }

    @Inject(method = "stimulateFire", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$noTerrainBreath(double x, double y, double z, int sync, CallbackInfo ci) {
        if (DragonForms.isHumanoid((Entity) (Object) this)) ci.cancel();
    }
}
