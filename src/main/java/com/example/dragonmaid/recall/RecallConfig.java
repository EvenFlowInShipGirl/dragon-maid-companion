package com.example.dragonmaid.recall;

import net.minecraftforge.common.ForgeConfigSpec;

/** Server policy; prices are raw experience points, not experience levels. */
public final class RecallConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue FREE_DISTANCE;
    public static final ForgeConfigSpec.IntValue NEAR_DISTANCE;
    public static final ForgeConfigSpec.IntValue FAR_DISTANCE;
    public static final ForgeConfigSpec.IntValue NEAR_COST;
    public static final ForgeConfigSpec.IntValue FAR_COST;
    public static final ForgeConfigSpec.IntValue REMOTE_COST;
    public static final ForgeConfigSpec.IntValue CROSS_DIMENSION_COST;
    public static final ForgeConfigSpec.IntValue LOAD_TIMEOUT_TICKS;
    public static final ForgeConfigSpec.IntValue SEARCH_RADIUS;
    public static final ForgeConfigSpec.BooleanValue CREATIVE_FREE;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("dragonRecall");
        FREE_DISTANCE = builder.comment("Same-dimension free radius in blocks.")
                .translation("config.dragonmaid.dragonRecall.freeDistance").defineInRange("freeDistance", 128, 0, 30000000);
        NEAR_DISTANCE = builder.comment("Maximum distance in blocks for the same-dimension near-price tier.")
                .translation("config.dragonmaid.dragonRecall.nearDistance").defineInRange("nearDistance", 1024, 0, 30000000);
        FAR_DISTANCE = builder.comment("Maximum distance in blocks for the same-dimension far-price tier.")
                .translation("config.dragonmaid.dragonRecall.farDistance").defineInRange("farDistance", 4096, 0, 30000000);
        NEAR_COST = builder.comment("Experience points charged for near recall.")
                .translation("config.dragonmaid.dragonRecall.nearExperiencePoints").defineInRange("nearExperiencePoints", 20, 0, 1000000);
        FAR_COST = builder.comment("Experience points charged for far recall.")
                .translation("config.dragonmaid.dragonRecall.farExperiencePoints").defineInRange("farExperiencePoints", 50, 0, 1000000);
        REMOTE_COST = builder.comment("Experience points charged for recall beyond the far-distance limit in the same dimension.")
                .translation("config.dragonmaid.dragonRecall.remoteExperiencePoints").defineInRange("remoteExperiencePoints", 100, 0, 1000000);
        CROSS_DIMENSION_COST = builder.comment("Cross-dimension cost is at least one experience point above the highest same-dimension cost.")
                .translation("config.dragonmaid.dragonRecall.crossDimensionExperiencePoints").defineInRange("crossDimensionExperiencePoints", 150, 0, 1000000);
        CREATIVE_FREE = builder.translation("config.dragonmaid.dragonRecall.creativeFree").define("creativeFree", true);
        LOAD_TIMEOUT_TICKS = builder.comment("Temporary source chunk loading deadline. No permanently forced chunks.")
                .translation("config.dragonmaid.dragonRecall.loadTimeoutTicks").defineInRange("loadTimeoutTicks", 200, 20, 1200);
        SEARCH_RADIUS = builder.comment("Maximum landing search radius around the altar; only already loaded destination chunks are searched.")
                .translation("config.dragonmaid.dragonRecall.landingSearchRadius").defineInRange("landingSearchRadius", 24, 8, 48);
        builder.pop();
        SPEC = builder.build();
    }

    private RecallConfig() {}
}
