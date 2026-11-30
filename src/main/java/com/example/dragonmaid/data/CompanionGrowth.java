package com.example.dragonmaid.data;

import com.example.dragonmaid.config.CompanionBalanceConfig;
import com.example.dragonmaid.mixin.DragonCommandAccessor;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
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
        return Mth.clamp(dragon.getAgeInTicks() / 24000.0 / end, 0, 1);
    }

    public static void refresh(EntityDragonBase dragon) {
        if (dragon.level().isClientSide || !owned(dragon)) return;
        var config = CompanionBalanceConfig.values();
        double days = Mth.clamp(dragon.getAgeInDays(), 0, config.fullGrowthDays());
        double healthEnd = config.maxHealth() > 0 ? config.maxHealth() : dragon.maximumHealth;
        double damageEnd = config.maxAttack() > 0 ? config.maxAttack() : dragon.maximumDamage;
        dragon.getAttribute(Attributes.MAX_HEALTH).setBaseValue(Math.max(1,
                Math.round(curve(Math.min(dragon.minimumHealth, healthEnd), healthEnd, days, config.fullGrowthDays()))));
        dragon.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(Math.max(0,
                Math.round(curve(Math.min(dragon.minimumDamage, damageEnd), damageEnd, days, config.fullGrowthDays()))));
        dragon.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(curve(dragon.minimumSpeed, dragon.maximumSpeed, days, config.fullGrowthDays()));
        if (config.limitArmorGrowth())
            dragon.getAttribute(Attributes.ARMOR).setBaseValue(curve(dragon.minimumArmor, dragon.maximumArmor, days, config.fullGrowthDays()));
        HumanoidHealth.refresh(dragon);
        // Growth itself does not heal; form multiplier changes preserve health percentage.
        if (dragon.getHealth() > dragon.getMaxHealth()) dragon.setHealth(dragon.getMaxHealth());
        com.example.dragonmaid.accessory.MiniatureForm.refreshMovement(dragon);
        com.example.dragonmaid.combat.HumanoidKnockback.refresh(dragon);
        APPLIED_AGE.put(dragon, dragon.getAgeInDays());
    }

    private static double curve(double minimum, double maximum, double days, int fullGrowth) {
        // Match IAF's divide-then-multiply order before rounding health and attack.
        return minimum + (maximum - minimum) / fullGrowth * days;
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

    /** Binomial trials via geometric gaps; even an edited age jump takes at most 64 successes. */
    public static int scales(long days, int quantity, double chance, RandomSource random) {
        if (days <= 0 || quantity <= 0 || chance <= 0) return 0;
        if (chance >= 1) return (int)Math.min(64, days * quantity);
        int amount = 0;
        double logFailure = Math.log1p(-chance);
        while (days > 0 && amount < 64) {
            long missed = (long)Math.floor(Math.log1p(-random.nextDouble()) / logFailure);
            if (missed >= days) break;
            days -= missed + 1;
            amount = Math.min(64, amount + quantity);
        }
        return amount;
    }
}
