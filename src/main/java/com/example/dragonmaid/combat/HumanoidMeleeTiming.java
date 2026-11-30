package com.example.dragonmaid.combat;

/** One committed strike (optionally including the opening) or its six-tick exit.
 * The server owns the full start time. Trackers receive its low 15 bits as part of the
 * existing action field, so late trackers see the same pose without new replay metadata IDs.
 */
public record HumanoidMeleeTiming(int strike, boolean sword, boolean fast, boolean opening,
                                  boolean exiting, long start, boolean axe, boolean trident) {
    private static final int CLOCK_PERIOD = 1 << 15;
    private static final int OPEN = 4, EXIT = 8, SWORD = 16, FAST = 32;
    private static final int AXE_FIRST = 4, AXE_SECOND = 8, AXE_OPEN = 12, AXE_EXIT_FIRST = 16, AXE_EXIT_SECOND = 20;
    private static final int AXE_DURATION = 31, BLEND_TICKS = 6;
    private static final int TRIDENT_OPEN = 24, TRIDENT_THROW = 28;
    private static final int TRIDENT_ENTER_TICKS = 8, TRIDENT_EXIT_TICKS = 9;
    public static final int TRIDENT_RELEASE_TICK = 13;
    private static final int QUICK_TRIDENT_RELEASE_TICK = 10, QUICK_TRIDENT_DURATION = 22;
    private static final int TRIDENT_THROW_DURATION = 27;

    public HumanoidMeleeTiming(int strike, boolean sword, boolean fast, boolean opening, boolean exiting, long start) {
        this(strike, sword, fast, opening, exiting, start, false, false);
    }

    public static HumanoidMeleeTiming begin(HumanoidMeleeTiming previous, boolean sword, boolean fast, long now) {
        return begin(previous, sword, false, fast, now);
    }

    public static HumanoidMeleeTiming begin(HumanoidMeleeTiming previous, boolean sword, boolean axe, boolean fast, long now) {
        return begin(previous, sword, axe, false, fast, now);
    }

    static HumanoidMeleeTiming begin(HumanoidMeleeTiming previous, boolean sword, boolean axe, boolean trident, boolean fast, long now) {
        boolean chain = previous != null && !previous.exiting && !previous.throwingTrident()
                && previous.sword == sword && previous.axe == axe && previous.trident == trident;
        int next = chain ? previous.strike % (axe ? 2 : 3) + 1 : 1;
        return new HumanoidMeleeTiming(next, sword, fast, !chain, false, now, axe, trident);
    }

    static HumanoidMeleeTiming tridentThrow(long now) {
        return new HumanoidMeleeTiming(0, true, true, false, false, now, false, true);
    }

    public boolean throwingTrident() { return trident && strike == 0; }

    public HumanoidMeleeTiming exit(long now) {
        return new HumanoidMeleeTiming(strike, sword, fast, false, true, now, axe, trident);
    }

    public int encode() {
        int phase;
        if (trident) {
            // Old strikes never set OPEN and EXIT together. Reuse those codes without growing the wire field.
            phase = throwingTrident() ? TRIDENT_THROW : opening ? TRIDENT_OPEN : strike | OPEN | EXIT | (exiting ? SWORD : 0);
        } else if (axe) {
            // Axe phases use the previously unused strike-zero codes. The clock and old replay codes stay intact.
            phase = opening ? AXE_OPEN : exiting ? (strike == 1 ? AXE_EXIT_FIRST : AXE_EXIT_SECOND)
                    : (strike == 1 ? AXE_FIRST : AXE_SECOND);
        } else {
            phase = strike | (opening ? OPEN : 0) | (exiting ? EXIT : 0) | (sword ? SWORD : 0);
        }
        return (((int) start & (CLOCK_PERIOD - 1)) << 6) | phase | (fast ? FAST : 0);
    }

    public static HumanoidMeleeTiming decode(int bits, long now) {
        int clock = bits >>> 6;
        int elapsed = Math.floorMod((int)now - clock + CLOCK_PERIOD / 2, CLOCK_PERIOD) - CLOCK_PERIOD / 2;
        long start = now - elapsed;
        boolean fast = (bits & FAST) != 0;
        if ((bits & 3) == 0) {
            int phase = bits & 28;
            if (phase == TRIDENT_OPEN) return new HumanoidMeleeTiming(1, true, fast, true, false, start, false, true);
            if (phase == TRIDENT_THROW) return new HumanoidMeleeTiming(0, true, fast, false, false, start, false, true);
            if (phase == 0 || phase > AXE_EXIT_SECOND) return null; // legacy swing or unused code
            return new HumanoidMeleeTiming(phase == AXE_SECOND || phase == AXE_EXIT_SECOND ? 2 : 1,
                    true, fast, phase == AXE_OPEN, phase >= AXE_EXIT_FIRST, start, true, false);
        }
        if ((bits & (OPEN | EXIT)) == (OPEN | EXIT))
            return new HumanoidMeleeTiming(bits & 3, true, fast, false, (bits & SWORD) != 0, start, false, true);
        return new HumanoidMeleeTiming(bits & 3, (bits & SWORD) != 0, (bits & FAST) != 0,
                (bits & OPEN) != 0, (bits & EXIT) != 0, now - elapsed);
    }

    private int ticks(int authored) {
        return fast ? (authored * 5 + 5) / 6 : authored;
    }

    public int hitTick() {
        if (throwingTrident()) return fast ? QUICK_TRIDENT_RELEASE_TICK : TRIDENT_RELEASE_TICK;
        if (trident) return ticks((opening ? TRIDENT_ENTER_TICKS : 0) + (strike == 1 ? 9 : 10));
        if (axe) return ticks((opening ? BLEND_TICKS : 0) + (strike == 1 ? 16 : 14));
        return ticks((opening ? 6 : 0) + (sword && strike == 3 ? 7 : 6));
    }

    public int duration() {
        if (throwingTrident()) return fast ? QUICK_TRIDENT_DURATION : TRIDENT_THROW_DURATION;
        if (trident) return ticks(exiting ? TRIDENT_EXIT_TICKS : (opening ? TRIDENT_ENTER_TICKS : 0)
                + switch (strike) { case 1 -> 18; case 2 -> 22; default -> 24; });
        if (axe) return ticks(exiting ? BLEND_TICKS : (opening ? BLEND_TICKS : 0) + AXE_DURATION);
        // The short sword clips hold their prepared end pose until the ordinary melee cooldown expires.
        return ticks(exiting ? 6 : (opening ? 6 : 0) + 24);
    }

    public record Frame(String clip, double tick, float weight) {
        public Frame(String clip, double tick) { this(clip, tick, 1); }
    }

    public Frame frame(long now, float partial) {
        double elapsed = Math.max(0, now - start + partial);
        double age = elapsed * (fast ? 1.2 : 1.0);
        if (trident) {
            String prefix = "animation.dragon_ice.trident.";
            if (throwingTrident()) return new Frame(prefix + "throw", throwFrame(elapsed));
            if (exiting) return new Frame(prefix + "melee_exit", age);
            if (opening && age < TRIDENT_ENTER_TICKS) return new Frame(prefix + "melee_enter", age);
            return new Frame(prefix + "melee_" + strike, opening ? age - TRIDENT_ENTER_TICKS : age);
        }
        if (axe) {
            String clip = strike == 1 ? "animation.dragon_special.axe_sample" : "animation.dragon_special.axe_sample2";
            if (exiting) return new Frame(clip, AXE_DURATION, (float)(1 - age / BLEND_TICKS));
            if (opening && age < BLEND_TICKS) return new Frame(clip, 0, (float)(age / BLEND_TICKS));
            return new Frame(clip, opening ? age - BLEND_TICKS : age);
        }
        String family = sword ? "animation.dragon_shared.sword_" : "animation.dragon_shared.claw_";
        if (exiting) return new Frame(sword ? family + "exit_" + strike : family + "exit", age);
        if (opening && age < 6) return new Frame(family + "enter", age);
        return new Frame(family + strike, opening ? age - 6 : age);
    }

    private double throwFrame(double elapsed) {
        if (!fast) return elapsed;
        if (elapsed <= QUICK_TRIDENT_RELEASE_TICK) return elapsed * TRIDENT_RELEASE_TICK / QUICK_TRIDENT_RELEASE_TICK;
        return TRIDENT_RELEASE_TICK + (elapsed - QUICK_TRIDENT_RELEASE_TICK)
                * (TRIDENT_THROW_DURATION - TRIDENT_RELEASE_TICK) / (QUICK_TRIDENT_DURATION - QUICK_TRIDENT_RELEASE_TICK);
    }
}
