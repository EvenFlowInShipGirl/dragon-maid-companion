package com.example.dragonmaid.combat;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The plane shared by the iai hit test and its world-space arc. */
public final class KatanaSweep {
    private static final double HALF_THICKNESS = 1;
    private static final double HALF_ARC_COS = Math.cos(Math.toRadians(KatanaCharge.ARC_DEGREES / 2));

    private final Vec3 forward, side, normal;

    public KatanaSweep(float yaw, float pitch) {
        forward = Vec3.directionFromRotation(pitch, yaw);
        side = Vec3.directionFromRotation(0, yaw + 90);
        normal = side.cross(forward);
    }

    public Vec3 direction(double angle) {
        return forward.scale(Math.cos(angle)).add(side.scale(Math.sin(angle)));
    }

    public Vec3 normal() {
        return normal;
    }

    boolean hits(LivingEntity wielder, Vec3 origin, AABB target, double reach) {
        double reachSqr = reach * reach;
        Vec3 nearest = new Vec3(Mth.clamp(origin.x, target.minX, target.maxX),
                Mth.clamp(origin.y, target.minY, target.maxY), Mth.clamp(origin.z, target.minZ, target.maxZ));
        if (nearest.distanceToSqr(origin) > reachSqr) return false;
        var aimed = target.clip(origin, origin.add(forward.scale(reach)));
        if (aimed.isPresent() && canStrike(wielder, origin, aimed.get(), reachSqr)) return true;
        if (canStrike(wielder, origin, nearest, reachSqr)) return true;

        // A large hitbox can overlap the edge of the arc even when its nearest point is outside the plane.
        double[] xs = {nearest.x, target.minX, target.maxX};
        double[] ys = {nearest.y, target.minY, target.maxY};
        double[] zs = {nearest.z, target.minZ, target.maxZ};
        for (double x : xs) for (double y : ys) for (double z : zs) {
            if (x == nearest.x && y == nearest.y && z == nearest.z) continue;
            if (canStrike(wielder, origin, new Vec3(x, y, z), reachSqr)) return true;
        }
        return false;
    }

    private boolean canStrike(LivingEntity wielder, Vec3 origin, Vec3 point, double reachSqr) {
        Vec3 delta = point.subtract(origin);
        if (delta.lengthSqr() > reachSqr + 1E-6 || Math.abs(delta.dot(normal)) > HALF_THICKNESS) return false;
        double ahead = delta.dot(forward);
        if (ahead < HALF_ARC_COS * Math.hypot(ahead, delta.dot(side))) return false;
        return wielder.level().clip(new ClipContext(origin, point, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, wielder)).getType() == HitResult.Type.MISS;
    }
}
