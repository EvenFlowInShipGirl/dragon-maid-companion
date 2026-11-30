package com.example.dragonmaid.mixin;

import com.example.dragonmaid.recall.RecallTracking;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityDragonBase.class)
public abstract class DragonRecallMixin {
    @Inject(method = "growDragon", remap = false, at = @At("TAIL"))
    private void dragonmaid$recallGrowth(int days, CallbackInfo ci) {
        RecallTracking.changed((EntityDragonBase)(Object)this);
    }

    @Inject(method = "setModelDead", remap = false, at = @At("TAIL"))
    private void dragonmaid$recallInjury(boolean dead, CallbackInfo ci) {
        RecallTracking.changed((EntityDragonBase)(Object)this);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void dragonmaid$recallSave(CompoundTag tag, CallbackInfo ci) {
        RecallTracking.observe((EntityDragonBase)(Object)this);
    }
}
