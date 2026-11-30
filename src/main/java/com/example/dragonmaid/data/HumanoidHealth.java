package com.example.dragonmaid.data;

import com.example.dragonmaid.config.CompanionBalanceConfig;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.UUID;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** A single saved modifier keeps form health independent of age and other attribute bonuses. */
public final class HumanoidHealth {
    private static final UUID MODIFIER_ID = UUID.fromString("f5fa59ab-8723-4ad1-b906-e90bde230c40");
    private HumanoidHealth() {}

    /** Called on form changes, completed loads and attribute rebuilds, never every frame. */
    public static void refresh(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return;
        var attribute = dragon.getAttribute(Attributes.MAX_HEALTH);
        if (attribute == null) return;
        double multiplier = CompanionGrowth.owned(dragon) && DragonForms.isHumanoid(dragon)
                ? CompanionBalanceConfig.values().humanoidHealthMultiplier() : 1.0;
        double amount = multiplier - 1.0;
        var previous = attribute.getModifier(MODIFIER_ID);
        if (previous == null && amount == 0 || previous != null && previous.getAmount() == amount
                && previous.getOperation() == AttributeModifier.Operation.MULTIPLY_TOTAL) return;
        float health = dragon.getHealth();
        float maximum = dragon.getMaxHealth();
        if (previous != null) attribute.removeModifier(MODIFIER_ID);
        if (amount != 0) {
            // Save the modifier with the entity: LivingEntity reads/clamps Health before
            // our form flag is loaded, so a transient bonus could truncate a >1x save.
            attribute.addPermanentModifier(new AttributeModifier(MODIFIER_ID, "Dragon Maid human-form health",
                    amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        float fraction = maximum > 0 ? Mth.clamp(health / maximum, 0, 1) : 0;
        dragon.setHealth(fraction * dragon.getMaxHealth());
    }
}
