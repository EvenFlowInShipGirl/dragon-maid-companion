package com.example.dragonmaid.appearance;

import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

/** Only the seven stable choices travel with a companion. Palettes and geometry stay local. */
public record Appearance(Map<Slot,String> parts) {
    public enum Slot {
        HAIR, FACE, OUTFIT, WING, CHEST, LEGS, TAIL;
        public String key() { return name().toLowerCase(Locale.ROOT); }
    }
    public static final Appearance DEFAULT = new Appearance(Map.of());
    public record Target(String base, String outfit, String legs, String hornModel, String horn) {}
    public record Variant(String texture, String mask, String model, int caps, boolean isolate,
                          String membrane, String rest, String prefix, String sleep, String pattern, String sheetLabel) {}
    public record Style(String slot, String author, Map<String,Variant> variants, String ear, String horn,
                        Set<String> sameAsDefault, String label) {
        // Only fill missing stages of the same species, sex and color. Dedicated artwork wins.
        private void fillStages(Set<String> targets) {
            for (String key : targets) {
                if (variants.containsKey(key) || (sameAsDefault!=null && sameAsDefault.contains(key))) continue;
                Variant adult = variants.get(adultKey(key));
                if (adult != null) variants.put(key, adult);
            }
        }
        private static String adultKey(String key) {
            return key.replace("_3_", "_5_").replace("_4_", "_5_");
        }
        public boolean inherited(String key) {
            String adult = adultKey(key);
            return !adult.equals(key) && variants.get(key) != null && variants.get(key) == variants.get(adult);
        }
    }
    private record Catalog(Map<String,Target> targets, Map<String,Style> styles) {}
    private static final Catalog CATALOG = loadCatalog();

    public Appearance { parts = Map.copyOf(parts); }

