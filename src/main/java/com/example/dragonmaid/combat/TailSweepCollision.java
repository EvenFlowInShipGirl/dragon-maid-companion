package com.example.dragonmaid.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.Arrays;

/** Exact segment-to-box distance for a swept sphere; avoids inflated-box corner hits. */
public final class TailSweepCollision {
    private TailSweepCollision() {}

    /** Returns the closest point on the target box when the swept sphere actually reaches it. */
    public static Vec3 contact(Vec3 start, Vec3 end, AABB box, double radius) {
        double[] origin = {start.x, start.y, start.z};
        double[] delta = {end.x - start.x, end.y - start.y, end.z - start.z};
        double[] lower = {box.minX, box.minY, box.minZ};
        double[] upper = {box.maxX, box.maxY, box.maxZ};
        double[] cuts = new double[8];
        int size = 2;
        cuts[0] = 0;
        cuts[1] = 1;
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(delta[axis]) < 1.0E-12) continue;
            double enter = (lower[axis] - origin[axis]) / delta[axis];
            double exit = (upper[axis] - origin[axis]) / delta[axis];
            if (enter > 0 && enter < 1) cuts[size++] = enter;
            if (exit > 0 && exit < 1) cuts[size++] = exit;
        }
        Arrays.sort(cuts, 0, size);
        double bestDistance = Double.POSITIVE_INFINITY;
        double bestTime = 0;
        // Within each interval, the clamped distance is one quadratic polynomial.
        for (int interval = 0; interval < size - 1; interval++) {
            double left = cuts[interval], right = cuts[interval + 1];
            double middle = (left + right) * 0.5;
            double a = 0, b = 0;
            for (int axis = 0; axis < 3; axis++) {
                double point = origin[axis] + delta[axis] * middle;
                double boundary;
                if (point < lower[axis]) boundary = lower[axis];
                else if (point > upper[axis]) boundary = upper[axis];
                else continue;
                a += delta[axis] * delta[axis];
                b += delta[axis] * (origin[axis] - boundary);
            }
            double time = a > 1.0E-20 ? clamp(-b / a, left, right) : left;
            double distance = 0;
            for (int axis = 0; axis < 3; axis++) {
                double point = origin[axis] + delta[axis] * time;
                double difference = point - clamp(point, lower[axis], upper[axis]);
                distance += difference * difference;
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                bestTime = time;
            }
        }
        if (!Double.isFinite(radius) || radius < 0 || bestDistance > radius * radius + 1.0E-12) return null;
        return new Vec3(clamp(origin[0] + delta[0] * bestTime, lower[0], upper[0]),
                clamp(origin[1] + delta[1] * bestTime, lower[1], upper[1]),
                clamp(origin[2] + delta[2] * bestTime, lower[2], upper[2]));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
