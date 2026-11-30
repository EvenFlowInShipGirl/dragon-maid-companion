package com.example.dragonmaid.combat;

import java.util.Locale;

/** The two implemented humanoid melee styles. */
public enum HumanoidMeleeMode {
    ANIMATED, LEGACY;

    public String translationKey() {
        return "config.dragonmaid.humanoidMeleeMode." + name().toLowerCase(Locale.ROOT);
    }

    public static HumanoidMeleeMode[] selectableValues(boolean epicFightLoaded) {
        return values();
    }
}
