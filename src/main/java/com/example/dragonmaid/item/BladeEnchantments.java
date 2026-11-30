package com.example.dragonmaid.item;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.KatanaCharge;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class BladeEnchantments {
    private static final DeferredRegister<Enchantment> ENCHANTMENTS =
            DeferredRegister.create(ForgeRegistries.ENCHANTMENTS, DragonMaid.MODID);
    private static final EnchantmentCategory KATANA = EnchantmentCategory.create("dragonmaid_katana",
            item -> item instanceof CompanionBladeItem blade && !blade.isLongsword());
    private static final EnchantmentCategory LONGSWORD = EnchantmentCategory.create("dragonmaid_longsword",
            item -> item instanceof CompanionBladeItem blade && blade.isLongsword());

    public static final RegistryObject<Enchantment> WINDSTEP =
            ENCHANTMENTS.register("windstep", () -> new BladeEnchantment(KATANA));
    public static final RegistryObject<Enchantment> SECOND_CHANCE =
            ENCHANTMENTS.register("second_chance", () -> new BladeEnchantment(LONGSWORD));
    public static final RegistryObject<Enchantment> STEADY_GUARD =
            ENCHANTMENTS.register("steady_guard", () -> new BladeEnchantment(LONGSWORD));
    public static final RegistryObject<Enchantment> DEFLECTION =
            ENCHANTMENTS.register("deflection", () -> new BladeEnchantment(LONGSWORD));
    public static final RegistryObject<Enchantment> QUICK_DRAW =
            ENCHANTMENTS.register("quick_draw", () -> new BladeEnchantment(KATANA));

    private static final float[] WINDSTEP_SPEED = {KatanaCharge.CHARGING_MOVE_SCALE, .60F, .90F, 1.20F};
    private static final float[] SECOND_CHANCE_PROBABILITY = {0F, .125F, .25F, .35F};
    private static final float[] DEFLECTION_PROBABILITY = {0F, .15F, .30F, .50F};

    private BladeEnchantments() {}

    public static void register(IEventBus bus) {
        ENCHANTMENTS.register(bus);
    }

    public static float chargeMovement(ItemStack katana) {
        int level = EnchantmentHelper.getItemEnchantmentLevel(WINDSTEP.get(), katana);
        return WINDSTEP_SPEED[Mth.clamp(level, 0, WINDSTEP_SPEED.length - 1)];
    }

    public static boolean hasWindstep(ItemStack katana) {
        return EnchantmentHelper.getItemEnchantmentLevel(WINDSTEP.get(), katana) > 0;
    }

    public static int chargeStageTicks(ItemStack katana) {
        int level = EnchantmentHelper.getItemEnchantmentLevel(QUICK_DRAW.get(), katana);
        return KatanaCharge.STAGE_TICKS - 4 * Mth.clamp(level, 0, 3);
    }

    public static float counterChance(ItemStack longsword) {
        int level = EnchantmentHelper.getItemEnchantmentLevel(SECOND_CHANCE.get(), longsword);
        return SECOND_CHANCE_PROBABILITY[Mth.clamp(level, 0, SECOND_CHANCE_PROBABILITY.length - 1)];
    }

    public static int parryBonusTicks(ItemStack longsword) {
        return 5 * Mth.clamp(EnchantmentHelper.getItemEnchantmentLevel(STEADY_GUARD.get(), longsword), 0, 3);
    }

    public static float deflectionChance(ItemStack longsword) {
        int level = EnchantmentHelper.getItemEnchantmentLevel(DEFLECTION.get(), longsword);
        return DEFLECTION_PROBABILITY[Mth.clamp(level, 0, DEFLECTION_PROBABILITY.length - 1)];
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void describeBooks(ItemTooltipEvent event) {
        if (!event.getItemStack().is(Items.ENCHANTED_BOOK)) return;
        var enchantments = EnchantmentHelper.getEnchantments(event.getItemStack());
        for (var enchantment : enchantments.keySet()) {
            if (!(enchantment instanceof BladeEnchantment)) continue;
            String key = enchantment.getDescriptionId() + ".desc";
            if (event.getToolTip().stream().noneMatch(line -> line.getContents() instanceof TranslatableContents translatable
                    && key.equals(translatable.getKey())))
                event.getToolTip().add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
    }

    private static final class BladeEnchantment extends Enchantment {
        private BladeEnchantment(EnchantmentCategory category) {
            super(Rarity.RARE, category, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
        }

        @Override public int getMaxLevel() { return 3; }
        @Override public int getMinCost(int level) { return 10 + 8 * (level - 1); }
        @Override public int getMaxCost(int level) { return getMinCost(level) + 20; }
    }
}
