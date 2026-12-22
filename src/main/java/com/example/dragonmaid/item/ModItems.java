package com.example.dragonmaid.item;   // Java包名，表示这个类属于 DragonMaid 模组的物品管理部分

import com.example.dragonmaid.DragonMaid;   // 引入自己的主类，用于获取 MOD ID
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.Tiers;
import net.minecraftforge.eventbus.api.IEventBus;  // Forge事件总线，用于接收注册事件
import net.minecraftforge.registries.DeferredRegister;  // Forge提供的延迟注册工具，用来注册物品
import net.minecraftforge.registries.ForgeRegistries;  // Forge提供的注册表集合，这里用于访问物品注册表
import net.minecraftforge.registries.RegistryObject;  // Forge提供的注册对象引用，代表注册后的物品

public class ModItems {  // 创建一个物品管理类，集中保存本MOD添加的所有物品

    // 保存 Dragon Maid 模组中的所有物品注册列表
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, DragonMaid.MODID);
    public static final RegistryObject<Item> TEST_EXECUTION_BLADE =
            ITEMS.register("test_execution_blade", TestExecutionBladeItem::new);
    public static final RegistryObject<Item> KAISHAKU_BLADE =
            ITEMS.register("kaishaku_blade", KaishakuBladeItem::new);
    public static final RegistryObject<PetrificationRemedyItem> PETRIFICATION_REMEDY =
            ITEMS.register("petrification_remedy", PetrificationRemedyItem::new);
    public static final RegistryObject<TrinityDragonGemItem> TRINITY_DRAGON_GEM =
            ITEMS.register("trinity_dragon_gem", TrinityDragonGemItem::new);
    public static final RegistryObject<ReinforcedDragonHornItem> REINFORCED_DRAGON_HORN =
            ITEMS.register("reinforced_dragon_horn", ReinforcedDragonHornItem::new);
    public static final RegistryObject<DragonMirrorItem> DRAGON_MIRROR =
            ITEMS.register("dragon_mirror", DragonMirrorItem::new);
    public static final RegistryObject<GuardianTagItem> GUARDIAN_TAG =
            ITEMS.register("guardian_tag", GuardianTagItem::new);
    public static final RegistryObject<DragonBreathEmblemItem> DRAGON_BREATH_EMBLEM =
            ITEMS.register("dragon_breath_emblem", DragonBreathEmblemItem::new);
    public static final RegistryObject<SpeciesBreathAccessoryItem> LIGHTNING_DISCHARGE_DEVICE =
            ITEMS.register("lightning_discharge_device", () -> new SpeciesBreathAccessoryItem(
                    SpeciesBreathAccessoryItem.Species.LIGHTNING, "lightning_discharge_device"));
    public static final RegistryObject<SpeciesBreathAccessoryItem> STEAMING_DRINK =
            ITEMS.register("steaming_drink", () -> new SpeciesBreathAccessoryItem(
                    SpeciesBreathAccessoryItem.Species.FIRE, "steaming_drink"));
    public static final RegistryObject<SpeciesBreathAccessoryItem> ICY_DRINK =
            ITEMS.register("icy_drink", () -> new SpeciesBreathAccessoryItem(
                    SpeciesBreathAccessoryItem.Species.ICE, "icy_drink"));
    public static final RegistryObject<UltimateDragonBreathDeviceItem> ULTIMATE_DRAGON_BREATH_DEVICE =
            ITEMS.register("ultimate_dragon_breath_device", UltimateDragonBreathDeviceItem::new);
    public static final RegistryObject<SustainingAccessoryItem> WARDING_EMBLEM =
            ITEMS.register("warding_emblem", () -> new SustainingAccessoryItem(true, false));
    public static final RegistryObject<SustainingAccessoryItem> NATURAL_DRAGON_HEART_NECKLACE =
            ITEMS.register("natural_dragon_heart_necklace", () -> new SustainingAccessoryItem(false, true));
    public static final RegistryObject<SustainingAccessoryItem> DRAGON_HEART_EMBLEM_NECKLACE =
            ITEMS.register("dragon_heart_emblem_necklace", () -> new SustainingAccessoryItem(true, true));
    public static final RegistryObject<ServiceDragonArmorItem.Dyeable> SERVICE_DRAGON_ARMOR_HEAD =
            ITEMS.register("service_dragon_armor_head", () -> new ServiceDragonArmorItem.Dyeable(0));
    public static final RegistryObject<ServiceDragonArmorItem.Dyeable> SERVICE_DRAGON_ARMOR_NECK =
            ITEMS.register("service_dragon_armor_neck", () -> new ServiceDragonArmorItem.Dyeable(1));
    public static final RegistryObject<ServiceDragonArmorItem.Dyeable> SERVICE_DRAGON_ARMOR_BODY =
            ITEMS.register("service_dragon_armor_body", () -> new ServiceDragonArmorItem.Dyeable(2));
    public static final RegistryObject<ServiceDragonArmorItem.Dyeable> SERVICE_DRAGON_ARMOR_TAIL =
            ITEMS.register("service_dragon_armor_tail", () -> new ServiceDragonArmorItem.Dyeable(3));

    public static List<ServiceDragonArmorItem.Dyeable> dyeableServiceArmor() {
        return List.of(SERVICE_DRAGON_ARMOR_HEAD.get(), SERVICE_DRAGON_ARMOR_NECK.get(),
                SERVICE_DRAGON_ARMOR_BODY.get(), SERVICE_DRAGON_ARMOR_TAIL.get());
    }

    private static final List<RegistryObject<ServiceDragonArmorItem>> KIMONO_ARMOR =
            registerDragonAttire("kimono", ServiceDragonArmorItem.Style.KIMONO);
    private static final List<RegistryObject<ServiceDragonArmorItem>> XIA_ARMOR =
            registerDragonAttire("xia", ServiceDragonArmorItem.Style.XIA);
    private static final List<RegistryObject<ServiceDragonArmorItem>> VIKING_ARMOR =
            registerDragonAttire("viking", ServiceDragonArmorItem.Style.VIKING);

    private static List<RegistryObject<ServiceDragonArmorItem>> registerDragonAttire(
            String set, ServiceDragonArmorItem.Style style) {
        return List.of(
                ITEMS.register(set + "_dragon_armor_head", () -> new ServiceDragonArmorItem(style, 0)),
                ITEMS.register(set + "_dragon_armor_neck", () -> new ServiceDragonArmorItem(style, 1)),
                ITEMS.register(set + "_dragon_armor_body", () -> new ServiceDragonArmorItem(style, 2)),
                ITEMS.register(set + "_dragon_armor_tail", () -> new ServiceDragonArmorItem(style, 3)));
    }

    public static void addDragonAttireToTab(CreativeModeTab.Output output) {
        KIMONO_ARMOR.forEach(item -> output.accept(item.get()));
        XIA_ARMOR.forEach(item -> output.accept(item.get()));
        VIKING_ARMOR.forEach(item -> output.accept(item.get()));
        FROSTSILVER_ARMOR.forEach(item -> output.accept(item.get()));
    }
    // Keep existing IDs for save compatibility. Pending artwork uses an empty model.
    // Display items remain absent from creative tabs and recipes.
    public static final RegistryObject<Item> ICON_NEW_JOURNEY =
            ITEMS.register("icon_new_journey", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> ICON_CLOSER_COMPANION =
            ITEMS.register("icon_closer_companion", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> ICON_MAID_FOR_HUNTING =
            ITEMS.register("icon_maid_for_hunting", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> ICON_TRINITY_OF_DRAGONS =
            ITEMS.register("icon_trinity_of_dragons", () -> new Item(new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
    // 创建一个Forge物品注册器，告诉Forge我要添加新的Item

    // 注册龙女仆说明书
    public static final RegistryObject<Item> DRAGON_MAID_GUIDE =
            ITEMS.register("dragon_maid_guide",
                    () -> new DragonMaidGuideItem(new Item.Properties().stacksTo(1)));
    // 保留原物品 ID 与贴图；右键打开帕秋莉手册，最大堆叠数量为 1。

    // Append new registrations to preserve the order used by existing development recordings.
    public static final RegistryObject<SustainingAccessoryItem> GUARDIAN_PENDANT =
            ITEMS.register("guardian_pendant", () -> new SustainingAccessoryItem(true, false, true));

    public static final RegistryObject<Item> DRAGON_RECALL_ALTAR = com.example.dragonmaid.BuildFeatures.RECALL ? com.example.dragonmaid.recall.RecallContent.item() : null;

    // New IDs are appended so older save and recording registry order stays stable.
    public static final RegistryObject<CombatAccessoryItem> MAJESTY_EYE_PENDANT =
            ITEMS.register("majesty_eye_pendant", () -> new CombatAccessoryItem(CombatAccessoryItem.Kind.MAJESTY));
    public static final RegistryObject<CombatAccessoryItem> THORNFEATHER_CHARM =
            ITEMS.register("thornfeather_charm", () -> new CombatAccessoryItem(CombatAccessoryItem.Kind.THORNFEATHER));
    public static final RegistryObject<CombatAccessoryItem> VENOMFANG_PENDANT =
            ITEMS.register("venomfang_pendant", () -> new CombatAccessoryItem(CombatAccessoryItem.Kind.VENOMFANG));
    public static final RegistryObject<CombatAccessoryItem> FROSTY_TAIL_FIN =
            ITEMS.register("frosty_tail_fin", () -> new CombatAccessoryItem(CombatAccessoryItem.Kind.FROSTY_TAIL));
    public static final RegistryObject<CombatAccessoryItem> WILD_PENDANT =
            ITEMS.register("wild_pendant", () -> new CombatAccessoryItem(CombatAccessoryItem.Kind.WILD));
    public static final RegistryObject<CombatAccessoryItem> RENDING_CLAW =
            ITEMS.register("rending_claw", () -> new CombatAccessoryItem(CombatAccessoryItem.Kind.RENDING));
    public static final RegistryObject<CombatAccessoryItem> GUARDIAN_THORNFEATHER_EMBLEM =
            ITEMS.register("guardian_thornfeather_emblem", () -> new CombatAccessoryItem(CombatAccessoryItem.Kind.GUARDIAN_THORNFEATHER));
    public static final RegistryObject<CombatAccessoryItem> HUNTER_KING_PENDANT =
            ITEMS.register("hunter_king_pendant", () -> new CombatAccessoryItem(CombatAccessoryItem.Kind.HUNTER_KING));
    public static final RegistryObject<CombatAccessoryItem> WING_GUARD_LEGEND =
            ITEMS.register("wing_guard_legend", () -> new CombatAccessoryItem(CombatAccessoryItem.Kind.WING_GUARD));
    public static final RegistryObject<CombatAccessoryItem> MINIATURE_CHARM =
            ITEMS.register("miniaturization_charm", () -> new CombatAccessoryItem(CombatAccessoryItem.Kind.MINI));

    private static final List<BladePair> CREATIVE_BLADES;

    static {
        // Preserve registry order independently of the creative tab's material order.
        var wooden = blades("wooden", () -> Tiers.WOOD, .25F, false);
        var stone = blades("stone", () -> Tiers.STONE, .30F, false);
        var copper = blades("copper", () -> IafItemRegistry.COPPER_TOOL_MATERIAL, .30F, false);
        var iron = blades("iron", () -> Tiers.IRON, .40F, false);
        var golden = blades("golden", () -> Tiers.GOLD, .25F, false);
        var diamond = blades("diamond", () -> Tiers.DIAMOND, .50F, false);
        var netherite = blades("netherite", () -> Tiers.NETHERITE, .60F, false);
        var dragonbone = blades("dragonbone", () -> IafItemRegistry.DRAGONBONE_TOOL_MATERIAL, .60F, false);
        var silver = blades("silver", () -> Tiers.STONE, .30F, true);
        var fire = bloodBlades("fire", () -> IafItemRegistry.FIRE_DRAGONBONE_TOOL_MATERIAL, IafItemRegistry.DRAGONBONE_SWORD_FIRE);
        var ice = bloodBlades("ice", () -> IafItemRegistry.ICE_DRAGONBONE_TOOL_MATERIAL, IafItemRegistry.DRAGONBONE_SWORD_ICE);
        var lightning = bloodBlades("lightning", () -> IafItemRegistry.LIGHTNING_DRAGONBONE_TOOL_MATERIAL, IafItemRegistry.DRAGONBONE_SWORD_LIGHTNING);
        var fireSteel = dragonsteelBlades("fire", IafItemRegistry.DRAGONSTEEL_FIRE_SWORD);
        var iceSteel = dragonsteelBlades("ice", IafItemRegistry.DRAGONSTEEL_ICE_SWORD);
        var lightningSteel = dragonsteelBlades("lightning", IafItemRegistry.DRAGONSTEEL_LIGHTNING_SWORD);
        CREATIVE_BLADES = List.of(wooden, stone, copper, silver, iron, golden, diamond, netherite, dragonbone,
                fire, ice, lightning, fireSteel, iceSteel, lightningSteel);
    }

    private static final List<RegistryObject<ServiceDragonArmorItem>> FROSTSILVER_ARMOR =
            registerDragonAttire("frostsilver", ServiceDragonArmorItem.Style.FROSTSILVER);

    public static final RegistryObject<AncestralBoneSealItem> ANCESTRAL_BONE_SEAL =
            ITEMS.register("ancestral_bone_seal", AncestralBoneSealItem::new);
    public static final RegistryObject<LivingMemorySealItem> LIVING_MEMORY_SEAL =
            ITEMS.register("living_bone_seal", LivingMemorySealItem::new);
    public static final RegistryObject<OldWorldEnderSealItem> OLD_WORLD_ENDER_SEAL =
            ITEMS.register("old_world_ender_seal", OldWorldEnderSealItem::new);
    public static final RegistryObject<BuckthornDragonMealItem> BUCKTHORN_DRAGON_MEAL =
            ITEMS.register("wild_dragon_trial_bait", BuckthornDragonMealItem::new);

    private record BladePair(RegistryObject<Item> longsword, RegistryObject<Item> katana) {}

    private static BladePair blades(String material, Supplier<Tier> tier, float guardReduction, boolean silver) {
        return new BladePair(
                ITEMS.register(material + "_jian", () -> new CompanionBladeItem(tier.get(), true, guardReduction, silver)),
                ITEMS.register(material + "_katana", () -> new CompanionBladeItem(tier.get(), false, 0, silver)));
    }

    private static BladePair bloodBlades(String element, Supplier<Tier> tier, Supplier<Item> originalSword) {
        return new BladePair(
                ITEMS.register("dragonbone_jian_" + element, () -> new DragonBloodBladeItem(tier.get(), true, originalSword)),
                ITEMS.register("dragonbone_katana_" + element, () -> new DragonBloodBladeItem(tier.get(), false, originalSword)));
    }

    private static BladePair dragonsteelBlades(String element, Supplier<Item> originalSword) {
        return new BladePair(
                ITEMS.register("dragonsteel_" + element + "_jian",
                        () -> new DragonsteelBladeItem(true, (net.minecraft.world.item.SwordItem) originalSword.get())),
                ITEMS.register("dragonsteel_" + element + "_katana",
                        () -> new DragonsteelBladeItem(false, (net.minecraft.world.item.SwordItem) originalSword.get())));
    }

    public static void addBladesToTab(CreativeModeTab.Output output) {
        for (BladePair blades : CREATIVE_BLADES) output.accept(blades.longsword().get());
        for (BladePair blades : CREATIVE_BLADES) output.accept(blades.katana().get());
    }

    // 将物品注册器接入Forge
    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
    }
    // 在MOD加载时调用，让Forge正式加载这里注册的物品
}
