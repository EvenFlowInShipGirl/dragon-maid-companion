package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.combat.LivingSealCombat;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(LocalPlayer.class)
abstract class LivingSealCreativeFlightMixin {
    @ModifyArg(method = "aiStep",
            slice = @Slice(from = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Abilities;getFlyingSpeed()F")),
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;", ordinal = 0),
            index = 1)
    private double dragonmaid$creativeClimb(double vertical) {
        return LivingSealCombat.hasFlightSwiftness((LocalPlayer) (Object) this) ? vertical * 1.2 : vertical;
    }
}
