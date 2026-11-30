package com.example.dragonmaid.item;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.BoneSealBonuses;
import com.example.dragonmaid.accessory.BoneSealBonuses.Skull;
import com.example.dragonmaid.accessory.BoneSealBonuses.Stat;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public class AncestralBoneSealItem extends DragonAccessoryItem {
    private static final Set<ResourceLocation> EFFECTS = Set.of(new ResourceLocation(DragonMaid.MODID, "ancestral_bone_seal"));
    private static final String TOOLTIP = "tooltip.dragonmaid.ancestral_bone_seal.";

    public AncestralBoneSealItem() {}

    protected AncestralBoneSealItem(Properties properties) { super(properties); }

    @Override public Set<ResourceLocation> exclusiveEffects(ItemStack stack, EntityDragonBase dragon) { return EFFECTS; }

    public static Skull skull(ItemStack stack) {
        if (stack.is(IafItemRegistry.DRAGON_SKULL_FIRE.get())) return Skull.FIRE;
        if (stack.is(IafItemRegistry.DRAGON_SKULL_ICE.get())) return Skull.ICE;
        return stack.is(IafItemRegistry.DRAGON_SKULL_LIGHTNING.get()) ? Skull.LIGHTNING : null;
    }

    public static int skullStage(ItemStack stack) {
        var tag = stack.getTag();
        if (tag == null || !tag.contains("Stage", Tag.TAG_INT)) return 0;
        int stage = tag.getInt("Stage");
        return stage >= 1 && stage <= 5 ? stage : 0;
    }

    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(TOOLTIP + "anvil").withStyle(ChatFormatting.GRAY));
        if (!showDetails()) {
            tooltip.add(Component.translatable(TOOLTIP + "details").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        appendBonuses(stack, tooltip);
    }

    protected static boolean showDetails() {
        return net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient() && ClientTooltip.shiftDown();
    }

    protected static void appendBonuses(ItemStack stack, List<Component> tooltip) {
        var bonuses = BoneSealBonuses.read(stack);
        if (bonuses.values().isEmpty()) {
            tooltip.add(Component.translatable(TOOLTIP + "empty").withStyle(ChatFormatting.GRAY));
            return;
        }
        for (Stat stat : Stat.values()) {
            int value = bonuses.percent(stat);
            if (value > 0) tooltip.add(Component.translatable(TOOLTIP + stat.key, value).withStyle(ChatFormatting.AQUA));
        }
    }

    private static final class ClientTooltip {
        private static boolean shiftDown() { return net.minecraft.client.gui.screens.Screen.hasShiftDown(); }
    }
}
