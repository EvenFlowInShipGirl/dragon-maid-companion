package com.example.dragonmaid.mixin;

import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.ItemDragonHorn;
import com.example.dragonmaid.recall.RecallHorn;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Also protects direct item callbacks that bypass the dragon's normal interaction entry point. */
@Mixin(ItemDragonHorn.class)
public abstract class DragonHornMixin extends Item {
    protected DragonHornMixin(Properties properties) { super(properties); }

    @Override public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (com.example.dragonmaid.BuildFeatures.RECALL) RecallHorn.inventoryTick(stack, entity);
        super.inventoryTick(stack, level, entity, slot, selected);
    }

    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$recallRelease(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (com.example.dragonmaid.BuildFeatures.RECALL) {
            InteractionResult result = RecallHorn.release(context);
            if (result != null) cir.setReturnValue(result);
        } else if (context.getLevel().isClientSide) {
            // IAF's native release creates an entity on both sides. Only the server may create
            // the dragon and clear the authoritative item; client state arrives through sync.
            cir.setReturnValue(context.getClickedFace() == Direction.UP ? InteractionResult.SUCCESS : InteractionResult.FAIL);
        }
    }
    @Inject(method = "interactLivingEntity", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$noInjuredCapture(ItemStack stack, Player player, LivingEntity target,
            InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (target instanceof EntityDragonBase dragon && dragon.isOwnedBy(player)
                && !player.isSpectator() && hand == InteractionHand.MAIN_HAND
                && (dragon.isPassenger() || dragon.isVehicle())) {
            if (!player.level().isClientSide)
                player.displayClientMessage(Component.translatable("message.dragonmaid.horn_dismount"), true);
            cir.setReturnValue(InteractionResult.FAIL);
            return;
        }
        if (com.example.dragonmaid.BuildFeatures.RECALL) {
            InteractionResult result = RecallHorn.capture(stack, player, target, hand);
            if (result != null) { cir.setReturnValue(result); return; }
        }
        if (target instanceof EntityDragonBase dragon && HumanoidLife.isInjured(dragon)) {
            if (!player.level().isClientSide) player.displayClientMessage(Component.translatable("message.dragonmaid.injury_no_horn"), true);
            cir.setReturnValue(InteractionResult.FAIL);
            return;
        }
        if (!com.example.dragonmaid.BuildFeatures.RECALL && target instanceof EntityDragonBase dragon) {
            cir.setReturnValue(dragonmaid$captureNativeSafely(stack, player, dragon, hand));
        }
    }

    /** Match IAF's horn format, but never discard a dragon unless its snapshot was saved. */
    @Unique
    private static InteractionResult dragonmaid$captureNativeSafely(ItemStack callbackStack, Player player,
            EntityDragonBase dragon, InteractionHand hand) {
        if (player.isSpectator() || hand != InteractionHand.MAIN_HAND || !dragon.isOwnedBy(player)
                || dragon.level() != player.level() || !dragon.isAlive() || dragon.isModelDead()
                || dragon.isPassenger() || dragon.isVehicle()) return InteractionResult.FAIL;
        ItemStack held = player.getItemInHand(hand);
        if (!(held.getItem() instanceof ItemDragonHorn) || held.getCount() != 1
                || !ItemStack.isSameItemSameTags(callbackStack, held)) return InteractionResult.FAIL;
        CompoundTag old = held.getTag() == null ? null : held.getTag().copy();
        if (old != null && (!old.getCompound("EntityTag").isEmpty()
                || !old.getString("DragonHornEntityID").isEmpty())) return InteractionResult.FAIL;
        if (player.level().isClientSide) return InteractionResult.SUCCESS;

        CompoundTag snapshot = new CompoundTag();
        try {
            ResourceLocation type = ForgeRegistries.ENTITY_TYPES.getKey(dragon.getType());
            if (type == null || !dragon.save(snapshot) || !snapshot.hasUUID("UUID")
                    || !dragon.getUUID().equals(snapshot.getUUID("UUID"))
                    || player.getItemInHand(hand) != held || dragon.isRemoved()) return InteractionResult.FAIL;
            CompoundTag horn = old == null ? new CompoundTag() : old.copy();
            horn.put("EntityTag", snapshot);
            horn.putString("DragonHornEntityID", type.toString());
            held.setTag(horn);
            if (player.getItemInHand(hand) != held) {
                held.setTag(old);
                return InteractionResult.FAIL;
            }
            dragon.discard();
            if (!dragon.isRemoved()) {
                held.setTag(old);
                return InteractionResult.FAIL;
            }
        } catch (RuntimeException failure) {
            // If a callback threw after removal, retain the horn's snapshot. Otherwise leave the
            // original dragon in the world and restore the pre-interaction item data.
            if (!dragon.isRemoved()) held.setTag(old);
            org.slf4j.LoggerFactory.getLogger("DragonMaid/Horn").error("Dragon horn capture failed", failure);
            return dragon.isRemoved() ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        player.swing(hand);
        player.level().playSound(player, player.blockPosition(), SoundEvents.ZOMBIE_VILLAGER_CONVERTED,
                SoundSource.NEUTRAL, 3.0F, 0.75F);
        return InteractionResult.SUCCESS;
    }
}
