package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.LivingSealCombat;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafDragonDestructionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = IafDragonDestructionManager.class, remap = false)
public abstract class DragonNativeBreathSealMixin {
    @Inject(method = "destroyAreaBreath", at = @At("HEAD"))
    private static void dragonmaid$spendBreathImprint(Level level, BlockPos point, EntityDragonBase dragon, CallbackInfo ci) {
        if (!level.isClientSide && dragon.isBreathingFire()) LivingSealCombat.sustainedBreath(dragon);
    }
}
