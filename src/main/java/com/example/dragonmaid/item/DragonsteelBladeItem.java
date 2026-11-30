package com.example.dragonmaid.item;

import com.example.dragonmaid.combat.KatanaCharge;
import com.github.alexthe666.iceandfire.IafConfig;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;

public final class DragonsteelBladeItem extends ElementalBladeItem {
    private record DamageModifiers(double damage, Multimap<Attribute, AttributeModifier> values) {}
    private volatile DamageModifiers cachedModifiers;

    DragonsteelBladeItem(boolean longsword, SwordItem originalSword) {
        super(originalSword.getTier(), longsword, longsword ? .80F : 0, () -> originalSword);
    }

    private double configuredDamage() {
        // Ice and Fire's sword adds the configured total minus the player's base point of attack.
        return IafConfig.dragonsteelBaseDamage - 1 + (isLongsword() ? 0 : KatanaCharge.BASE_DAMAGE_OFFSET);
    }

    @Override public float getDamage() {
        return (float) configuredDamage();
    }

    @Override public int getMaxDamage(ItemStack stack) {
        return originalSword().getMaxDamage(stack);
    }

    @Override public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        var defaults = super.getDefaultAttributeModifiers(slot);
        if (slot != EquipmentSlot.MAINHAND) return defaults;
        double damage = configuredDamage();
        var cached = cachedModifiers;
        if (cached == null || cached.damage() != damage) {
            var values = ImmutableMultimap.<Attribute, AttributeModifier>builder()
                    .put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier",
                            damage, AttributeModifier.Operation.ADDITION))
                    .putAll(Attributes.ATTACK_SPEED, defaults.get(Attributes.ATTACK_SPEED))
                    .build();
            cached = new DamageModifiers(damage, values);
            cachedModifiers = cached;
        }
        return cached.values();
    }
}
