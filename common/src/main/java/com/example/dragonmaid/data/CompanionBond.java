package com.example.dragonmaid.data;

/** Mutable relationship for one dragon and one owner. Only the platform decides which ticks qualify. */
public final class CompanionBond {
    public static final int INITIAL = 100;
    public static final int MAX = 200;
    public static final int TOGETHER_RANGE = 32;
    public static final int HEAL_AFFINITY = 120;
    public static final int REUNION_AFFINITY = 150;
    public static final int TICKS_PER_DAY = 24_000;
    public static final int GROWTH_BONUS = 3;
    private static final int HEAL_PERIOD = 200;
    private static final int REPEAT_HIT_TICKS = 200;
    private static final int WAKE_AGAIN = 65;

    private double points = INITIAL;
    private long lastHit = Long.MIN_VALUE;
    private boolean slowReturn, deepSleep;
    private int togetherTicks, healingTicks;

    /** Restore saved hysteresis flags verbatim. Healing progress is intentionally transient. */
    public static CompanionBond restore(double points, long lastHit, boolean slowReturn,
                                        boolean deepSleep, int togetherTicks) {
        CompanionBond bond = new CompanionBond();
        bond.points = clamp(points);
        bond.lastHit = lastHit;
        bond.slowReturn = slowReturn;
        bond.deepSleep = deepSleep;
        if (points < MAX && togetherTicks >= 0 && togetherTicks < TICKS_PER_DAY)
            bond.togetherTicks = togetherTicks;
        return bond;
    }

    public double points() { return points; }
    public long lastHit() { return lastHit; }
    public boolean slowReturn() { return slowReturn; }
    public boolean deepSleep() { return deepSleep; }
    public int togetherTicks() { return togetherTicks; }

    /** Count actual recovery separately for each resource, without pooling remainders. */
    public static int mealPoints(int hungerRestored, float healthRestored, int growthBonus) {
        return Math.max(0, hungerRestored) / 10 + (int)(Math.max(0F, healthRestored) / 10F) + growthBonus;
    }

    public static boolean countsAsHit(float damage) {
        return Float.isFinite(damage) && damage >= 0.5F;
    }

    public void ownerHit(long now, float damage, float maxHealth, boolean inCombat, boolean enteredInjury) {
        if (!countsAsHit(damage)) return;
        boolean repeated = lastHit != Long.MIN_VALUE && now >= lastHit && now - lastHit < REPEAT_HIT_TICKS;
        lastHit = now;
        double cost = 0;
        if (enteredInjury && !inCombat) cost = 10;
        else if (enteredInjury || repeated || damage >= maxHealth * 0.1F) cost = damage / 10.0;
        change(-cost);
    }

    /** Returns the healing pulse before this tick's companionship gain, even at maximum affinity. */
    public boolean tickHealing(boolean atFullHealth) {
        if (points < HEAL_AFFINITY || atFullHealth) {
            healingTicks = 0;
            return false;
        }
        if (++healingTicks < HEAL_PERIOD) return false;
        healingTicks = 0;
        return true;
    }

    /** The caller applies this award through the same path as feeding. */
    public int tickTogether() {
        if (points >= MAX || ++togetherTicks < TICKS_PER_DAY) return 0;
        togetherTicks = 0;
        return 2;
    }

    public boolean restoresWakeOnHit(int gain) {
        return deepSleep && points + gain >= WAKE_AGAIN;
    }

    public void gain(int amount) { change(amount); }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(MAX, value));
    }

    private void change(double delta) {
        points = clamp(points + delta);
        if (points < HEAL_AFFINITY) healingTicks = 0;
        slowReturn = points <= 85 || points < 90 && slowReturn;
        deepSleep = points <= 60 || points < WAKE_AGAIN && deepSleep;
        if (points >= MAX) togetherTicks = 0;
    }

    public static boolean missedFullDay(boolean known, long lastDay, long day) {
        return known && lastDay > 0 && day - lastDay > 1;
    }
}
