package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.MiniaturePounce;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({EntityFireDragon.class, EntityIceDragon.class, EntityLightningDragon.class})
abstract class MiniaturePounceVariantMixin {
    @Inject(method = "aiStep", at = @At("TAIL"))
    private void dragonmaid$capNativeTackleAcceleration(CallbackInfo ci) {
        MiniaturePounce.limitSpeed((EntityDragonBase) (Object) this);
    }

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$doNotBiteDuringTackle(Entity target, CallbackInfoReturnable<Boolean> cir) {
        EntityDragonBase dragon=(EntityDragonBase)(Object)this;
        if (MiniaturePounce.isPouncing(dragon) || com.example.dragonmaid.accessory.MiniatureForm.hasDragonEffect(dragon)
                && !com.example.dragonmaid.combat.MiniatureMelee.inReach(dragon,target)) cir.setReturnValue(false);
    }

    // The species' aiStep marks contact at an adult-sized distance and merely starts a bite.
    // Keep its native TACKLE acceleration, but let IafDragonLogic own the actual contact and damage.
    @Redirect(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/AABB;intersects(Lnet/minecraft/world/phys/AABB;)Z"))
    private boolean dragonmaid$letNativeLogicResolveContact(AABB bounds, AABB target) {
        return !MiniaturePounce.isPouncing((EntityDragonBase) (Object) this) && bounds.intersects(target);
    }
}
