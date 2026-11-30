package com.example.dragonmaid.client;

/** Per-entity client motion, independent of rendering and of Minecraft world initialization. */
final class LocomotionMotion {
    static final double STRIDE_MODEL_UNITS = 12;
    // Visual cadence tuning; neither changes navigation speed nor the authored keyframes.
    static final double WALK_PLAYBACK_MULTIPLIER = 0.6;
    static final double SOFT_WALK_CYCLES_PER_SECOND = 1.1;
    static final double MAX_WALK_CYCLES_PER_SECOND = 1.75;
    static final float MAX_TAIL_TURN_DEGREES = 12;
    static final int BLEND_TICKS = 4;
    private static int nextGeneration;
    private final float[] tail = new float[6];
    private final float[] previousTail = new float[6];
    private HumanoidFallTimeline falling;
    private int lastTick = Integer.MIN_VALUE;
    private double x, z, walkTime, previousWalkTime;
    private float flightX, flightZ, previousFlightX, previousFlightZ;
    private float yaw, walkWeight, previousWalkWeight;
    private boolean moving;
    private int generation;

    void update(int tick, double nextX, double nextZ, float nextYaw, float scale, boolean groundMotion) {
        update(tick, nextX, nextZ, nextYaw, scale, groundMotion, groundMotion);
    }

    void update(int tick, double nextX, double nextZ, float nextYaw, float scale, boolean groundMotion, boolean tailMotion) {
        if (tick == lastTick) return;
        int elapsed = tick - lastTick;
        double distance = Math.hypot(nextX - x, nextZ - z);
        if (lastTick == Integer.MIN_VALUE || elapsed <= 0 || elapsed > 5
                || distance > 1.5 * elapsed || !Double.isFinite(distance)) {
            lastTick = tick; x = nextX; z = nextZ; yaw = nextYaw;
            moving = false;
            walkTime = previousWalkTime = 0;
            walkWeight = previousWalkWeight = 0;
            flightX = previousFlightX = flightZ = previousFlightZ = 0;
            java.util.Arrays.fill(tail, 0);
            java.util.Arrays.fill(previousTail, 0);
            // Also distinguish a new state after leaving and returning to human form.
            generation = ++nextGeneration;
            return;
        }
        previousWalkTime = walkTime;
        previousWalkWeight = walkWeight;
        previousFlightX = flightX;
        previousFlightZ = flightZ;
        flightX += ((float) ((nextX - x) / elapsed) - flightX) * .5F;
        flightZ += ((float) ((nextZ - z) / elapsed) - flightZ) * .5F;
        System.arraycopy(tail, 0, previousTail, 0, tail.length);
        double safeScale = Math.max(0.1, scale);
        double speed = distance / elapsed / safeScale;
        // Hysteresis prevents idle/walk chatter from tiny synchronization corrections.
        moving = groundMotion && speed > (moving ? 0.004 : 0.01);
        walkWeight = approach(walkWeight, moving ? 1 : 0, elapsed / (float)BLEND_TICKS);
        if (moving) {
            double rate = speed / (STRIDE_MODEL_UNITS / 16) * 20 * WALK_PLAYBACK_MULTIPLIER;
            // A hard cap made ordinary fast walking and much faster movement look identical.
            // This continuous curve still responds to actual speed above its soft knee.
            if (rate > SOFT_WALK_CYCLES_PER_SECOND) {
                double excess = rate - SOFT_WALK_CYCLES_PER_SECOND;
                double headroom = MAX_WALK_CYCLES_PER_SECOND - SOFT_WALK_CYCLES_PER_SECOND;
                rate = SOFT_WALK_CYCLES_PER_SECOND + headroom * excess / (headroom + excess);
            }
            // One cycle is 20 animation ticks; the game runs at 20 ticks per second.
            walkTime += rate * elapsed;
        }
        float turn = clamp(wrapDegrees(nextYaw - yaw) / elapsed, -30, 30);
        for (int step = 0; step < elapsed; step++) {
            // Reverse traversal makes each segment follow its parent's previous tick, not
            // its just-updated value. No extra periodic swing is added to the authored clips.
            for (int i = tail.length - 1; i > 0; i--)
                tail[i] += ((tailMotion ? tail[i - 1] * 0.82F : 0) - tail[i]) * 0.24F;
            // GeoReplacedEntityRenderer rotates the body by (180 - bodyYaw), while
            // RenderUtils applies bone Y rotation directly. Positive local Y therefore
            // opposes a positive bodyYaw change and makes the tail lag behind the turn.
            tail[0] = tailMotion ? clamp(tail[0] * 0.90F + turn * 0.85F,
                    -MAX_TAIL_TURN_DEGREES, MAX_TAIL_TURN_DEGREES) : tail[0] * 0.6F;
        }
        lastTick = tick; x = nextX; z = nextZ; yaw = nextYaw;
    }

    void restartGaitAfterAction() {
        // The full-body clip ends in standing idle, not an arbitrary suspended walk phase.
        moving = false;
        walkTime = previousWalkTime = 0;
        walkWeight = previousWalkWeight = 0;
    }

    float weight(float partial) { return lerp(previousWalkWeight, walkWeight, partial); }
    double walkTick(float partial) { return previousWalkTime + (walkTime - previousWalkTime) * clamp(partial, 0, 1); }
    float tailRadians(int segment, float partial) {
        return (float)Math.toRadians(lerp(previousTail[segment], tail[segment], partial));
    }
    int generation() { return generation; }
    float flightX(float partial) { return lerp(previousFlightX, flightX, partial); }
    float flightZ(float partial) { return lerp(previousFlightZ, flightZ, partial); }
    HumanoidFallTimeline falling() {
        if (falling == null) falling = new HumanoidFallTimeline();
        return falling;
    }
    private static float approach(float value, float target, float step) {
        return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
    }
    private static float lerp(float a, float b, float t) { return a + (b - a) * clamp(t, 0, 1); }
    private static float clamp(float value, float min, float max) { return Math.max(min, Math.min(max, value)); }
    private static float wrapDegrees(float value) {
        value %= 360;
        return value >= 180 ? value - 360 : value < -180 ? value + 360 : value;
    }
}
