package com.example.dragonmaid.client;

import com.example.dragonmaid.combat.AirTridentThrow;

/** Hand-local Z keys from the V8 trident handoff, in model units. */
final class TridentGrip {
    private static final float[] ENTER = {0, 0, .18F, 6, .4F, 10.5F};
    private static final float[] EXIT = {0, 10.5F, .20F, 6, .45F, 0};
    private static final float[] DOWN_THRUST = {0, 10.5F, .4F, 10.5F, .43F, 9.2F,
            .46F, 6.8F, .49F, 5.5F, .58F, 5.3F, .68F, 5.5F, .84F, 8.5F, 1F, 10.5F, 1.1F, 10.5F};
    private static final float[] THROW = {0, 0, .18F, 10, .34F, 14, .64F, 14};
    private static final float[] AIR_THROW = {0, 0, .18F, 10, .36F, 12.5F, .64F, 12.5F};

    private TridentGrip() {}

    static float offset(String clip, double tick) {
        float seconds = (float)(tick / 20);
        return switch (clip) {
            case "animation.dragon_ice.trident.melee_enter" -> sample(ENTER, seconds);
            case "animation.dragon_ice.trident.melee_exit" -> sample(EXIT, seconds);
            case "animation.dragon_ice.trident.melee_2" -> sample(DOWN_THRUST, seconds);
            case "animation.dragon_ice.trident.throw" -> sample(THROW, seconds);
            case AirTridentThrow.CLIP -> sample(AIR_THROW, seconds);
            default -> 10.5F;
        };
    }

    private static float sample(float[] keys, float seconds) {
        int end = keys.length - 2;
        if (seconds <= keys[0]) return keys[1];
        for (int i = 0; i < end; i += 2) {
            if (seconds > keys[i + 2]) continue;
            float t = (seconds - keys[i]) / (keys[i + 2] - keys[i]);
            float a = keys[Math.max(1, i - 1)], b = keys[i + 1], c = keys[i + 3], d = keys[Math.min(i + 5, end + 1)];
            return b + .5F * t * ((c - a) + t * ((2 * a - 5 * b + 4 * c - d) + t * (3 * b - a - 3 * c + d)));
        }
        return keys[end + 1];
    }
}
