package com.example.dragonmaid.client;

/** Visual sequence driven by synced actions; never extends or delays actual lightning emission. */
final class LightningBreathTimeline {
    enum Phase { NONE, START, LOOP, END }
    record Frame(Phase phase, double tick, int revision) { boolean active() { return phase != Phase.NONE; } }
    private Phase phase = Phase.NONE;
    private double started, last = Double.NaN;
    private int generation, revision;

    // The rider may be rendered before the dragon observes the first frame after release.
    boolean finishing(double time, int nextGeneration, double endTicks) {
        if (reset(time, nextGeneration)) return false;
        return switch (phase) {
            case START, LOOP -> endTicks > 0;
            case END -> time - started < endTicks;
            default -> false;
        };
    }

    private boolean reset(double time, int nextGeneration) {
        return !Double.isFinite(last) || time < last || time - last > 5 || generation != nextGeneration;
    }

    Frame update(double time, boolean breathing, boolean interrupt, int nextGeneration,
            double startTicks, double loopTicks, double endTicks) {
        if (reset(time, nextGeneration)) {
            // An already active dragon returning to view must not replay a stale preparation.
            phase = breathing && !interrupt ? Phase.LOOP : Phase.NONE;
            started = time; revision++;
        } else if (interrupt) {
            if (phase != Phase.NONE) { phase = Phase.NONE; started = time; revision++; }
        } else if (breathing && (phase == Phase.NONE || phase == Phase.END)) {
            phase = Phase.START; started = time; revision++;
        } else if (!breathing && (phase == Phase.START || phase == Phase.LOOP)) {
            phase = Phase.END; started = time; revision++;
        }
        generation = nextGeneration; last = time;
        if (phase == Phase.START && time - started >= startTicks) {
            started += startTicks; phase = Phase.LOOP; // Authored boundary is continuous.
        }
        if (phase == Phase.END && time - started >= endTicks) {
            phase = Phase.NONE; started = time; revision++;
        }
        double tick = Math.max(0, time - started);
        if (phase == Phase.LOOP) tick %= Math.max(1, loopTicks);
        return new Frame(phase, tick, revision);
    }
}