    private static Catalog loadCatalog() {
        try (var stream = Appearance.class.getResourceAsStream("/data/dragonmaid/wardrobe/catalog.json")) {
            if (stream == null) throw new IllegalStateException("Missing wardrobe catalog");
            var data = new Gson().fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), Catalog.class);
            data.styles.forEach((id,style) -> {
                if (!validId(id) || !data.targets.keySet().containsAll(style.variants.keySet()))
                    throw new IllegalArgumentException("Invalid wardrobe entry " + id);
                style.fillStages(data.targets.keySet());
            });
            // Keep the original fan IDs (and their order) intact. Shape choices use the same seven slots.
            try (var parts = Appearance.class.getResourceAsStream("/data/dragonmaid/wardrobe/parts.json")) {
                if (parts == null) throw new IllegalStateException("Missing wardrobe parts");
                var shapes = new Gson().fromJson(new InputStreamReader(parts, StandardCharsets.UTF_8), Catalog.class);
                shapes.styles.forEach((id,style) -> {
                    if (!validId(id) || data.styles.containsKey(id) || !Set.of("wing","chest").contains(style.slot))
                        throw new IllegalArgumentException("Invalid wardrobe part " + id);
                    for (String key : style.variants.keySet()) {
                        String palette = style.slot.equals("wing") ? key.replace("_male_", "_female_") : key;
                        if (!data.targets.containsKey(palette)) throw new IllegalArgumentException(key);
                    }
                });
                data.styles.putAll(shapes.styles);
            } catch (Exception e) {
                org.slf4j.LoggerFactory.getLogger("DragonMaid").error("Cannot load additional wardrobe parts",e);
            }
            return data;
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger("DragonMaid").error("Using default appearances",e);
            return new Catalog(Map.of(),Map.of());
        }
    }
    public static Target target(String key) { return CATALOG.targets.get(key); }
    public static Style style(String id) { return id == null ? null : CATALOG.styles.get(id); }
    public static Variant variant(String id, String key) {
        Style style = style(id);
        return style == null ? null : style.variants.get(key);
    }
    public static int species(EntityDragonBase dragon) {
        return dragon instanceof EntityFireDragon ? 0 : dragon instanceof EntityIceDragon ? 1 : 2;
    }
    public static String key(EntityDragonBase d) {
        return key(species(d), d.isMale(), d.getDragonStage(), d.getVariant());
    }
    public static String key(int species, boolean male, int stage, int color) {
        return WardrobeRules.key(species, male, stage, color);
    }
    public static List<String> options(Slot slot, String key) {
        List<String> result = new ArrayList<>();
        result.add("");
        CATALOG.styles.forEach((id,style) -> {
            if (style.slot.equals(slot.key()) && style.variants.containsKey(key)) result.add(id);
        });
        return result;
    }
    public static Appearance of(EntityDragonBase dragon) { return DragonForms.state(dragon).dragonmaid$getAppearance(); }
    public static void set(EntityDragonBase dragon, Appearance look) {
        DragonForms.state(dragon).dragonmaid$setAppearance(look);
    }
    /** Only called by the two native egg hatching methods after gender and variant are assigned. */
    public static void hatch(EntityDragonBase dragon) {
        if (!dragon.level().isClientSide) set(dragon, random(key(dragon), dragon.getRandom()));
    }
    public static Appearance random(String key, RandomSource rng) {
        var result = DEFAULT;
        for (Slot slot : Slot.values()) {
            var options = options(slot,key);
            if (options.size() > 1) result = result.with(slot, options.get(rng.nextInt(options.size())));
        }
        return result;
    }
    public String id(Slot slot) { return parts.getOrDefault(slot, ""); }
    public Appearance with(Slot slot,String id) {
        var updated = new EnumMap<Slot,String>(Slot.class);
        updated.putAll(parts);
        if (id.isEmpty()) updated.remove(slot);
        else updated.put(slot,id);
        return new Appearance(updated);
    }
    public Appearance resolved(String key) {
        var result = this;
        for (var part : parts.entrySet()) {
            Style s = style(part.getValue());
            if (s == null || !s.slot.equals(part.getKey().key()) || !s.variants.containsKey(key))
                result = result.with(part.getKey(),"");
        }
        return result;
    }
    public boolean permittedChange(Appearance old, String key) {
        if (resolved(key).equals(old.resolved(key))) return false;
        for (var part : parts.entrySet()) {
            if (!part.getValue().equals(old.id(part.getKey())) && !options(part.getKey(),key).contains(part.getValue()))
                return false;
        }
        return true;
    }
    private static boolean validId(String id) {
        return !id.isEmpty() && id.length() <= 100 && ResourceLocation.tryParse(id) != null;
    }
    public void save(CompoundTag root) {
        if (parts.isEmpty()) { root.remove("Appearance"); return; }
        var tag = new CompoundTag();
        // An absent lower layer now means the player chose the default, even with a custom top.
        tag.putInt("WardrobeVersion", WardrobeRules.VERSION);
        parts.forEach((slot,id) -> tag.putString(slot.key(),id));
        root.put("Appearance",tag);
    }
    public static Appearance load(CompoundTag root) {
        var tag = root.getCompound("Appearance");
        var result = DEFAULT;
        for (Slot slot : Slot.values()) {
            String id = tag.getString(slot.key());
            if (validId(id)) result = result.with(slot,id);
        }
        // Only old saved outfits were full sets. Keep the raw choice across growth stages.
        if (!tag.contains("WardrobeVersion") && !tag.contains(Slot.LEGS.key())) {
            String legs = WardrobeRules.legacyLegs(result.id(Slot.OUTFIT));
            if (!legs.isEmpty()) result = result.with(Slot.LEGS, legs);
        }
        return result;
    }
    public void write(FriendlyByteBuf b) {
        for (Slot slot : Slot.values()) b.writeUtf(id(slot),100);
    }
    public static Appearance read(FriendlyByteBuf b) {
        var result = DEFAULT;
        for (Slot slot : Slot.values()) {
            String id = b.readUtf(100);
            if (!id.isEmpty()) result = result.with(slot,id);
        }
        return result;
    }
}
