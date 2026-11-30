package com.example.dragonmaid.item;

import java.util.List;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

abstract class ElementalBladeItem extends CompanionBladeItem {
    private final Supplier<Item> originalSword;

    ElementalBladeItem(Tier tier, boolean longsword, float guardReduction, Supplier<Item> originalSword) {
        super(tier, longsword, guardReduction, false);
        this.originalSword = originalSword;
    }

    final Item originalSword() { return originalSword.get(); }

    @Override public boolean hurtEnemy(ItemStack stack, LivingEntity victim, LivingEntity attacker) {
        // Ice and Fire selects the element from its sword and applies wear to the supplied stack.
        return originalSword().hurtEnemy(stack, victim, attacker);
    }

    @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flags) {
        originalSword().appendHoverText(stack, level, tooltip, flags);
    }

    @Override public boolean isFoil(ItemStack stack) {
        return originalSword().isFoil(stack);
    }
}
