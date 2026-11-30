package com.example.dragonmaid.mixin;

import com.example.dragonmaid.recall.RecallTracking;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class RecallEntityMixin {
    @Unique private long dragonmaid$nextVoidAttempt;

    @Inject(method = "setCustomName", at = @At("TAIL"))
    private void dragonmaid$recallName(net.minecraft.network.chat.Component name, CallbackInfo ci) {
        if ((Object)this instanceof EntityDragonBase dragon) RecallTracking.changed(dragon);
    }

    @Inject(method = "checkBelowWorld", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$escrowVoidDragon(CallbackInfo ci) {
        if ((Object)this instanceof EntityDragonBase dragon && !dragon.level().isClientSide
                && dragon.getY() < dragon.level().getMinBuildHeight() - 64) {
            long now = dragon.level().getGameTime();
            if (now < dragonmaid$nextVoidAttempt) { ci.cancel(); return; }
            try { if (RecallTracking.rescueVoid(dragon)) ci.cancel(); }
            catch (RuntimeException failure) {
                dragonmaid$nextVoidAttempt = now + 100;
                org.slf4j.LoggerFactory.getLogger("DragonMaid/Recall").error("Could not escrow void dragon; original retained", failure);
                ci.cancel();
            }
        }
    }
}
