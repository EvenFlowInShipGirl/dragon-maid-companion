package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.LivingSealCombat;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(LivingEntity.class)
abstract class LivingSealElytraMixin {
    @ModifyArg(method = "travel", slice = @Slice(
            from = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isFallFlying()Z"),
            to = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getBlockPosBelowThatAffectsMyMovement()Lnet/minecraft/core/BlockPos;")),
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"),
            index = 1)
    private Vec3 dragonmaid$glideDistance(Vec3 motion) {
        // Keep the vanilla flight velocity for next tick's lift, drag and collision calculations.
        return (Object) this instanceof Player player && LivingSealCombat.hasFlightSwiftness(player)
                ? motion.scale(1.2) : motion;
    }
}
