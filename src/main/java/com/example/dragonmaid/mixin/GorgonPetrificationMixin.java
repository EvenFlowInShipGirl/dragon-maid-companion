package com.example.dragonmaid.mixin;

import com.example.dragonmaid.petrification.DragonPetrification;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import com.github.alexthe666.iceandfire.entity.EntityStoneStatue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Transfers a tamed dragon into its statue only after the statue is accepted by the world. */
@Mixin(EntityGorgon.class)
public abstract class GorgonPetrificationMixin {
    @Redirect(method = "aiStep", at = @At(value = "INVOKE", remap = false,
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityStoneStatue;buildStatueEntity(Lnet/minecraft/world/entity/LivingEntity;)Lcom/github/alexthe666/iceandfire/entity/EntityStoneStatue;"))
    private EntityStoneStatue dragonmaid$preserveDragonSnapshot(LivingEntity target) {
        return DragonPetrification.buildStatue(target);
    }

    @Redirect(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean dragonmaid$commitDragonStatue(Level level, Entity statue) {
        return DragonPetrification.addStatue(level, statue);
    }

    @Redirect(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V"))
    private void dragonmaid$deferDragonRemoval(LivingEntity target, Entity.RemovalReason reason) {
        if (!DragonPetrification.protects(target)) target.remove(reason);
    }
}
