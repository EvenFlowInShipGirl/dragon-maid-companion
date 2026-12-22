package com.example.dragonmaid.animation;

/** One server-owned attack timeline. World ticks also let late trackers join mid-motion. */
public record TailSweepState(long round, int revision, long startedAt, float yaw, long cancelledAt) {
    public static final double PLAYBACK_SPEED = 1.25;
    public static final double FAST_PLAYBACK_SPEED = PLAYBACK_SPEED * 1.2;
    public static final int CLIP_DURATION = 30;
    public static final double DURATION = CLIP_DURATION / PLAYBACK_SPEED;
    public static final int FADE_TICKS = 4;
    public static final int WATERFOWL = 7, THRUST = 9, QUICK_WATERFOWL = 11, WATERFOWL_SLOW_TAKEOFF = 13;
    public static final int MIN_WATERFOWL_FLIGHT = 14, MAX_WATERFOWL_FLIGHT = 24;
    private static final int IMPULSE_WATERFOWL_BASE = 15;
    // 15..35 encode waterfowl flight durations. Keep the next pair for the rescue clip.
    public static final int RESCUE = 37, RESCUE_HIT = 23, RESCUE_DURATION = 42;
    public static final int WATERFOWL_APPROACH = 18, WATERFOWL_DIVE = 34;
    public static final int QUICK_WATERFOWL_APPROACH = 12, QUICK_WATERFOWL_DIVE = 20;
    private static final int WATERFOWL_TAKEOFF_FRAME = 6;
    private static final int WATERFOWL_START_EXTENSION = 2;
    private static final int WATERFOWL_RECOVERY = 18;
    public static final int THRUST_ATTACK = 7, THRUST_EXIT = 37, THRUST_HIT = 23;
    private static final int CLIP_HIT_START = 13;
    private static final int CLIP_HIT_END = 15;
    public static final int SWING_TICK = (int)Math.ceil(11 / PLAYBACK_SPEED);
    public static final int HIT_START = (int)Math.ceil(CLIP_HIT_START / PLAYBACK_SPEED);
    public static final int HIT_END = (int)Math.ceil(CLIP_HIT_END / PLAYBACK_SPEED);

    public static double clipTick(double age) {
        return Math.max(0, Math.min(CLIP_DURATION, age * PLAYBACK_SPEED));
    }

