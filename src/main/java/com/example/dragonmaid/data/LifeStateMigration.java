package com.example.dragonmaid.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Save migration independent of entity/world initialization, so old corpse handling can be checked offline. */
public final class LifeStateMigration {
    /** Version 6 writes the native NoAI bit instead of the dragon's temporary injury result. */
    public static final int SAVE_VERSION = 6;
    private LifeStateMigration() {}

    public static boolean trackedOnLoad(CompoundTag state, int deathStage) {
        if (state.contains("LifeTracked")) return state.getBoolean("LifeTracked");
        // alpha.13 already recorded human injury/execution; harvested, unmarked corpses remain legacy.
        return state.contains("Executed") && state.getBoolean("Humanoid")
                && (state.getBoolean("Executed") || deathStage == 0);
    }

    public static boolean restoreLegacyInjuryAi(CompoundTag entity, boolean tamed, boolean hasOwner, int deathStage) {
        if (!tamed || !hasOwner || deathStage != 0 || !entity.contains("DragonMaid", Tag.TAG_COMPOUND)
                || !entity.contains("NoAI", Tag.TAG_BYTE) || !entity.getBoolean("NoAI")) return false;
        CompoundTag state = entity.getCompound("DragonMaid");
        if (!state.contains("Version", Tag.TAG_INT)) return false;
        int version = state.getInt("Version");
        // Old tracked saves cannot distinguish deliberate NoAI from the injury bug.
        // Restrict repair to explicit known tracking; never infer it from an old human/corpse pose.
        return version >= 1 && version <= 5
                && state.contains("LifeTracked", Tag.TAG_BYTE) && state.getBoolean("LifeTracked")
                && state.contains("Executed", Tag.TAG_BYTE) && !state.getBoolean("Executed");
    }
}
