package com.example.dragonmaid.client;

/** Client-only fire/ice forge pose, driven by the existing synchronized action. */
final class ForgeBreathTimeline {
    private static final double BLEND_TICKS = 5;
    private static final double FIRST_ANIMATION_TICKS = 29;
    private double last = Double.NaN, phaseAt, transitionAt;
    private int generation, revision;
    private boolean working;
    private float transitionWeight;

    BreathTimeline.Frame update(double time, boolean nextWorking, boolean interrupt, int nextGeneration) {
        boolean reset = !Double.isFinite(last) || time < last || time - last > 5 || generation != nextGeneration;
        if (reset) {
            working = nextWorking && !interrupt;
            // A dragon that is already working when it becomes visible is already in the held pose.
            transitionWeight = working ? 1 : 0;
            transitionAt = time - BLEND_TICKS;
            phaseAt = time - FIRST_ANIMATION_TICKS;
            revision++;
        } else {
            float current = weight(time);
            boolean desired = nextWorking && !interrupt;
            if (interrupt) {
                working = false;
                transitionWeight = 0;
                transitionAt = time - BLEND_TICKS;
            } else if (working != desired) {
                working = desired;
                transitionWeight = current;
                transitionAt = time;
                if (working) { phaseAt = time; revision++; }
            }
        }
        generation = nextGeneration;
        last = time;
        float weight = weight(time);
        if (weight <= 0) return null;
        double sampleTime = working ? time : transitionAt;
        double firstTick = Math.max(0, Math.min(FIRST_ANIMATION_TICKS, (sampleTime - phaseAt) * 2));
        // No periodic shot impulse: forge breath is a continuous stream, not a combat volley.
        return new BreathTimeline.Frame(-1L - revision, 0, false, weight, firstTick, 8, Double.POSITIVE_INFINITY);
    }

    private float weight(double time) {
        float t = (float) Math.max(0, Math.min(1, (time - transitionAt) / BLEND_TICKS));
        t = t * t * (3 - 2 * t);
        return working ? transitionWeight + (1 - transitionWeight) * t : transitionWeight * (1 - t);
    }
}
