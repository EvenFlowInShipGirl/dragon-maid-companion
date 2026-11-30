package com.example.dragonmaid.client;

import com.github.alexthe666.iceandfire.item.ItemDragonArmor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Existing female chestplate appearances; geometry and per-face UVs come from art. */
enum FemaleChestplateMaterial {
    IRON("minecraft", "textures/models/armor/iron_layer_1.png", 32, 1, 1, 1),
    GOLD("minecraft", "textures/models/armor/gold_layer_1.png", 32, 1, 1, 1),
    DIAMOND("minecraft", "textures/models/armor/diamond_layer_1.png", 32, 1, 1, 1),
    SILVER("iceandfire", "textures/models/armor/armor_silver_metal_layer_1.png", 64, 1, 1, 1),
    COPPER("iceandfire", "textures/models/armor/armor_copper_metal_layer_1.png", 64, 1, 1, 1),
    FIRE("minecraft", "textures/models/armor/netherite_layer_1.png", 32, 1, .55F, .4F),
    ICE("minecraft", "textures/models/armor/netherite_layer_1.png", 32, .55F, .8F, 1),
    LIGHTNING("minecraft", "textures/models/armor/netherite_layer_1.png", 32, 1, .6F, 1);

    final ResourceLocation texture;
    final int textureWidth = 64;
    final int textureHeight;
    final float red, green, blue;

    FemaleChestplateMaterial(String namespace, String path, int height, float red, float green, float blue) {
        texture = new ResourceLocation(namespace, path);
        textureHeight = height;
        this.red = red;
        this.green = green;
        this.blue = blue;
    }

    static FemaleChestplateMaterial of(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof ItemDragonArmor armor)) return null;
        return ofType(armor.type);
    }

    static FemaleChestplateMaterial ofType(ItemDragonArmor.DragonArmorType type) {
        return switch (type) {
            case IRON -> IRON;
            case GOLD -> GOLD;
            case DIAMOND -> DIAMOND;
            case SILVER -> SILVER;
            case COPPER -> COPPER;
            case FIRE -> FIRE;
            case ICE -> ICE;
            case LIGHTNING -> LIGHTNING;
        };
    }

    // Normalize actual art-supplied pixel UVs, never resize the source texture.
    float normalizeU(float pixels) { return pixels / textureWidth; }
    float normalizeV(float pixels) { return pixels / textureHeight; }
    String uvProfile() { return textureHeight == 64 ? "iaf_metal_64x64" : "minecraft_64x32"; }
}
