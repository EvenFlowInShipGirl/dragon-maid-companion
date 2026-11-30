package com.example.dragonmaid.client;

/** Per-entity presentation clock. Corpse loading never replays dying, and dying never loops. */
final class FemaleLifeTimeline {
    enum Phase { ACTIVE, ENTER, INJURED, RECOVERING, DYING, DEAD }
    record Frame(Phase phase, double tick, int revision, boolean resumeSeated) {}
    private Phase phase = Phase.ACTIVE;
    private double started, last = Double.NaN;
    private int generation, revision;

    Frame update(double time, boolean fallen, boolean injured, boolean freshFall, int nextGeneration,
            double enterTicks, double breathingTicks, double deathTicks, double recoveryTicks, boolean canRecoverSeated) {
        boolean resumeSeated = false;
        boolean reset = !Double.isFinite(last) || time < last || time - last > 5 || generation != nextGeneration;
        if (reset) {
            phase = !fallen ? Phase.ACTIVE : injured ? (freshFall ? Phase.ENTER : Phase.INJURED) : Phase.DEAD;
            started = time;
            revision++;
        } else if (!fallen) {
            if ((phase == Phase.ENTER || phase == Phase.INJURED) && canRecoverSeated) {
                phase = Phase.RECOVERING; started = time; revision++;
            } else if (phase != Phase.ACTIVE && (phase != Phase.RECOVERING || !canRecoverSeated)) {
                phase = Phase.ACTIVE; started = time; revision++;
            }
        } else if (injured) {
            if (phase == Phase.ACTIVE || phase == Phase.RECOVERING || phase == Phase.DEAD || phase == Phase.DYING) {
                phase = Phase.ENTER; started = time; revision++;
            }
        } else if (phase != Phase.DYING && phase != Phase.DEAD) {
            phase = Phase.DYING; started = time; revision++;
        }
        if (phase == Phase.ENTER && time - started >= enterTicks) {
            started += enterTicks; phase = Phase.INJURED; revision++;
        }
        if (phase == Phase.DYING && time - started >= deathTicks) {
            phase = Phase.DEAD; started = time; revision++;
        }
        if (phase == Phase.RECOVERING && time - started >= recoveryTicks) {
            phase = Phase.ACTIVE; started = time; revision++; resumeSeated = true;
        }
        generation = nextGeneration;
        last = time;
        double tick = Math.max(0, time - started);
        if (phase == Phase.INJURED) tick %= Math.max(1, breathingTicks);
        if (phase == Phase.DEAD || phase == Phase.ACTIVE) tick = 0;
        return new Frame(phase, tick, revision, resumeSeated);
    }
}
