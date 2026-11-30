package com.example.dragonmaid.client;

import com.example.dragonmaid.animation.BreathState;

/** Pure timeline logic shared by rendering and offline verification. Times are ticks, not seconds. */
final class BreathTimeline {
    private BreathState state;
    private double cancelledAt = Double.NaN;
    private int forecastRevision, forecastSequence;
    private long forecastAt = -1;
    private EyeFrame releasedEye = EyeFrame.OPEN;
    private double eyeReleaseAt = Double.NaN;
    record EyeFrame(boolean first, double tick, float weight) {
        static final EyeFrame OPEN = new EyeFrame(false, 2, 0);
    }
    record Frame(long round, int sequence, boolean lightning, float weight, double firstTick,
            double followTick, double shotAge, boolean melee) {
        Frame(long round, int sequence, boolean lightning, float weight, double firstTick, double followTick, double shotAge) {
            this(round, sequence, lightning, weight, firstTick, followTick, shotAge, false);
        }
    }

    boolean accept(BreathState next) {
        if (state != null && (next.round() < state.round()
                || next.round() == state.round() && (next.revision() <= state.revision()
                    || next.sequence() < state.sequence() || Double.isFinite(cancelledAt)
                    || !state.running() && next.running()))) return false;
        if (state == null || next.round() != state.round()) {
            cancelledAt = Double.NaN; forecastRevision = 0; forecastSequence = 0; forecastAt = -1;
            releasedEye = EyeFrame.OPEN; eyeReleaseAt = Double.NaN;
        } else if (state.running() && (next.phase() == BreathState.CANCEL
                || next.phase() == BreathState.END && next.firstAt() < 0)) {
            releaseEye(next.endedAt());
        }
        state = next;
        if (!state.running() || state.sequence() >= forecastSequence) forecastAt = -1;
        return true;
    }
    boolean forecast(long round, int revision, int sequence, long at, double now) {
        if (state == null || round != state.round() || revision <= forecastRevision
                || !state.running() || Double.isFinite(cancelledAt)
                || !state.lightning() && state.firstAt() < 0) return false;
        long acceptedAt = sequence > state.sequence() && at - now >= 2 ? at : -1;
        if (forecastAt >= 0 && forecastAt != acceptedAt) releaseEye(now);
        forecastRevision = revision;
        forecastSequence = sequence;
        // A late packet never starts a delayed blink after (or immediately before) emission.
        forecastAt = acceptedAt;
        return true;
    }
    EyeFrame eye(double now) {
        if (state == null) return EyeFrame.OPEN;
        if (!Double.isFinite(cancelledAt) && state.phase() != BreathState.CANCEL) {
            if (!state.lightning() && !state.melee()) {
                // The authored first clip closes during preparation, holds at 1s and opens
                // over the first post-shot tick, including a first shot merged with END.
                if (state.firstAt() < 0 && state.running())
                    return new EyeFrame(true, frame(now).firstTick(), 1);
                if (state.firstAt() >= 0 && now - state.firstAt() < 1)
                    return new EyeFrame(true, 20 + Math.max(0, now - state.firstAt()), 1);
            }
            // The latest followup eyelids close at clip 0.15s and reopen at 0.20s;
            // firing still aligns to 0.10s. Keep the authored post-shot eye segment,
            // even when the shot and END arrive together, without replaying its lead-in.
            double shotAge = now - state.shotAt();
            if (state.sequence() > 0 && (state.shotType() & BreathState.FIRST) == 0
                    && shotAge >= 0 && shotAge < 2)
                return new EyeFrame(false, 2 + shotAge, 1);
            if (state.running() && forecastAt >= 0 && state.sequence() < forecastSequence
                    && now >= forecastAt - 2 && now < forecastAt + 2)
                return new EyeFrame(false, now - (forecastAt - 2), 1);
            // Actual emission always wins over a withdrawn forecast's residual closure.
            if (Double.isFinite(eyeReleaseAt) && state.shotAt() >= eyeReleaseAt) return EyeFrame.OPEN;
        }
        if (!Double.isFinite(eyeReleaseAt)) return EyeFrame.OPEN;
        float weight = releasedEye.weight() * (1 - smooth((now - eyeReleaseAt) / 2));
        return weight > 0 ? new EyeFrame(releasedEye.first(), releasedEye.tick(), weight) : EyeFrame.OPEN;
    }
    private void releaseEye(double now) { releasedEye = eye(now); eyeReleaseAt = now; }
    void cancel(double now) {
        if (state != null && !Double.isFinite(cancelledAt)) { releaseEye(now); cancelledAt = now; }
    }
    BreathState state() { return state; }
    Frame frame(double now) {
        if (state == null) return new Frame(0, 0, false, 0, 0, 8, Double.POSITIVE_INFINITY);
        boolean cancelled = Double.isFinite(cancelledAt) || state.phase() == BreathState.CANCEL;
        double end = Double.isFinite(cancelledAt) ? cancelledAt : state.endedAt();
        double sampleTime = cancelled ? Math.min(now, end) : now;
        double first = state.firstAt() >= 0 ? Math.min(29, 20 + Math.max(0, sampleTime - state.firstAt()))
                : state.phase() == BreathState.READY ? 20
                : Math.min(20, Math.max(0, sampleTime - state.prepareAt()) * 20 / state.prepareTicks());
        double age = state.sequence() > 0 ? sampleTime - state.shotAt() : Double.POSITIVE_INFINITY;
        double follow = (state.shotType() & BreathState.FIRST) == 0 && state.sequence() > 0
                ? Math.min(8, 2 + Math.max(0, age)) : 8;
        float weight = smooth((sampleTime - state.prepareAt()) / 4);
        if (cancelled || state.phase() == BreathState.END) {
            // Natural completion lets the final impulse finish, then releases in five ticks.
            // Forced cancellation freezes its current pose and fades immediately.
            double release = cancelled ? end : Math.max(end, state.sequence() == 0 ? end
                    : state.shotAt() + ((state.shotType() & BreathState.FIRST) != 0 ? 9 : 6));
            weight *= 1 - smooth((now - release) / 5);
        }
        return new Frame(state.round(), state.sequence(), state.lightning(), weight, first, follow, age, state.melee());
    }
    private static float smooth(double value) {
        float t = (float)Math.max(0, Math.min(1, value));
        return t * t * (3 - 2 * t);
    }
}
