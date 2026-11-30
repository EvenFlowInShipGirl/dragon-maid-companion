package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.DragonThorns;
import com.example.dragonmaid.combat.DragonCombatAccessories;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.DragonAccessoryBehavior;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.ArrayDeque;

/** Observe the exact health change after armor, absorption and damage events. */
@Mixin(LivingEntity.class)
public abstract class LivingThornAccessoryMixin {
    @Unique private ArrayDeque<float[]> dragonmaid$damageSnapshots;

    @Inject(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
    private void dragonmaid$captureActualLoss(DamageSource source, float amount, CallbackInfo ci) {
        LivingEntity living = (LivingEntity) (Object) this;
        boolean relevant = living instanceof EntityDragonBase || source.getEntity() instanceof EntityDragonBase
                || source.getDirectEntity() instanceof EntityDragonBase;
        if (!relevant && (dragonmaid$damageSnapshots == null || dragonmaid$damageSnapshots.isEmpty())) return;
        // Check before damage: a fatal hit can make an otherwise live dragon temporarily
        // ineligible before its recoverable injury state is established by die().
        boolean reflect = living instanceof EntityDragonBase dragon
                && DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.THORNS);
        if (dragonmaid$damageSnapshots == null) dragonmaid$damageSnapshots = new ArrayDeque<>();
        dragonmaid$damageSnapshots.push(new float[] {living.getHealth(), reflect ? 1 : 0, relevant ? 1 : 0});
    }

    @Inject(method = "actuallyHurt", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
    private void dragonmaid$applyActualLoss(DamageSource source, float amount, CallbackInfo ci) {
        if (dragonmaid$damageSnapshots == null || dragonmaid$damageSnapshots.isEmpty()) return;
        LivingEntity living = (LivingEntity) (Object) this;
        float[] snapshot = dragonmaid$damageSnapshots.pop();
        if (snapshot[2] == 0) return;
        DragonCombatAccessories.onActualHealthLoss(living, source, snapshot[0]);
        if (snapshot[1] != 0) DragonThorns.onHealthLoss((EntityDragonBase) living, source, snapshot[0]);
    }
}
