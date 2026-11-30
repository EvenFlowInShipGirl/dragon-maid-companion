package com.example.dragonmaid.combat;

import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.util.Mth;

/** The existing action field carries the start tick for clients already tracking the dragon. */
public final class AirTridentThrow {
    public static final int ACTION = 14;
    public static final int RELEASE_TICK = 13;
    public static final int DURATION = 32;
    public static final String CLIP = "animation.dragon_ice.trident.air_throw";
    private static final int CLOCK_MASK = (1 << 21) - 1;

    private AirTridentThrow() {}

    static void begin(EntityDragonBase dragon, long time) {
        DragonForms.state(dragon).dragonmaid$setBladeMotion(ACTION, (int) time & CLOCK_MASK);
    }

    public static boolean playing(EntityDragonBase dragon) {
        return DragonForms.state(dragon).dragonmaid$getAction() == ACTION;
    }

    public static double age(EntityDragonBase dragon, float partial) {
        int elapsed = ((int) dragon.level().getGameTime()
                - DragonForms.state(dragon).dragonmaid$getMeleeMotion()) & CLOCK_MASK;
        return Mth.clamp((elapsed > CLOCK_MASK / 2 ? 0 : elapsed) + partial, 0, DURATION);
    }

    public static float weight(double age) {
        float edge = Mth.clamp((float) Math.min(age, DURATION - age) / 3, 0, 1);
        return edge * edge * (3 - 2 * edge);
    }
}
