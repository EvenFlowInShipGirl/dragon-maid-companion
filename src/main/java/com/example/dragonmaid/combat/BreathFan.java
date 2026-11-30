package com.example.dragonmaid.combat;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Geometry shared by authoritative damage and the client-only moving front. */
public record BreathFan(Vec3 origin, Vec3 forward, double range, double halfAngle, double speed) {
    public Vec3 right() {
        Vec3 perpendicular = forward.cross(new Vec3(0, 1, 0));
        return perpendicular.lengthSqr() < 0.0001 ? new Vec3(1, 0, 0) : perpendicular.normalize();
    }

    public Vec3 up() { return right().cross(forward).normalize(); }
    public double width(double distance) { return 0.3 + Math.tan(halfAngle) * distance; }
    public double height(double distance) { return 0.25 + width(distance) * 0.35; }
    public Vec3 center(double distance) { return origin.add(forward.scale(distance)); }

    public AABB bounds(double back, double front) {
        return new AABB(center(back), center(front)).inflate(width(front) + 0.5);
    }

    public boolean intersects(AABB box, double back, double front) {
        Vec3 delta = box.getCenter().subtract(origin);
        double along = delta.dot(forward);
        double axialRadius = projectedRadius(box, forward);
        if (along + axialRadius < back || along - axialRadius > front || along + axialRadius < 0) return false;
        double distance = Mth.clamp(along, back, front);
        return Math.abs(delta.dot(right())) <= width(distance) + projectedRadius(box, right())
                && Math.abs(delta.dot(up())) <= height(distance) + projectedRadius(box, up());
    }

    private static double projectedRadius(AABB box, Vec3 axis) {
        return (Math.abs(axis.x) * box.getXsize() + Math.abs(axis.y) * box.getYsize()
                + Math.abs(axis.z) * box.getZsize()) * 0.5;
    }
}
