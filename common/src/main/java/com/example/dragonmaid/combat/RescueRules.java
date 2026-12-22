package com.example.dragonmaid.combat;

/** Damage is the amount still owed after the owner's existing absorption has been spent. */
public final class RescueRules {
    public static final int COOLDOWN_TICKS = 10 * 60 * 20;
    private static final float CRITICAL = 0.10F;

    private RescueRules() {}

    public static boolean crossesThreshold(float health, float maximum, float absorptionBefore,
                                           float absorptionLeft, float damage) {
        float limit = maximum * CRITICAL;
        return Float.isFinite(damage) && damage >= 0 && health + absorptionBefore > limit
                && health + absorptionLeft - damage <= limit;
    }

    /** One rescue splits current health equally. Only damage past the threshold spends the gift. */
    public static final class Share {
        public final float dragonHealth;
        public final float ownerAbsorption;
        public final float remainingDamage;

        private Share(float dragonHealth, float ownerAbsorption, float remainingDamage) {
            this.dragonHealth = dragonHealth;
            this.ownerAbsorption = ownerAbsorption;
            this.remainingDamage = remainingDamage;
        }
    }

    public static Share share(float dragonHealth, float health, float maximum, float absorptionLeft, float damage) {
        float gift = dragonHealth * 0.5F;
        float toLine = Math.max(0, health + absorptionLeft - maximum * CRITICAL);
        float absorbed = Math.min(gift, Math.max(0, damage - toLine));
        return new Share(gift, absorptionLeft + (gift - absorbed), damage - absorbed);
    }
}
