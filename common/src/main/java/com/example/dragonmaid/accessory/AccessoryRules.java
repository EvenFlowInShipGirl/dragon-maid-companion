package com.example.dragonmaid.accessory;

import java.util.function.ToIntFunction;

public final class AccessoryRules {
    public static final int MAX_SLOTS = 5;

    private AccessoryRules() {}

    public static int unlockedSlots(int growthStage, int knowledgeLevel) {
        int growthSlots = growthStage >= 3 ? 2 : 1;
        return growthSlots + Math.max(0, Math.min(3, knowledgeLevel));
    }

    public static int wardingArmor(int stage) {
        return 4 - wardingToughness(stage);
    }

    public static int wardingToughness(int stage) {
        return Math.max(0, Math.min(5, stage) - 2);
    }

    /** Each enabled stat counts equally, regardless of its configured cap. */
    public static <S> int sealStage(S[] stats, ToIntFunction<S> capOf, ToIntFunction<S> valueOf) {
        double progress = 0;
        int enabled = 0;
        for (S stat : stats) {
            int cap = capOf.applyAsInt(stat);
            if (cap == 0) continue;
            progress += Math.max(0, Math.min(valueOf.applyAsInt(stat), cap)) / (double) cap;
            enabled++;
        }
        if (enabled == 0) return 1;
        // Avoid rounding down at an exact third due to floating-point summation.
        int thirds = (int) (3 * progress / enabled + 1.0E-9);
        return 1 + Math.min(2, thirds);
    }
}
