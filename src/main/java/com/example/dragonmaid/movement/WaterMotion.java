package com.example.dragonmaid.movement;

/** Bounded, damped vertical steering; does not accumulate a repeated swimming jump. */
public final class WaterMotion {
    public static final double MAX_VERTICAL_SPEED = 0.09;
    public static final double SHORE_SPEED = 0.18;
    private WaterMotion() {}

    public static double surfaceError(double depth, double eyeHeight) {
        return depth - Math.max(0.2, eyeHeight - 0.25);
    }

    /** A small moving waterline gives idle surface float a gentle rise and fall. */
    public static double surfaceBob(int tick, int entityId) {
        return Math.sin((tick + entityId * 7.0) * 0.10) * 0.06;
    }

    public static double verticalSpeed(double previous, double heightError, boolean leavingWater) {
        double limit = leavingWater ? SHORE_SPEED : MAX_VERTICAL_SPEED;
        double velocity = previous * 0.5 + heightError * 0.1;
        // Damping toward the exact bank height would stall below its collision lip.
        if (leavingWater && heightError > 0) velocity = Math.max(0.16, velocity);
        return Math.max(-limit, Math.min(limit, velocity));
    }
}
