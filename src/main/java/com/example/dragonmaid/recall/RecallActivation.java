package com.example.dragonmaid.recall;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Reserved structure policy. The first release needs only the placed altar. */
public final class RecallActivation {
    @FunctionalInterface
    public interface Rule {
        boolean isActive(ServerLevel level, BlockPos altar, ServerPlayer player);
    }

    private static Rule rule = (level, altar, player) -> true;

    private RecallActivation() {}

    public static boolean isActive(ServerLevel level, BlockPos altar, ServerPlayer player) {
        return rule.isActive(level, altar, player);
    }

    /** Registration hook for a later pedestal/structure feature; call during common setup. */
    public static void setRule(Rule activationRule) {
        rule = java.util.Objects.requireNonNull(activationRule);
    }
}
