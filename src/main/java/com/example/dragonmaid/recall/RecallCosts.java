package com.example.dragonmaid.recall;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Deterministic distance quote, independent of the GUI and entity load state. */
public final class RecallCosts {
    private RecallCosts() {}

    public static int quote(ServerLevel destination, BlockPos altar, ResourceKey<Level> sourceDimension,
                            BlockPos source) {
        if (!destination.dimension().equals(sourceDimension)) {
            int highestSameDimension = Math.max(RecallConfig.NEAR_COST.get(),
                    Math.max(RecallConfig.FAR_COST.get(), RecallConfig.REMOTE_COST.get()));
            // Configured values are bounded to one million, so adding one cannot overflow.
            return Math.max(RecallConfig.CROSS_DIMENSION_COST.get(), highestSameDimension + 1);
        }
        double distanceSquared = altar.distSqr(source);
        int free = RecallConfig.FREE_DISTANCE.get();
        int near = Math.max(free, RecallConfig.NEAR_DISTANCE.get());
        int far = Math.max(near, RecallConfig.FAR_DISTANCE.get());
        if (distanceSquared <= (double) free * free) return 0;
        if (distanceSquared <= (double) near * near) return RecallConfig.NEAR_COST.get();
        if (distanceSquared <= (double) far * far) return RecallConfig.FAR_COST.get();
        return RecallConfig.REMOTE_COST.get();
    }

    public static boolean isFree(ServerPlayer player) {
        return player.getAbilities().instabuild && RecallConfig.CREATIVE_FREE.get();
    }

    /** totalExperience also counts spent XP in some vanilla operations; calculate the usable balance. */
    public static long availablePoints(ServerPlayer player) {
        return availablePoints((Player) player);
    }

    public static long availablePoints(Player player) {
        long level = Math.max(0, player.experienceLevel);
        long base = level <= 16 ? level * level + 6 * level
                : level <= 31 ? (5 * level * level - 81 * level + 720) / 2
                : (9 * level * level - 325 * level + 4440) / 2;
        return Math.max(0, base + Math.round(player.experienceProgress * player.getXpNeededForNextLevel()));
    }
}
