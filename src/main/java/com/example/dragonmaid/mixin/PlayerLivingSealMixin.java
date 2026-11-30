package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.LivingSealCombat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class PlayerLivingSealMixin {
    @Inject(method = "attack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private void dragonmaid$beginMelee(Entity target, CallbackInfo ci) {
        Player player = (Player) (Object) this;
        if (!player.level().isClientSide) LivingSealCombat.beginPlayerMelee(player);
    }

    @Inject(method = "getFlyingSpeed", at = @At("RETURN"), cancellable = true)
    private void dragonmaid$creativeFlight(CallbackInfoReturnable<Float> cir) {
        Player player = (Player) (Object) this;
        if (player.getAbilities().flying && !player.isPassenger() && LivingSealCombat.hasFlightSwiftness(player)) {
            cir.setReturnValue(cir.getReturnValueF() * 1.2F);
        }
    }
}
