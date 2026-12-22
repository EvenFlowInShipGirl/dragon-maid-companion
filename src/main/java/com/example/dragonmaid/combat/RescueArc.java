package com.example.dragonmaid.combat;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** The same 240-degree arc selects the facing and the victims of the rescue sweep. */
record RescueArc(float yaw, List<LivingEntity> targets) {
    private static final double HALF = 120;
    private record Bearing(LivingEntity target, double angle) {}

    static RescueArc aim(EntityDragonBase dragon, double radius, UUID attacker, float fallback) {
        var bearings = new ArrayList<Bearing>();
        var hits = new ArrayList<LivingEntity>();
        for (var target : dragon.level().getEntitiesOfClass(LivingEntity.class,
                dragon.getBoundingBox().inflate(radius, 2, radius), e -> HumanoidTargetGoal.isEnemy(dragon, e))) {
            double dx = target.getX() - dragon.getX(), dz = target.getZ() - dragon.getZ();
            if (dx * dx + dz * dz > radius * radius || !dragon.hasLineOfSight(target)) continue;
            if (dx == 0 && dz == 0) hits.add(target);
            else bearings.add(new Bearing(target, Math.toDegrees(Math.atan2(-dx, dz))));
        }
        bearings.sort(Comparator.comparingDouble(Bearing::angle));
        int n = bearings.size(), primary = -1;
        for (int i = 0; i < n; i++) {
            if (bearings.get(i).target.getUUID().equals(attacker)) primary = i;
        }

        // Slide once around the circle. If reachable, the original attacker must be inside.
        // Among equally populated arcs prefer the smallest turn from the previous aim.
        int start = 0, count = 0;
        double bestYaw = fallback, bestTurn = Double.POSITIVE_INFINITY;
        for (int left = 0, right = 0; left < n; left++) {
            double first = bearings.get(left).angle;
            while (right < left + n && angle(bearings, right) - first <= HALF * 2) right++;
            if (primary >= 0 && (primary < left ? primary + n : primary) >= right) continue;
            if (right - left < count) continue;
            double last = angle(bearings, right - 1);
            double center = (first + last) / 2;
            // Leave ten degrees of margin where possible so small movements don't flip the pose.
            double slack = Math.max(0, HALF - (last - first) / 2 - 10);
            double yaw = center + Mth.clamp(Mth.wrapDegrees(fallback - center), -slack, slack);
            double turn = Math.abs(Mth.wrapDegrees(yaw - fallback));
            if (right - left == count && turn >= bestTurn) continue;
            start = left;
            count = right - left;
            bestYaw = yaw;
            bestTurn = turn;
        }
        for (int i = start; i < start + count; i++) hits.add(bearings.get(i % n).target);
        return new RescueArc((float)Mth.wrapDegrees(bestYaw), hits);
    }

    private static double angle(List<Bearing> sorted, int index) {
        return sorted.get(index % sorted.size()).angle + (index >= sorted.size() ? 360 : 0);
    }
}