    // 1/2 are ordinary start/cancel; 3/4 are accelerated start/cancel.
    // 5/6 use the independent 54-tick armed jump clip. Existing packet fields stay intact.
    public int motion() { return (revision & 1) == 0 ? revision - 1 : revision; }
    public static int waterfowlLeapMotion(int flightTicks) {
        return IMPULSE_WATERFOWL_BASE + 2 * (flightTicks - MIN_WATERFOWL_FLIGHT);
    }
    private boolean impulseWaterfowl() {
        return motion() >= IMPULSE_WATERFOWL_BASE && motion() <= waterfowlLeapMotion(MAX_WATERFOWL_FLIGHT);
    }
    public boolean armed() { return motion() == 5 || waterfowl(); }
    public boolean waterfowl() { return motion() == WATERFOWL || compactWaterfowl(); }
    private boolean compactWaterfowl() { return motion() == QUICK_WATERFOWL || motion() == WATERFOWL_SLOW_TAKEOFF || impulseWaterfowl(); }
    public boolean thrust() { return motion() == THRUST; }
    public boolean rescue() { return motion() == RESCUE; }
    public boolean fast() { return revision == 3 || revision == 4; }
    public double speed() { return armed() || thrust() || rescue() ? 1 : fast() ? FAST_PLAYBACK_SPEED : PLAYBACK_SPEED; }
    public double duration() {
        if (compactWaterfowl()) return diveTick() + 8 + WATERFOWL_RECOVERY;
        return switch (motion()) {
            case WATERFOWL -> WATERFOWL_DIVE + 48;
            case THRUST -> THRUST_EXIT + 8;
            case RESCUE -> RESCUE_DURATION;
            case 5 -> 54;
            default -> CLIP_DURATION / speed();
        };
    }
    public double sample(double age) {
        double tick = Math.max(0, Math.min(duration(), age));
        if (!compactWaterfowl()) return tick * speed();
        int diveStart = diveTick();
        int takeoff = waterfowlTakeoffTick();
        double approach = impulseWaterfowl() ? takeoff + (diveStart - takeoff) * .55
                : QUICK_WATERFOWL_APPROACH + startExtension();
        // The launch impulse and the authored launch frame meet on the same tick.
        if (tick < takeoff) return tick * WATERFOWL_TAKEOFF_FRAME / takeoff;
        if (tick < approach) return WATERFOWL_TAKEOFF_FRAME
                + (tick - takeoff) * (WATERFOWL_APPROACH - WATERFOWL_TAKEOFF_FRAME) / (approach - takeoff);
        if (tick < diveStart) return WATERFOWL_APPROACH
                + (tick - approach) * (WATERFOWL_DIVE - WATERFOWL_APPROACH) / (diveStart - approach);
        // Keep the dive and impact at authored speed, then shorten the grounded recovery.
        double dive = tick - diveStart;
        return WATERFOWL_DIVE + (dive <= 8 ? dive : 8 + (dive - 8) * 40 / WATERFOWL_RECOVERY);
    }
    private int startExtension() { return motion() == WATERFOWL_SLOW_TAKEOFF ? WATERFOWL_START_EXTENSION : 0; }
    public int waterfowlTakeoffTick() { return motion() == WATERFOWL_SLOW_TAKEOFF || impulseWaterfowl() ? 5 : 4; }
    public int diveTick() {
        if (impulseWaterfowl()) {
            int flightTicks = MIN_WATERFOWL_FLIGHT + (motion() - IMPULSE_WATERFOWL_BASE) / 2;
            return waterfowlTakeoffTick() + flightTicks - 5;
        }
        return compactWaterfowl() ? QUICK_WATERFOWL_DIVE + startExtension() : WATERFOWL_DIVE;
    }
    public int swingTick() { return waterfowl() ? diveTick() + 4 : armed() ? 22 : (int)Math.ceil(11 / speed()); }
    public int hitStart() { return waterfowl() ? diveTick() + 5 : armed() ? 23 : (int)Math.ceil(CLIP_HIT_START / speed()); }
    public int hitEnd() { return waterfowl() ? diveTick() + 8 : armed() ? 26 : (int)Math.ceil(CLIP_HIT_END / speed()); }
    public int hitFrameAt(int age) {
        if (waterfowl()) return Math.max(0, Math.min(10, (age - hitStart()) * 4));
        if (armed()) return (int)(Math.max(23, Math.min(25.5, sample(age))) * 4 - 92);
        double tick = Math.max(CLIP_HIT_START, Math.min(CLIP_HIT_END, sample(age)));
        return (int)((tick - CLIP_HIT_START) * 4);
    }

    public double segmentStart(double tick) {
        if (waterfowl()) return tick >= WATERFOWL_DIVE ? WATERFOWL_DIVE : tick >= WATERFOWL_APPROACH ? WATERFOWL_APPROACH : 0;
        if (thrust()) return tick >= THRUST_EXIT ? THRUST_EXIT : tick >= THRUST_ATTACK ? THRUST_ATTACK : 0;
        return 0;
    }

    public String animation(double segmentStart) {
        if (rescue()) return "animation.dragon_shared.rescue_giant_tail_study";
        if (waterfowl()) return "animation.dragon_shared.waterfowl_blade_tail." + switch ((int)segmentStart) {
            case WATERFOWL_DIVE -> "dive";
            case WATERFOWL_APPROACH -> "approach";
            default -> "start";
        };
        if (thrust()) return "animation.dragon_lightning.wing_thrust." + switch ((int)segmentStart) {
            case THRUST_EXIT -> "exit";
            case THRUST_ATTACK -> "attack";
            default -> "enter";
        };
        return armed() ? "animation.dragon_shared.armed_tail_spin" : "animation.dragon_shared.tail_sweep";
    }

    /** V2 collision samples cover clip ticks 13 through 15, including the correction at tick 14. */
    public static int hitFrame(int age) {
        double tick = Math.max(CLIP_HIT_START, Math.min(CLIP_HIT_END, clipTick(age)));
        return (int)((tick - CLIP_HIT_START) * 4);
    }

    public boolean running(long now) {
        return cancelledAt < 0 && now >= startedAt && now - startedAt < duration();
    }

    public TailSweepState cancel(long now) {
        return cancelledAt >= 0 ? this : new TailSweepState(round, revision + 1, startedAt, yaw, now);
    }
}
