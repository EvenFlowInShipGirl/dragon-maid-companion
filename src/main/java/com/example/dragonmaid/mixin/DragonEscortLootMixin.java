package com.example.dragonmaid.mixin;

import com.example.dragonmaid.inventory.DragonBagPickupGoal;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.ai.DragonAIEscort;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Native escort still owns movement, but can lend its route to brief post-combat cleanup. */
@Mixin(DragonAIEscort.class)
public abstract class DragonEscortLootMixin {
    @Shadow(remap = false) @Final private EntityDragonBase dragon;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$nearbyLootBeforeReturn(CallbackInfo ci) {
        if (dragon.getTarget() == null && dragon.getCommand() == 2
                && DragonBagPickupGoal.deferEscort(dragon, dragon.getOwner())) ci.cancel();
    }
}
