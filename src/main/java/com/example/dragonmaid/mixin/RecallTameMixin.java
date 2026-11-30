package com.example.dragonmaid.mixin;

import com.example.dragonmaid.recall.RecallTracking;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.UUID;
import net.minecraft.world.entity.TamableAnimal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TamableAnimal.class)
public abstract class RecallTameMixin {
    @Inject(method = "setOwnerUUID", at = @At("TAIL"))
    private void dragonmaid$recallOwner(UUID owner, CallbackInfo ci) {
        if ((Object)this instanceof EntityDragonBase dragon) RecallTracking.changed(dragon);
    }
}
