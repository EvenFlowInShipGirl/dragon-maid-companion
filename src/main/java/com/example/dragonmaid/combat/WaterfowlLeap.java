package com.example.dragonmaid.combat;

import com.example.dragonmaid.animation.TailSweepState;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;

/** Predicts the ordinary land-mob travel arc before committing to a single launch. */
record WaterfowlLeap(Vec3 velocity, int flightTicks, double gravity) {
    static final double STANDOFF = 2.4;
    static final double MAX_DISTANCE = 12;
    private static final double HORIZONTAL_DRAG = .91F;
    private static final double VERTICAL_DRAG = .98F;
    private static final int MAX_LOW_ARC_TICKS = 17;
    private static final double MAX_LAUNCH_SPEED = 1.28;
    private static final double MAX_JUMP_HEIGHT = 2.8;

    static WaterfowlLeap toward(EntityDragonBase dragon, LivingEntity enemy) {
        Vec3 offset = enemy.position().subtract(dragon.position());
        Vec3 horizontal = new Vec3(offset.x, 0, offset.z);
        double distance = horizontal.length();
        double travel = Math.max(0, distance - STANDOFF);
        if (dragon.isNoGravity() || dragon.hasEffect(MobEffects.SLOW_FALLING) || dragon.hasEffect(MobEffects.LEVITATION))
            return null;
        double gravity = dragon.getAttributeValue(ForgeMod.ENTITY_GRAVITY.get());
        Vec3 heading = horizontal.normalize();
        int preferredTicks = (int) Math.round(Mth.lerp(Mth.clamp(travel / (MAX_DISTANCE - STANDOFF), 0, 1),
                TailSweepState.MIN_WATERFOWL_FLIGHT, MAX_LOW_ARC_TICKS));
        double gravityFactor = VERTICAL_DRAG * gravity / (1 - VERTICAL_DRAG);
        double maxLift = Double.POSITIVE_INFINITY;
        for (int tick = 1; tick <= MAX_LOW_ARC_TICKS; tick++) {
            double sum = dragSum(VERTICAL_DRAG, tick);
            maxLift = Math.min(maxLift, (MAX_JUMP_HEIGHT + gravityFactor * (tick - sum)) / sum);
        }
        for (int ticks = preferredTicks; ticks >= TailSweepState.MIN_WATERFOWL_FLIGHT; ticks--) {
            double verticalSum = dragSum(VERTICAL_DRAG, ticks);
            double lift = Math.min(maxLift, (gravityFactor * (ticks - verticalSum) - .01) / verticalSum);
            double previousSum = dragSum(VERTICAL_DRAG, ticks - 1);
            double forward = travel / dragSum(HORIZONTAL_DRAG, ticks);
            if (lift > 0 && lift * previousSum > gravityFactor * (ticks - 1 - previousSum)
                    && forward * forward + lift * lift <= MAX_LAUNCH_SPEED * MAX_LAUNCH_SPEED) {
                return new WaterfowlLeap(new Vec3(heading.x * forward, lift, heading.z * forward), ticks, gravity);
            }
        }
        return null;
    }

    private static double dragSum(double drag, int ticks) {
        return (1 - Math.pow(drag, ticks)) / (1 - drag);
    }

    boolean clear(EntityDragonBase dragon) {
        Vec3 position = dragon.position();
        Vec3 delta = Vec3.ZERO;
        Vec3 tickVelocity = velocity;
        var box = dragon.getBoundingBox().deflate(.01);
        for (int tick = 0; tick < flightTicks; tick++) {
            Vec3 next = delta.add(tickVelocity);
            // The last step is aimed just below the floor so vanilla records ground contact.
            if (tick == flightTicks - 1) next = new Vec3(next.x, Math.max(0, next.y), next.z);
            var swept = box.move(delta).expandTowards(next.subtract(delta));
            if (!HumanoidArmedSweep.clear(dragon, swept) || dragon.level().containsAnyLiquid(swept)) return false;
            delta = next;
            tickVelocity = new Vec3(tickVelocity.x * HORIZONTAL_DRAG,
                    (tickVelocity.y - gravity) * VERTICAL_DRAG, tickVelocity.z * HORIZONTAL_DRAG);
        }
        return HumanoidArmedSweep.supported(dragon, position.add(delta), position.y);
    }
}
