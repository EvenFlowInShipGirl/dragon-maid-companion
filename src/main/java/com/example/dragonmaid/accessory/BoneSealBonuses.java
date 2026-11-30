package com.example.dragonmaid.accessory;

import com.example.dragonmaid.DragonMaidConfig;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeConfigSpec;

/** Item data stores one integer percentage per effect, regardless of its source skull. */
public record BoneSealBonuses(Map<Stat, Integer> values) {
    private static final String TAG = "DragonMaidBoneSeal";
    public static final BoneSealBonuses EMPTY = new BoneSealBonuses(Map.of());

    public enum Stat {
        FIRE_RESISTANCE("fire_resistance", 50), ICE_RESISTANCE("ice_resistance", 50),
        LIGHTNING_RESISTANCE("lightning_resistance", 50),
        AGAINST_FIRE("against_fire", 50), AGAINST_ICE("against_ice", 50),
        FIRE_BREATH("fire_breath", 50), ICE_BREATH("ice_breath", 50), LIGHTNING_BREATH("lightning_breath", 50),
        MELEE("melee", 25), DAMAGE_REDUCTION("damage_reduction", 25), BREATH_RECOVERY("breath_recovery", 25);

        public final String key;
        private final int defaultCap;

        Stat(String key, int defaultCap) {
            this.key = key;
            this.defaultCap = defaultCap;
        }

        public int cap() {
            return DragonMaidConfig.SPEC.isLoaded() ? CAPS.get(this).get() : defaultCap;
        }
    }

    private static final Stat[] STATS = Stat.values();
    private static final Map<Stat, ForgeConfigSpec.IntValue> CAPS = new EnumMap<>(Stat.class);

    public static void defineConfig(ForgeConfigSpec.Builder builder) {
        builder.translation("config.dragonmaid.category.boneSealCaps").push("boneSealCaps");
        for (Stat stat : STATS) {
            CAPS.put(stat, builder.comment("Maximum bonus in percent. Zero disables this attribute.")
                    .translation("config.dragonmaid.boneSealCaps." + stat.key).worldRestart()
                    .defineInRange(stat.key, stat.defaultCap, 0, 100));
        }
        builder.pop();
    }

    public enum Skull {
        FIRE(Map.of(Stat.FIRE_RESISTANCE, 2, Stat.AGAINST_ICE, 2, Stat.FIRE_BREATH, 2, Stat.MELEE, 1)),
        ICE(Map.of(Stat.ICE_RESISTANCE, 2, Stat.AGAINST_FIRE, 2, Stat.ICE_BREATH, 2, Stat.DAMAGE_REDUCTION, 1)),
        LIGHTNING(Map.of(Stat.LIGHTNING_RESISTANCE, 2, Stat.AGAINST_FIRE, 1, Stat.AGAINST_ICE, 1,
                Stat.LIGHTNING_BREATH, 2, Stat.BREATH_RECOVERY, 1));

        private final Map<Stat, Integer> perStage;
        Skull(Map<Stat, Integer> perStage) { this.perStage = perStage; }
    }

    public BoneSealBonuses {
        values = Map.copyOf(values);
    }

    public static BoneSealBonuses read(ItemStack stack) {
        CompoundTag data = storedBonuses(stack);
        if (data == null) return EMPTY;
        var stats = new EnumMap<Stat, Integer>(Stat.class);
        for (Stat stat : STATS) {
            int amount = Math.min(data.getInt(stat.key), stat.cap());
            if (amount > 0) stats.put(stat, amount);
        }
        return stats.isEmpty() ? EMPTY : new BoneSealBonuses(stats);
    }

    /** Each capped attribute contributes equally to the three appearance bands. */
    public static int appearanceStage(ItemStack stack) {
        CompoundTag data = storedBonuses(stack);
        if (data == null) return 1;
        double progress = 0;
        int enabled = 0;
        for (Stat stat : STATS) {
            int cap = stat.cap();
            if (cap == 0) continue;
            progress += Mth.clamp(data.getInt(stat.key), 0, cap) / (double) cap;
            enabled++;
        }
        if (enabled == 0) return 1;
        // Avoid rounding down at an exact third due to floating-point summation.
        int thirds = (int) (3 * progress / enabled + 1.0E-9);
        return 1 + Math.min(2, thirds);
    }

    private static CompoundTag storedBonuses(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(TAG, Tag.TAG_COMPOUND) ? tag.getCompound(TAG) : null;
    }

    public static int percent(ItemStack stack, Stat stat) {
        CompoundTag data = storedBonuses(stack);
        return data == null ? 0 : Mth.clamp(data.getInt(stat.key), 0, stat.cap());
    }

    public int percent(Stat stat) { return values.getOrDefault(stat, 0); }

    public double fraction(Stat stat) { return percent(stat) / 100.0; }

    public boolean canUpgrade(Skull skull) {
        return skull.perStage.keySet().stream().anyMatch(stat -> percent(stat) < stat.cap());
    }

    /** The caller works on the anvil result copy only. */
    public void applyUpgrade(ItemStack result, Skull skull, int stage) {
        CompoundTag data = result.getOrCreateTag().getCompound(TAG).copy();
        skull.perStage.forEach((stat, rate) -> {
            int amount = percent(stat);
            int cap = stat.cap();
            // A lower config cap must not erase existing upgrades while another stat is being improved.
            if (amount < cap) data.putInt(stat.key, Math.min(cap, amount + rate * stage));
        });
        result.getOrCreateTag().put(TAG, data);
    }
}
