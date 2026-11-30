package com.example.dragonmaid.item;

import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.entity.ReinforcedHornItemEntity;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.ItemDragonHorn;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** A protected container for one dragon; capture and release retain IAF's full dragon data. */
public final class ReinforcedDragonHornItem extends ItemDragonHorn {
    @Override public void onCraftedBy(ItemStack stack, Level level, Player player) {
        // IAF clears the horn tag here. This upgrade must keep the recipe's transferred dragon.
    }

    @Override public boolean isFireResistant() { return true; }

    @Override public boolean hasCustomEntity(ItemStack stack) { return true; }

    @Override public Entity createEntity(Level level, Entity original, ItemStack stack) {
        return original instanceof ItemEntity item
                ? ReinforcedHornItemEntity.fromDrop(level, item, stack) : null;
    }

    @Override public InteractionResult interactLivingEntity(ItemStack stack, Player player,
            LivingEntity target, InteractionHand hand) {
        if (player.isSpectator() || hand != InteractionHand.MAIN_HAND
                || !(target instanceof EntityDragonBase dragon) || !dragon.isOwnedBy(player))
            return InteractionResult.FAIL;
        if (HumanoidLife.isInjured(dragon)) {
            if (!player.level().isClientSide)
                player.displayClientMessage(Component.translatable("message.dragonmaid.injury_no_horn"), true);
            return InteractionResult.FAIL;
        }
        if (!dragon.isAlive() || dragon.isModelDead()
                || !player.getItemInHand(hand).getOrCreateTag().getCompound("EntityTag").isEmpty())
            return InteractionResult.FAIL;
        if (player.level().isClientSide) return InteractionResult.SUCCESS;
        return super.interactLivingEntity(stack, player, target, hand);
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() != null && context.getPlayer().isSpectator()
                || context.getClickedFace() != Direction.UP) return InteractionResult.FAIL;
        // Native horn placement also constructs an entity on the logical client. Only the server
        // owns this transfer; the client receives the real entity and the cleared item afterwards.
        if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
        return super.useOn(context);
    }

    @Override public void appendHoverText(ItemStack stack, @Nullable Level level,
            List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.dragonmaid.reinforced_dragon_horn")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.dragonmaid.reinforced_dragon_horn.retrieval")
                .withStyle(ChatFormatting.GRAY));
    }
}
