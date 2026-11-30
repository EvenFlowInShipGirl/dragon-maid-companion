package com.example.dragonmaid.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;

/** Visual phase changes follow observed motion. Only an actual touchdown starts the impact. */
final class HumanoidFallTimeline {
    private static final double MIN_DROP = 1.5;
    private static final int ENTER_TICKS = 7, BRACE_TICKS = 7, LAND_TICKS = 9, RECOVER_TICKS = 18;

    enum Phase {
        NONE(""), ENTER("fall_enter"), FALL("fall"), BRACE("fall_brace"), LAND("land"), RECOVER("land_recover");

        final String clip;

        Phase(String name) { clip = "animation.dragon_shared." + name; }
    }

    private Phase phase = Phase.NONE;
    private int lastTick = Integer.MIN_VALUE, generation, started;
    private double previousY, highY;

    void update(EntityDragonBase dragon, int nextGeneration, boolean eligible) {
        int tick = dragon.tickCount;
        double y = dragon.getY();
        if (!eligible) {
            reset(tick, y, nextGeneration);
            return;
        }
        if (tick == lastTick) return;
        int elapsed = tick - lastTick;
        double changeY = y - previousY;
        if (lastTick == Integer.MIN_VALUE || elapsed < 0 || elapsed > 5 || generation != nextGeneration
                || Math.abs(changeY) > 4.1 * elapsed) {
            reset(tick, y, nextGeneration);
            return;
        }
        lastTick = tick;
        previousY = y;
        boolean descending = phase == Phase.ENTER || phase == Phase.FALL || phase == Phase.BRACE;
        boolean awaitingContact = descending || phase == Phase.NONE && highY - y >= MIN_DROP;
        // The server ground flag can arrive before the client has finished interpolating down.
        if (dragon.onGround() && (!awaitingContact || hasSupportWithin(dragon, .06))) {
            if (awaitingContact) {
                start(Phase.LAND, tick);
            } else if (phase == Phase.LAND && tick - started >= LAND_TICKS) {
                start(Phase.RECOVER, started + LAND_TICKS);
            } else if (phase == Phase.RECOVER && tick - started >= RECOVER_TICKS) {
                phase = Phase.NONE;
            }
            highY = y;
            return;
        }
        if (phase == Phase.LAND || phase == Phase.RECOVER || changeY > .05) {
            phase = Phase.NONE;
            highY = y;
        }
        highY = Math.max(highY, y);
        if (phase == Phase.NONE && highY - y >= MIN_DROP && changeY < 0) start(Phase.ENTER, tick);
        if (phase == Phase.ENTER && tick - started >= ENTER_TICKS) start(Phase.FALL, started + ENTER_TICKS);
        if ((phase == Phase.ENTER || phase == Phase.FALL) && changeY < 0
                && nearGround(dragon, Math.max(-changeY / elapsed, -dragon.getDeltaMovement().y))) {
            start(Phase.BRACE, tick);
        }
    }

    private static boolean nearGround(EntityDragonBase dragon, double speed) {
        // Approximate the remaining drop over the seven brace ticks, with a bounded scan.
        // Collision shapes account for slabs and other partial blocks without loading chunks.
        return hasSupportWithin(dragon, Math.min(5, BRACE_TICKS * speed + 1.6));
    }

    private static boolean hasSupportWithin(EntityDragonBase dragon, double distance) {
        var bounds = dragon.getBoundingBox();
        return Shapes.collide(Direction.Axis.Y, bounds,
                dragon.level().getBlockCollisions(dragon, bounds.expandTowards(0, -distance, 0)), -distance) > -distance;
    }

    private void start(Phase next, int tick) {
        phase = next;
        started = tick;
    }

    private void reset(int tick, double y, int nextGeneration) {
        phase = Phase.NONE;
        lastTick = tick;
        previousY = highY = y;
        generation = nextGeneration;
    }

    Phase phase() { return phase; }

    double age(float partial) { return lastTick - started + partial; }
}
