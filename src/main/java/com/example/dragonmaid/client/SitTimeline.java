package com.example.dragonmaid.client;

/** Visual-only sitting; neither delays movement/combat nor changes the original sit command. */
final class SitTimeline {
    enum Phase { NONE, ENTER, LOOP, EXIT }
    record Frame(Phase phase, double tick, int revision) { boolean active() { return phase != Phase.NONE; } }
    private Phase phase = Phase.NONE;
    private double started, last = Double.NaN;
    private int generation, revision;
    private boolean requested;
    private boolean restoreLoop;

    /** A seated wake-up already ends in the sitting pose; do not replay kneeling. */
    void resumeLoop() { restoreLoop = true; }

    Frame update(double time, boolean seated, boolean interrupt, int nextGeneration,
            double enterTicks, double loopTicks, double exitTicks) {
        boolean reset = !Double.isFinite(last) || time < last || time - last > 5 || generation != nextGeneration;
        if (reset) {
            // Newly tracked/teleported dragons already sitting appear in the stable pose.
            // Keep that intent if spawn-time ground/action state temporarily blocks the pose.
            restoreLoop = seated;
            phase = seated && !interrupt ? Phase.LOOP : Phase.NONE;
            started = time; revision++;
        } else if (interrupt) {
            if (phase != Phase.NONE) { phase = Phase.NONE; started = time; revision++; }
        } else if (seated && (!requested || phase == Phase.NONE)) {
            phase = restoreLoop ? Phase.LOOP : Phase.ENTER; started = time; revision++;
        } else if (!seated && requested && phase != Phase.NONE) {
            phase = Phase.EXIT; started = time; revision++;
        }
        requested = seated && !interrupt;
        if (!seated || phase == Phase.LOOP) restoreLoop = false;
        generation = nextGeneration; last = time;
        if (phase == Phase.ENTER && time - started >= enterTicks) {
            started += enterTicks; phase = Phase.LOOP; revision++;
        }
        if (phase == Phase.EXIT && time - started >= exitTicks) {
            phase = Phase.NONE; started = time; revision++;
        }
        double tick = Math.max(0, time - started);
        if (phase == Phase.LOOP) tick %= Math.max(1, loopTicks);
        return new Frame(phase, tick, revision);
    }
}
