package com.example.dragonmaid.item;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** Combines the component accessories through their existing cached effects. */
public final class UltimateDragonBreathDeviceItem extends DragonAccessoryItem {
    @Override public boolean enhancesBreath(ItemStack stack, EntityDragonBase dragon) { return true; }

    @Override public double breathDamageBonus(ItemStack stack, EntityDragonBase dragon) {
        return SpeciesBreathAccessoryItem.speciesDamageBonus(dragon);
    }

    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        for (String key : List.of("fire_ice", "lightning")) {
            tooltip.add(Component.translatable("tooltip.dragonmaid.ultimate_dragon_breath_device." + key)
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
