package com.example.dragonmaid.accessory;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

public enum LivingSealImprint {
    CYCLOPS("cyclops"),
    TROLL("troll"),
    HYDRA("hydra"),
    COCKATRICE("cockatrice"),
    SEA_SERPENT("seaserpent"),
    HIPPOGRYPH("hippogryph"),
    AMPHITHERE("amphithere"),
    STYMPHALIAN("stymphalian");

    private static final LivingSealImprint[] IMPRINTS = values();
    private static final String DATA = "DragonMaidLivingSeal";
    private final String id;

    LivingSealImprint(String id) {
        this.id = id;
    }

    public String translationKey() {
        return "tooltip.dragonmaid.living_bone_seal." + id;
    }

    public static LivingSealImprint skull(ItemStack item) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item.getItem());
        if (key != null && key.getNamespace().equals("iceandfire")) {
            for (LivingSealImprint imprint : IMPRINTS) {
                if (key.getPath().equals(imprint.id + "_skull")) return imprint;
            }
        }
        return null;
    }

    public static int unlockedMask(ItemStack stack) {
        CompoundTag data = stack.getTagElement(DATA);
        int mask = 0;
        if (data != null) {
            for (LivingSealImprint imprint : IMPRINTS) {
                if (data.getBoolean(imprint.id)) mask |= imprint.bit();
            }
        }
        return mask;
    }

    public int bit() {
        return 1 << ordinal();
    }

    public boolean in(int mask) {
        return (mask & bit()) != 0;
    }

    public boolean unlocked(ItemStack stack) {
        CompoundTag data = stack.getTagElement(DATA);
        return data != null && data.getBoolean(id);
    }

    public boolean unlock(ItemStack stack) {
        if (unlocked(stack)) return false;
        CompoundTag data = stack.getOrCreateTagElement(DATA);
        data.putBoolean(id, true);
        data.remove("Active");
        return true;
    }

    public static int unlockedCount(ItemStack stack) {
        return Integer.bitCount(unlockedMask(stack));
    }

    public static int appearanceStage(ItemStack stack) {
        return Math.min(3, 1 + 3 * unlockedCount(stack) / IMPRINTS.length);
    }
}
