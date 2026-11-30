package com.example.dragonmaid.client;

import net.minecraft.util.Mth;

/** Tracks which predicted item use owns the crosshair feedback. */
public final class LongswordParryFeedback {
    private static final int FADE_TICKS = 10;
    private int sequence = -1;
    private int successTick = -1;

    public void start(int useSequence) {
        sequence = useSequence;
        successTick = -1;
    }

    public boolean succeed(int useSequence, int now) {
        if (spent() || useSequence >= 0 && useSequence != sequence) return false;
        successTick = now;
        return true;
    }

    public boolean spent() { return successTick >= 0; }

    public float successAge(int now, float partialTick) { return now - successTick + partialTick; }

    public static float windowFill(int useTicks, float partialTick, int windupTicks, int windowTicks) {
        float elapsed = useTicks + partialTick;
        if (useTicks < windupTicks) return Mth.clamp(elapsed / windupTicks, 0, 1);
        if (windowTicks <= 0) return 0;
        return Mth.clamp(1 - (elapsed - windupTicks) / windowTicks, 0, 1);
    }

    public static int fadeAlpha(float age) {
        return Math.round(255 * Math.max(0, 1 - age / FADE_TICKS));
    }
}
