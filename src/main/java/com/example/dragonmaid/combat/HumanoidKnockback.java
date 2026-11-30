package com.example.dragonmaid.combat;

import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import java.util.UUID;

/** A form-specific bonus; native attributes and other mods' modifiers remain intact. */
public final class HumanoidKnockback {
    private static final UUID BONUS = UUID.fromString("df466a2d-466b-41ef-8767-96affb917f4a");
    private HumanoidKnockback() {}

    /** Called on form, age, attribute refresh and load events, never polled each tick. */
    public static void refresh(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return;
        var resistance = dragon.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (resistance == null) return;
        double amount = !DragonForms.isHumanoid(dragon) ? 0 : switch (dragon.getDragonStage()) {
            case 3 -> .20;
            case 4 -> .35;
            case 5 -> .50;
            default -> 0;
        };
        var previous = resistance.getModifier(BONUS);
        if (previous != null && previous.getAmount() == amount) return;
        resistance.removeModifier(BONUS);
        if (amount > 0) resistance.addTransientModifier(new AttributeModifier(BONUS,
                "Humanoid dragon knockback resistance", amount, AttributeModifier.Operation.ADDITION));
    }
}
