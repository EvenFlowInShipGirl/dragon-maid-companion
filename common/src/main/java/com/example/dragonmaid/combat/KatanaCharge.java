package com.example.dragonmaid.combat;

/** Shared timing, reach, and combat tuning for player and dragon draws. */
public final class KatanaCharge {
    private static final int STAGE_COUNT = 3;
    public static final int STAGE_TICKS = 20;
    public static final int FULL_TICKS = STAGE_TICKS * STAGE_COUNT;
    private static final double MIN_RADIUS = 3;
    private static final double REACH_PER_STAGE = .5;
    public static final double ARC_DEGREES = 240;
    public static final float FULL_DAMAGE_MULTIPLIER = 2.0F;
    public static final int BASE_DAMAGE_OFFSET = -2;
    public static final float CHARGING_MOVE_SCALE = .40F;
    private static final int[] STAGE_COLORS = {0x41AAFF, 0xB372FF, 0xFF9033};

    private KatanaCharge() {}

    public static float progress(long ticks) {
        return progress(ticks, STAGE_TICKS);
    }

    public static float progress(long ticks, int stageTicks) {
        int fullTicks = fullTicks(stageTicks);
        return Math.max(0, Math.min(ticks, fullTicks)) / (float) fullTicks;
    }

    public static int stage(long ticks) {
        return stage(ticks, STAGE_TICKS);
    }

    public static int stage(long ticks, int stageTicks) {
        return (int) (Math.max(0, Math.min(ticks, fullTicks(stageTicks) - 1)) / stageTicks);
    }

    public static int fullTicks(int stageTicks) {
        return stageTicks * STAGE_COUNT;
    }

    public static int stageColor(int stage) {
        return STAGE_COLORS[stage];
    }

    public static double radius(float charge) {
        return MIN_RADIUS + stage(Math.round(charge * FULL_TICKS)) * REACH_PER_STAGE;
    }

    public static float lightArmorMultiplier(float armorPoints) {
        return 1.0F + 0.05F * Math.max(0, 10 - Math.max(0, armorPoints));
    }

    public static float fullDamageMultiplier(float armorPoints) {
        return FULL_DAMAGE_MULTIPLIER * lightArmorMultiplier(armorPoints);
    }
}
