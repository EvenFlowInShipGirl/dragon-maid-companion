package com.example.dragonmaid.combat;

import com.example.dragonmaid.item.ServiceDragonArmorItem;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Dragon-only armor calculation. The shared Minecraft armor attribute remains unchanged. */
public final class DragonArmor {
    private static final int MAX_TOTAL_ARMOR = 40;
    private static final float MAX_EFFECTIVE_ARMOR = 22.5F;
    private static final double SPECIALTY_BONUS = .5;

    private DragonArmor() {}

    public static int totalArmor(EntityDragonBase dragon) {
        return (int) Math.min(MAX_TOTAL_ARMOR, rawArmor(dragon));
    }

    public static float armorForDamage(EntityDragonBase dragon) {
        // Keep the equipment's half-point in damage math even when the armor display is an integer.
        return specialtyBonus(dragon) > 0 ? (float) Math.min(MAX_TOTAL_ARMOR, rawArmor(dragon)) : totalArmor(dragon);
    }

    public static double specialtyBonus(EntityDragonBase dragon) {
        if (dragon.dragonInventory == null) return 0;
        int pieces = 0;
        for (int slot = 1; slot <= 4; slot++) {
            if (ServiceDragonArmorItem.isSpecialtyArmor(dragon.dragonInventory.getItem(slot))) pieces++;
        }
        return pieces * SPECIALTY_BONUS;
    }

    /** Reproduce AttributeInstance's modifier ordering without its global 30-point cap. */
    public static double rawArmor(EntityDragonBase dragon) {
        AttributeInstance armor = dragon.getAttribute(Attributes.ARMOR);
        if (armor == null) return 0;

        double base = armor.getBaseValue();
        for (AttributeModifier modifier : armor.getModifiers(AttributeModifier.Operation.ADDITION)) {
            base += modifier.getAmount();
        }
        double value = base;
        for (AttributeModifier modifier : armor.getModifiers(AttributeModifier.Operation.MULTIPLY_BASE)) {
            value += base * modifier.getAmount();
        }
        for (AttributeModifier modifier : armor.getModifiers(AttributeModifier.Operation.MULTIPLY_TOTAL)) {
            value *= 1.0D + modifier.getAmount();
        }
        if (!Double.isFinite(value)) return armor.getValue();
        return Math.max(0.0D, value);
    }

    /** Vanilla formula with a dragon-only maximum of 90% ordinary armor reduction. */
    public static float afterArmor(float damage, float armor, float toughness) {
        float divisor = 2.0F + toughness / 4.0F;
        float effective = Math.min(MAX_EFFECTIVE_ARMOR,
                Math.max(armor * 0.2F, armor - damage / divisor));
        return damage * (1.0F - effective / 25.0F);
    }
}
