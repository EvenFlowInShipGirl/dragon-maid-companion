package com.example.dragonmaid.item;

import com.github.alexthe666.iceandfire.item.ItemSummoningCrystal;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.server.level.ServerLevel;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.example.dragonmaid.data.DragonForms;

import java.util.List;

/** Native UUID recall with a choice of one-time or lifetime binding. */
public final class TrinityDragonGemItem extends ItemSummoningCrystal {
    private static final String CONTINUOUS = "ContinuousBinding";

    public static boolean continuous(ItemStack stack) {
        return stack.hasTag() && stack.getTag().getBoolean(CONTINUOUS);
    }

    public static void toggleMode(ItemStack stack) {
        stack.getOrCreateTag().putBoolean(CONTINUOUS, !continuous(stack));
    }

    public static void clearDeadBinding(ItemStack stack, ServerLevel level) {
        if (!stack.hasTag()) return;
        var binding = stack.getTag().getCompound("Dragon");
        if (binding.hasUUID("DragonUUID") && GemBindingDeaths.get(level).contains(binding.getUUID("DragonUUID")))
            stack.removeTagKey("Dragon");
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level) || context.getPlayer() == null)
            return super.useOn(context);
        ItemStack stack = context.getItemInHand();
        clearDeadBinding(stack, level);
        var saved = stack.getTag() == null ? null : stack.getTag().copy();
        boolean keep = continuous(stack);
        var result = super.useOn(context);
        // Native successful recall clears the root tag. Keep only the same live entity's binding.
        if (saved != null && !hasDragon(stack)) {
            if (keep) {
                var binding = saved.getCompound("Dragon");
                if (binding.hasUUID("DragonUUID")
                        && level.getEntity(binding.getUUID("DragonUUID")) instanceof EntityDragonBase dragon
                        && !DragonForms.state(dragon).dragonmaid$isExecuted() && dragon.isAlive()) {
                    stack.setTag(saved);
                    dragon.setCrystalBound(true);
                } else stack.getOrCreateTag().putBoolean(CONTINUOUS, true);
            } else stack.getOrCreateTag().putBoolean(CONTINUOUS, false);
        }
        return result;
    }

    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.dragonmaid.trinity_dragon_gem.mode."
                + (continuous(stack) ? "continuous" : "once")).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.dragonmaid.trinity_dragon_gem.switch").withStyle(ChatFormatting.DARK_GRAY));
        boolean bound = hasDragon(stack);
        tooltip.add(Component.translatable("tooltip.dragonmaid.trinity_dragon_gem." + (bound ? "bound" : "unbound"))
                .withStyle(ChatFormatting.GRAY));
        if (bound && stack.getTag() != null) {
            String name = stack.getTag().getCompound("Dragon").getString("CustomName");
            if (!name.isBlank()) tooltip.add(Component.literal(name).withStyle(ChatFormatting.GRAY));
        }
    }
}
