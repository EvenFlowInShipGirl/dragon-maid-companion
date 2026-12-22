package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.BondRescueGoal;
import com.example.dragonmaid.data.DragonEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Absorbed hits have zero final health damage in Forge's LivingDamageEvent. */
@Mixin(Player.class)
public abstract class PlayerAbsorptionAlertMixin {
    @Unique private float dragonmaid$absorptionBeforeHit;

    @Inject(method = "actuallyHurt", at = @At("HEAD"))
    private void dragonmaid$beforeHit(DamageSource source, float amount, CallbackInfo ci) {
        dragonmaid$absorptionBeforeHit = ((Player)(Object)this).getAbsorptionAmount();
    }

    // After Forge's final damage adjustments, before vanilla records damage and subtracts health.
    @ModifyVariable(method = "actuallyHurt", ordinal = 1, at = @At(value = "INVOKE_ASSIGN", remap = false,
            target = "Lnet/minecraftforge/common/ForgeHooks;onLivingDamage(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)F"))
    private float dragonmaid$absorbedHit(float damage, DamageSource source, float amount) {
        if (!((Object)this instanceof ServerPlayer player)) return damage;
        if (amount > 0 && player.getAbsorptionAmount() < dragonmaid$absorptionBeforeHit)
            DragonEvents.recordOwnerDamage(player, source);
        return BondRescueGoal.protect(player, source, dragonmaid$absorptionBeforeHit, damage);
    }
}
