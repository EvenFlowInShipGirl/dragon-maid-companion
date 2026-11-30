package com.example.dragonmaid.item;

import com.example.dragonmaid.accessory.LivingSealImprint;
import com.example.dragonmaid.compat.OldWorldEnderCompat;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public final class LivingMemorySealItem extends AncestralBoneSealItem {
    private static final String TOOLTIP = "tooltip.dragonmaid.living_bone_seal.";

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(TOOLTIP + "anvil").withStyle(ChatFormatting.GRAY));
        if (appendImprints(stack, tooltip)) {
            appendBonuses(stack, tooltip);
            if (OldWorldEnderCompat.available()) {
                tooltip.add(Component.translatable(TOOLTIP + "ritual").withStyle(ChatFormatting.DARK_PURPLE));
            }
        }
    }

    static boolean appendImprints(ItemStack stack, List<Component> tooltip) {
        int imprints = LivingSealImprint.unlockedMask(stack);
        if (imprints != 0) {
            tooltip.add(Component.translatable(TOOLTIP + "unlocked", Integer.bitCount(imprints)).withStyle(ChatFormatting.GOLD));
        }
        if (!showDetails()) {
            tooltip.add(Component.translatable(TOOLTIP + "details").withStyle(ChatFormatting.DARK_GRAY));
            return false;
        }
        for (LivingSealImprint imprint : LivingSealImprint.values()) {
            if (imprint.in(imprints)) {
                tooltip.add(Component.translatable(imprint.translationKey()).withStyle(ChatFormatting.GOLD)
                        .append(": ").append(Component.translatable(imprint.translationKey() + ".description")));
            }
        }
        return true;
    }
}
