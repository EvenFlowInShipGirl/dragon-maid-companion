package com.example.dragonmaid.mixin;

import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OwnerHurtByTargetGoal.class)
abstract class DragonOwnerHurtGoalMixin {
    @Shadow @Final private TamableAnimal tameAnimal;

    @Inject(method = "canUse", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$respectSleepingAffinity(CallbackInfoReturnable<Boolean> cir) {
        if (tameAnimal instanceof EntityDragonBase dragon
                && DragonForms.state(dragon).dragonmaid$ignoreOwnerHurtMemory(dragon.getOwner())) {
            cir.setReturnValue(false);
        }
    }
}
