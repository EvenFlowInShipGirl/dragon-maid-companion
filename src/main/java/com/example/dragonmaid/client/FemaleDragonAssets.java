package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/** Shared rig profiles for both sexes; the class name is retained for existing adapters. */
enum FemaleDragonAssets {
    ICE("geo/dragon_female.sleep.geo.json", "ice", new String[]{
            "ice_dragon_female_blue_3_128.png", "ice_dragon_female_white_3_128.png",
            "ice_dragon_female_sapphire_3_128.png", "ice_dragon_female_siliver_3_128.png"}),
    FIRE("geo/dragon_fire_female.geo.json", "fire", new String[]{
            "fire_dragon_female_red_3_128.png", "fire_dragon_female_green_3_128.layers.png",
            "fire_dragon_female_bronze_3_128.layers.png", "fire_dragon_female_gray_3_128.layers.png"}),
    LIGHTNING("geo/dragon_lightning_female.geo.json", "lightning", new String[]{
            "lightning_dragon_female_electric_3_128.layers.png", "lightning_dragon_female_amethyst_3_128.png",
            "lightning_dragon_female_copper_3_128.layers.png", "lightning_dragon_female_black_3_128.layers.png"}),
    ICE_MALE("ice", new String[]{"blue", "white", "sapphire", "siliver"}),
    FIRE_MALE("fire", new String[]{"red", "green", "bronze", "gray"}),
    LIGHTNING_MALE("lightning", new String[]{"electric", "amethyst", "copper", "black"});

    final ResourceLocation model, sitResource, sleepResource, lifeResource, breathResource;
    final String sitPrefix, sleepPrefix, breathPrefix, species;
    final boolean male;
    private final ResourceLocation[][] textures, frostyTextures;
    private final ResourceLocation[] models;
    FemaleDragonAssets(String model, String species, String[] textures) {
        this(model, species, textures, false);
    }
    FemaleDragonAssets(String species, String[] colors) {
        this("geo/dragon_" + species + "_male.geo.json", species,
                java.util.Arrays.stream(colors).map(color -> species + "_dragon_male_" + color + "_3_128.png").toArray(String[]::new), true);
    }
    FemaleDragonAssets(String model, String species, String[] textures, boolean male) {
        this.male = male;
        this.species = species;
        String sex = male ? "male" : "female";
        this.model = asset(model);
        models = new ResourceLocation[]{this.model, asset("geo/dragon_" + species + "_" + sex + "_stage4.geo.json"),
                asset("geo/dragon_" + species + "_" + sex + "_stage5.geo.json")};
        sitPrefix = "animation.dragon_" + species + "_" + sex;
        sitResource = asset("animations/sit/" + species + "/" + sex + "/dragon_" + species + "_" + sex + ".sit.animation.json");
        lifeResource = asset("animations/life/" + species + "/" + sex + "/dragon_" + species + "_" + sex + ".life.animation.json");
        breathPrefix = "animation.dragon_lightning_female";
        breathResource = species.equals("lightning")
                ? asset("animations/breath/lightning/female/dragon_lightning_female.breath.animation.json") : null;
        String sleepSpecies = male || species.equals("lightning") ? species : "fire_ice";
        sleepPrefix = "animation.dragon_" + sleepSpecies + "_" + sex;
        sleepResource = asset("animations/sleep/" + sleepSpecies + "/" + sex + "/dragon_" + sleepSpecies + "_" + sex + ".sleep.animation.json");
        this.textures = stagePalettes(textures, "");
        this.frostyTextures = stagePalettes(textures, "frosty_");
    }

    private static ResourceLocation[][] stagePalettes(String[] names, String prefix) {
        var palettes = new ResourceLocation[3][names.length];
        for (int stage = 3; stage <= 5; stage++) {
            String stageSuffix = "_" + stage + "_128";
            var palette = palettes[stageIndex(stage)];
            for (int variant = 0; variant < names.length; variant++) {
                palette[variant] = asset("textures/entity/" + prefix + names[variant].replace("_3_128", stageSuffix));
            }
        }
        return palettes;
    }

    static int stageIndex(int stage) { return Math.max(0, Math.min(2, stage - 3)); }
    ResourceLocation model(int stage) { return models[stageIndex(stage)]; }
    ResourceLocation texture(int stage, int variant) {
        var palette = textures[stageIndex(stage)];
        return palette[variant >= 0 && variant < palette.length ? variant : 0];
    }
    ResourceLocation frostyTexture(int stage, int variant) {
        var palette = frostyTextures[stageIndex(stage)];
        return palette[variant >= 0 && variant < palette.length ? variant : 0];
    }
    ResourceLocation texture(int variant) { return texture(3, variant); }
    boolean kneelingSleep() { return this == LIGHTNING; }
    String seatedSleepEnter() { return kneelingSleep() ? sleepPrefix + ".sleep_enter" : sitPrefix + ".sit_sleep_enter"; }
    String seatedSleepExit() { return kneelingSleep() ? sleepPrefix + ".sleep_exit" : sitPrefix + ".sleep_sit_exit"; }
    EntityType<?> entityType() {
        return switch (species) {
            case "ice" -> IafEntityRegistry.ICE_DRAGON.get();
            case "fire" -> IafEntityRegistry.FIRE_DRAGON.get();
            default -> IafEntityRegistry.LIGHTNING_DRAGON.get();
        };
    }
    static FemaleDragonAssets of(com.github.alexthe666.iceandfire.entity.EntityDragonBase dragon) {
        if (dragon instanceof com.github.alexthe666.iceandfire.entity.EntityIceDragon) return dragon.isMale() ? ICE_MALE : ICE;
        if (dragon instanceof com.github.alexthe666.iceandfire.entity.EntityFireDragon) return dragon.isMale() ? FIRE_MALE : FIRE;
        return dragon.isMale() ? LIGHTNING_MALE : LIGHTNING;
    }
    private static ResourceLocation asset(String path) { return new ResourceLocation(DragonMaid.MODID, path); }
}
