package com.example.dragonmaid.client;

import com.example.dragonmaid.combat.CombatLists;
import com.example.dragonmaid.combat.CombatLists.Rule;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/** Build from registry metadata only. Never construct preview entities or run modded spawn code. */
final class CombatCatalog {
    enum Group { ALL, MONSTERS, ANIMALS, WATER, NPC, OTHER }
    record Entry(ResourceLocation id, String name, String mod, Group group, String keys) {}
    private static Language loadedLanguage;
    private static List<Entry> index;
    private final List<Entry> entries;
    final List<String> mods;

    CombatCatalog(CombatLists lists) {
        if (loadedLanguage != Language.getInstance()) {
            var resources = Minecraft.getInstance().getResourceManager();
            String lang = Minecraft.getInstance().getLanguageManager().getSelected();
            Language en = lang.equals("en_us") ? Language.getInstance() : ClientLanguage.loadFrom(resources, List.of("en_us"), false);
            Language zh = lang.equals("zh_cn") ? Language.getInstance() : ClientLanguage.loadFrom(resources, List.of("zh_cn"), false);
            List<Entry> all = new ArrayList<>();
            for (var type : ForgeRegistries.ENTITY_TYPES) {
                if (!CombatLists.selectable(type)) continue;
                var id = ForgeRegistries.ENTITY_TYPES.getKey(type);
                if (id == null) continue;
                String key = type.getDescriptionId();
                String name = type.getDescription().getString();
                String mod = modName(id.getNamespace());
                String keys = String.join("\n", name, en.getOrDefault(key, ""), zh.getOrDefault(key, ""), id.toString(), mod);
                all.add(new Entry(id, name, mod, group(type), keys.toLowerCase(Locale.ROOT)));
            }
            all.sort(Comparator.comparing(e -> e.id().toString()));
            index = List.copyOf(all);
            loadedLanguage = Language.getInstance();
        }
        entries = new ArrayList<>(index);
        mods = index.stream().map(e -> e.id.getNamespace()).distinct()
                .sorted(Comparator.comparing(CombatCatalog::modName, String.CASE_INSENSITIVE_ORDER)).toList();
        for (var id : lists.entries().keySet()) {
            if (!ForgeRegistries.ENTITY_TYPES.containsKey(id))
                entries.add(new Entry(id, id.getPath(), id.getNamespace(), Group.OTHER, id.toString()));
        }
    }

    static String modName(String namespace) {
        return ModList.get().getModContainerById(namespace).map(c -> c.getModInfo().getDisplayName()).orElse(namespace);
    }

    private static Group group(EntityType<?> type) {
        if (type == EntityType.VILLAGER || type == EntityType.WANDERING_TRADER || type.getCategory() != MobCategory.MONSTER
                && (type.getDescriptionId().contains("villager") || type.getDescriptionId().endsWith(".npc")))
            return Group.NPC;
        return switch (type.getCategory()) {
            case MONSTER -> Group.MONSTERS;
            case CREATURE, AMBIENT -> Group.ANIMALS;
            case WATER_CREATURE, WATER_AMBIENT, UNDERGROUND_WATER_CREATURE, AXOLOTLS -> Group.WATER;
            default -> Group.OTHER;
        };
    }

    List<Entry> search(String value, Group group, String mod, CombatLists lists, Rule tab, boolean adding) {
        String query = value.strip().toLowerCase(Locale.ROOT);
        boolean hash = query.startsWith("#");
        String key = hash ? query.substring(1).strip() : query;
        ResourceLocation id = ResourceLocation.tryParse(key);
        Set<ResourceLocation> members = new HashSet<>();
        if (hash && id != null) {
            var registry = ForgeRegistries.ENTITY_TYPES;
            var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, id);
            var tags = registry.tags();
            if (tags != null && tags.isKnownTagName(tag))
                for (var type : tags.getTag(tag)) members.add(registry.getKey(type));
        }
        boolean exact = id != null && key.contains(":") && ForgeRegistries.ENTITY_TYPES.containsKey(id);
        var rules = lists.entries();
        return entries.stream().filter(e -> {
            if (adding) {
                if (!ForgeRegistries.ENTITY_TYPES.containsKey(e.id) || group != Group.ALL && group != e.group
                        || mod != null && !e.id.getNamespace().equals(mod)) return false;
            } else if (rules.get(e.id) != tab) return false;
            if (exact || !members.isEmpty()) return e.id.equals(id) || members.contains(e.id);
            return e.keys.contains(key);
        }).toList();
    }
}
