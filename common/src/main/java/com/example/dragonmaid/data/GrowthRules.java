package com.example.dragonmaid.data;

import java.util.function.DoubleSupplier;

/** The caller supplies the configured endpoints and a positive growth duration. */
public final class GrowthRules {
    private GrowthRules() {}

    public static int stage(int days) {
        return days >= 100 ? 5 : days >= 75 ? 4 : days >= 50 ? 3 : days >= 25 ? 2 : 1;
    }

    public static boolean canStartHumanoid(int days, int knowledge) {
        return stage(days) >= 3 && knowledge >= 1;
    }

    public static double fraction(int ageTicks, int fullGrowthDays) {
        return Math.max(0, Math.min(1, ageTicks / 24000.0 / fullGrowthDays));
    }

    public static double curve(double minimum, double maximum, int ageDays, int fullGrowth) {
        int days = Math.max(0, Math.min(ageDays, fullGrowth));
        // Match IAF's divide-then-multiply order before rounding health and attack.
        return minimum + (maximum - minimum) / fullGrowth * days;
    }

    public static long health(double start, double end, int days, int fullGrowth) {
        return Math.max(1, Math.round(curve(Math.min(start, end), end, days, fullGrowth)));
    }

    public static long attack(double start, double end, int days, int fullGrowth) {
        return Math.max(0, Math.round(curve(Math.min(start, end), end, days, fullGrowth)));
    }

    public static float rescaleHealth(float health, float oldMaximum, float newMaximum) {
        float fraction = oldMaximum > 0 ? Math.max(0, Math.min(health / oldMaximum, 1)) : 0;
        return fraction * newMaximum;
    }

    /** Binomial trials via geometric gaps; even an edited age jump takes at most 64 successes. */
    public static int scales(long days, int quantity, double chance, DoubleSupplier random) {
        if (days <= 0 || quantity <= 0 || chance <= 0) return 0;
        if (chance >= 1) return (int)Math.min(64, days * quantity);
        int amount = 0;
        double logFailure = Math.log1p(-chance);
        while (days > 0 && amount < 64) {
            long missed = (long)Math.floor(Math.log1p(-random.getAsDouble()) / logFailure);
            if (missed >= days) break;
            days -= missed + 1;
            amount = Math.min(64, amount + quantity);
        }
        return amount;
    }
}
