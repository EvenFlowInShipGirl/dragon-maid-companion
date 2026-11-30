package com.example.dragonmaid.animation;

/** Immutable server timeline, in world ticks. No animation changes combat timing. */
public record BreathState(long round, int revision, int phase, boolean lightning,
        long prepareAt, int prepareTicks, long firstAt, long shotAt, int sequence, int shotType, long endedAt) {
    public static final int PREPARE = 0, READY = 1, ACTIVE = 2, END = 3, CANCEL = 4;
    public static final int WAVE = 1, BALL = 2, FIRST = 4, MELEE = 8;
    public boolean melee() { return (shotType & MELEE) != 0; }
    public boolean running() { return phase < END; }

    /** Mutable only on the server thread; coalesces simultaneous wave/ball emissions. */
    public static final class Round {
        private BreathState state;
        public Round(long id, long now, int duration, boolean lightning) {
            this(id, now, duration, lightning, false);
        }
        public Round(long id, long now, int duration, boolean lightning, boolean melee) {
            state = new BreathState(id, 1, PREPARE, lightning, now, Math.max(1, duration), -1, -1, 0, melee ? MELEE : 0, -1);
        }
        public BreathState state() { return state; }
        public void preparationRemaining(int remaining, long now) {
            if (state.phase != PREPARE) return;
            long start = now - (state.prepareTicks - Math.max(0, remaining));
            if (state.prepareAt == start) return;
            state = new BreathState(state.round, state.revision + 1, state.phase, state.lightning,
                    start, state.prepareTicks, state.firstAt, state.shotAt, state.sequence, state.shotType, state.endedAt);
        }
        public void phase(int phase, long now) {
            if (!state.running() || state.phase == phase) return;
            state = new BreathState(state.round, state.revision + 1, phase, state.lightning,
                    state.prepareAt, state.prepareTicks, state.firstAt, state.shotAt, state.sequence,
                    state.shotType, phase >= END ? now : -1);
        }
        public void shot(int type, long now) {
            if (!state.running()) return;
            boolean first = !state.lightning && (type & WAVE) != 0 && state.firstAt < 0;
            boolean sameTick = state.shotAt == now;
            int flags = type | (state.shotType & MELEE) | (first ? FIRST : 0) | (sameTick ? state.shotType : 0);
            state = new BreathState(state.round, state.revision + 1, ACTIVE, state.lightning,
                    state.prepareAt, state.prepareTicks, first ? now : state.firstAt, now,
                    sameTick ? state.sequence : state.sequence + 1, flags, -1);
        }
    }
}
