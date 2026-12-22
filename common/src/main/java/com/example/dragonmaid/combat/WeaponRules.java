package com.example.dragonmaid.combat;

public final class WeaponRules {
    public static final int MAX_ENCHANTMENT_LEVEL = 3;
    private static final float[] WINDSTEP_SPEED = {KatanaCharge.CHARGING_MOVE_SCALE, .60F, .90F, 1.20F};
    private static final float[] SECOND_CHANCE_PROBABILITY = {0F, .125F, .25F, .35F};
    private static final float[] DEFLECTION_PROBABILITY = {0F, .15F, .30F, .50F};

    private WeaponRules() {}

    private static int level(int value) {
        return Math.max(0, Math.min(MAX_ENCHANTMENT_LEVEL, value));
    }

    public static float chargeMovement(int windstep) {
        return WINDSTEP_SPEED[level(windstep)];
    }

    public static int chargeStageTicks(int quickDraw) {
        return KatanaCharge.STAGE_TICKS - 4 * level(quickDraw);
    }

    public static float counterChance(int secondChance) {
        return SECOND_CHANCE_PROBABILITY[level(secondChance)];
    }

    public static int parryBonusTicks(int steadyGuard) {
        return 5 * level(steadyGuard);
    }

    public static float deflectionChance(int deflection) {
        return DEFLECTION_PROBABILITY[level(deflection)];
    }

    public static double fireAxeDamageMultiplier(float maxHealth) {
        if (maxHealth < 40F) return 1.0;
        double progress = (Math.min(maxHealth, 400F) - 40.0) / 360.0;
        return 1.10 + 0.30 * progress;
    }
}
