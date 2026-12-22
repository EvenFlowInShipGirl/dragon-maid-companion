package com.example.dragonmaid.appearance;

/** Stable keys shared by the appearance catalog and existing saves. */
public final class WardrobeRules {
    public static final int VERSION = 2;
    private static final String[] SPECIES = {"fire", "ice", "lightning"};
    // "siliver" is the existing ice variant's asset identifier.
    private static final String[][] COLORS = {
            {"red", "green", "bronze", "gray"},
            {"blue", "white", "sapphire", "siliver"},
            {"electric", "amethyst", "copper", "black"}
    };

    private WardrobeRules() {}

    public static String key(int species, boolean male, int stage, int color) {
        return SPECIES[species] + (male ? "_male_" : "_female_") + Math.max(3, Math.min(5, stage))
                + "_" + COLORS[species][color < 0 || color > 3 ? 0 : color];
    }

    /** Only unversioned outfits without an explicit lower layer were full sets. */
    public static String legacyLegs(String outfit) {
        switch (outfit) {
            case "dragonmaid:outfit_miya": return "dragonmaid:legs_miya";
            case "dragonmaid:outfit_trial": return "dragonmaid:legs_trial";
            case "dragonmaid:outfit_tongxing": return "dragonmaid:legs_tongxing";
            default: return "";
        }
    }
}
