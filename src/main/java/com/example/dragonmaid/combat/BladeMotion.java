package com.example.dragonmaid.combat;

import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;

public final class BladeMotion {
    private static final int TIME_MASK = (1 << 21) - 1;
    public static final int LONG_GUARD = 7, LONG_IMPACT = 8, LONG_RIPOSTE = 9, LONG_EXIT = 10;
    private static final int LONGSWORD_ENTER_TICKS = 5;
    public static final int RIPOSTE_TICKS = 11;
    public static final int KATANA_CHARGE = 11, KATANA_RELEASE = 12, KATANA_CANCEL = 13;
    static final int KATANA_WINDUP = 5, KATANA_HIT = 5, KATANA_RELEASE_TICKS = 18, KATANA_FINISH = 31;

    public record Frame(String clip, double ticks, boolean loop) {}

    private BladeMotion() {}

    public static void begin(EntityDragonBase dragon, int action) {
        DragonForms.state(dragon).dragonmaid$setBladeMotion(action, (int) dragon.level().getGameTime() & TIME_MASK);
    }

    public static boolean isGuard(EntityDragonBase dragon) {
        int action = DragonForms.state(dragon).dragonmaid$getAction();
        return action >= LONG_GUARD && action <= LONG_RIPOSTE;
    }

    public static Frame frame(EntityDragonBase dragon, float partialTick) {
        var state = DragonForms.state(dragon);
        int action = state.dragonmaid$getAction();
        if (action < LONG_GUARD || action > KATANA_CANCEL) return null;
        double t = age(dragon) + partialTick;
        return switch (action) {
            case LONG_GUARD -> t < LONGSWORD_ENTER_TICKS ? once("longsword_enter", t) : loop("longsword_hold", t - LONGSWORD_ENTER_TICKS);
            case LONG_IMPACT -> t < 6 ? once("longsword_impact", t) : loop("longsword_hold", t - 6);
            case LONG_RIPOSTE -> t < RIPOSTE_TICKS ? once("longsword_riposte", t) : loop("longsword_hold", t - RIPOSTE_TICKS);
            case LONG_EXIT -> t < 7 ? once("longsword_exit", t) : null;
            case KATANA_CHARGE -> t < KATANA_WINDUP
                    ? once("katana_charge", KatanaCharge.FULL_TICKS - KATANA_WINDUP + t)
                    : loop("katana_ready", t - KATANA_WINDUP);
            case KATANA_RELEASE -> t < KATANA_RELEASE_TICKS ? once("katana_release", t)
                    : t < KATANA_FINISH ? once("katana_recover", t - KATANA_RELEASE_TICKS) : null;
            case KATANA_CANCEL -> t < 9 ? once("katana_cancel", t) : null;
            default -> null;
        };
    }

    public static int age(EntityDragonBase dragon) {
        var state = DragonForms.state(dragon);
        int elapsed = ((int) dragon.level().getGameTime() - state.dragonmaid$getMeleeMotion()) & TIME_MASK;
        return elapsed > TIME_MASK / 2 ? 0 : elapsed;
    }

    private static Frame once(String clip, double t) { return new Frame("animation.dragon_special." + clip, t, false); }
    private static Frame loop(String clip, double t) { return new Frame("animation.dragon_special." + clip, t, true); }
}
