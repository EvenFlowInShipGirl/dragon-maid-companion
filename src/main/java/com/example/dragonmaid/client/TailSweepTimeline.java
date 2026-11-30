package com.example.dragonmaid.client;

import com.example.dragonmaid.animation.TailSweepState;

/** Server-clock sampling; each round owns its clip and a short return to standing idle. */
final class TailSweepTimeline {
    static final double DURATION = TailSweepState.DURATION;
    static final int RECOVERY_TICKS = TailSweepState.FADE_TICKS;
    record Frame(double tick, double age, float weight, float yaw, TailSweepState motion) {
        boolean armed() { return motion.armed(); }
    }
    private TailSweepState state;

    TailSweepState state() { return state; }

    boolean accept(TailSweepState next) {
        if (!Float.isFinite(next.yaw()) || next.revision() < 0) return false;
        if (state != null && (next.round() < state.round()
                || next.round() == state.round() && (next.revision() <= state.revision()
                    || state.cancelledAt() >= 0 && next.cancelledAt() < 0
                    || next.startedAt() != state.startedAt() || next.motion() != state.motion() || Float.compare(next.yaw(), state.yaw()) != 0))) return false;
        state = next;
        return true;
    }

    Frame frame(double now) {
        if (state == null || now < state.startedAt()) return null;
        double finish = state.startedAt() + state.duration();
        if (state.cancelledAt() >= 0) finish = Math.min(finish, Math.max(state.startedAt(), state.cancelledAt()));
        if (now >= finish + RECOVERY_TICKS) return null;
        double age = Math.max(0, Math.min(now, finish) - state.startedAt());
        double recovery = Math.max(0, Math.min(1, (now - finish) / RECOVERY_TICKS));
        float weight = (float)(1 - recovery * recovery * (3 - 2 * recovery));
        return new Frame(state.sample(age), age, weight, state.yaw(), state);
    }
}
