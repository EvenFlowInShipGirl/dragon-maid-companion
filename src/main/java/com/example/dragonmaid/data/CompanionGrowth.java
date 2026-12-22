package com.example.dragonmaid.data;

import com.example.dragonmaid.config.CompanionBalanceConfig;
import com.example.dragonmaid.mixin.DragonCommandAccessor;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Attribute endpoints adapt IAF's actual linear/rounded formula, without modifying its global fields. */
public final class CompanionGrowth {
    private static final Map<EntityDragonBase, Integer> APPLIED_AGE = new WeakHashMap<>();
    private CompanionGrowth() {}

    public static boolean owned(EntityDragonBase dragon) {
        var owner = dragon.getOwnerUUID();
        return dragon.isTame() && owner != null && (owner.getMostSignificantBits() != 0 || owner.getLeastSignificantBits() != 0);
    }

    public static double growthFraction(EntityDragonBase dragon) {
        int end = owned(dragon) ? CompanionBalanceConfig.values().fullGrowthDays() : 125;
        return GrowthRules.fraction(dragon.getAgeInTicks(), end);
    }

    public static void refresh(EntityDragonBase dragon) {
        if (dragon.level().isClientSide || !owned(dragon)) return;
        var config = CompanionBalanceConfig.values();
        int days = dragon.getAgeInDays();
        double healthEnd = config.maxHealth() > 0 ? config.maxHealth() : dragon.maximumHealth;
        double damageEnd = config.maxAttack() > 0 ? config.maxAttack() : dragon.maximumDamage;
        dragon.getAttribute(Attributes.MAX_HEALTH).setBaseValue(
                GrowthRules.health(dragon.minimumHealth, healthEnd, days, config.fullGrowthDays()));
        dragon.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(
                GrowthRules.attack(dragon.minimumDamage, damageEnd, days, config.fullGrowthDays()));
        dragon.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(
                GrowthRules.curve(dragon.minimumSpeed, dragon.maximumSpeed, days, config.fullGrowthDays()));
        HumanoidHealth.refresh(dragon);
        // Growth itself does not heal; form multiplier changes preserve health percentage.
        if (dragon.getHealth() > dragon.getMaxHealth()) dragon.setHealth(dragon.getMaxHealth());
        com.example.dragonmaid.accessory.MiniatureForm.refreshMovement(dragon);
        com.example.dragonmaid.combat.HumanoidKnockback.refresh(dragon);
        APPLIED_AGE.put(dragon, dragon.getAgeInDays());
    }

    /** Piggybacks the existing once-per-second growth check; no world scans or extra tick handler. */
    public static void check(EntityDragonBase dragon) {
        Integer previous = APPLIED_AGE.get(dragon);
        if (owned(dragon)) {
            if (previous == null || previous != dragon.getAgeInDays()) refresh(dragon);
        } else if (APPLIED_AGE.remove(dragon) != null) {
            ((DragonCommandAccessor)dragon).dragonmaid$refreshCommandAttributes();
        }
    }

    public static int scales(long days, int quantity, double chance, RandomSource random) {
        return GrowthRules.scales(days, quantity, chance, () -> random.nextDouble());
    }
}
