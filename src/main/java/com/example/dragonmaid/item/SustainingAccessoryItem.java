package com.example.dragonmaid.item;

import com.example.dragonmaid.accessory.AccessoryRules;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** Combinations keep the defensive, regeneration and owner-protection effects of their components. */
public final class SustainingAccessoryItem extends DragonAccessoryItem {
    private final boolean armor;
    private final boolean regeneration;
    private final boolean ownerProtection;

    public SustainingAccessoryItem(boolean armor, boolean regeneration) {
        this(armor, regeneration, false);
    }

    public SustainingAccessoryItem(boolean armor, boolean regeneration, boolean ownerProtection) {
        this.armor = armor;
        this.regeneration = regeneration;
        this.ownerProtection = ownerProtection;
    }

    @Override public double armorBonus(ItemStack stack, EntityDragonBase dragon) {
        return armor ? wardingArmorBonus(dragon) : 0;
    }

    @Override public double armorToughnessBonus(ItemStack stack, EntityDragonBase dragon) {
        return armor ? wardingToughnessBonus(dragon) : 0;
    }

    static int wardingArmorBonus(EntityDragonBase dragon) {
        return AccessoryRules.wardingArmor(dragon.getDragonStage());
    }

    static int wardingToughnessBonus(EntityDragonBase dragon) {
        return AccessoryRules.wardingToughness(dragon.getDragonStage());
    }

    @Override public boolean regeneratesHealth(ItemStack stack, EntityDragonBase dragon) {
        return regeneration;
    }

    @Override public boolean preventsOwnerDamage(ItemStack stack, EntityDragonBase dragon) {
        return ownerProtection;
    }

    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        if (armor) tooltip.add(line("armor"));
        if (regeneration) tooltip.add(line("regeneration"));
        if (ownerProtection) tooltip.add(Component.translatable("tooltip.dragonmaid.guardian_tag.protection")
                .withStyle(ChatFormatting.GRAY));
    }

    private static Component line(String key) {
        return Component.translatable("tooltip.dragonmaid.accessory." + key).withStyle(ChatFormatting.GRAY);
    }
}
