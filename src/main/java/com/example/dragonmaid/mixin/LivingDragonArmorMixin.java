package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.DragonArmor;
import com.example.dragonmaid.combat.DragonCombatAccessories;
import com.example.dragonmaid.combat.SpecialWeapons;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingDragonArmorMixin {
    @Inject(method = "getArmorValue", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$totalArmor(CallbackInfoReturnable<Integer> cir) {
        if ((Object)this instanceof EntityDragonBase dragon && dragon.isTame()) {
            cir.setReturnValue(DragonArmor.totalArmor(dragon));
        }
    }

    @Inject(method = "getDamageAfterArmorAbsorb", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/damagesource/CombatRules;getDamageAfterAbsorb(FFF)F"),
            cancellable = true)
    private void dragonmaid$dragonArmor(DamageSource source, float damage, CallbackInfoReturnable<Float> cir) {
        LivingEntity victim = (LivingEntity)(Object)this;
        if (victim instanceof EntityDragonBase dragon && dragon.isTame()) {
            // The original method already handled armor bypass and hurtArmor before this point.
            float toughness = (float) dragon.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            cir.setReturnValue(DragonArmor.afterArmor(damage, DragonArmor.armorForDamage(dragon), toughness));
        } else if (DragonCombatAccessories.isFireAxeHit(victim, source)) {
            // Replace only the armor input to the vanilla formula. Its caller still applies
            // the existing shield, armor wear, effect, enchantment and absorption rules.
            float armor = victim.getArmorValue() * (1.0F - SpecialWeapons.FIRE_AXE_ARMOR_IGNORED);
            float toughness = (float)victim.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            cir.setReturnValue(CombatRules.getDamageAfterAbsorb(damage, armor, toughness));
        }
    }
}
