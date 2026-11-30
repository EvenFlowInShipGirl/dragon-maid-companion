package com.example.dragonmaid.mixin;

import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.combat.DragonShield;
import com.example.dragonmaid.combat.TailShieldBreak;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityDragonBase.class)
public abstract class DragonShieldMixin extends TamableAnimal implements DragonShield.Holder {
    @Unique private final DragonShield dragonmaid$guard = new DragonShield();
    protected DragonShieldMixin(EntityType<? extends TamableAnimal> type, Level level) { super(type, level); }
    @Unique private EntityDragonBase dragonmaid$selfForShield() { return (EntityDragonBase)(Object)this; }
    @Override public DragonShield dragonmaid$shield() { return dragonmaid$guard; }

    @Inject(method = "tick", at = @At("HEAD"))
    private void dragonmaid$interruptShield(CallbackInfo ci) {
        dragonmaid$guard.releaseIfInterrupted(dragonmaid$selfForShield());
    }

    @Override public ItemStack getItemInHand(InteractionHand hand) {
        if (hand == InteractionHand.OFF_HAND && dragonmaid$guard != null && dragonmaid$guard.usesOffhand(dragonmaid$selfForShield()))
            return DragonHands.offHand(dragonmaid$selfForShield());
        if (hand == InteractionHand.MAIN_HAND && dragonmaid$guard != null && dragonmaid$guard.usesMainHand(dragonmaid$selfForShield()))
            return DragonHands.availableMainHand(dragonmaid$selfForShield());
        return super.getItemInHand(hand);
    }

    @Override public void setItemInHand(InteractionHand hand, ItemStack stack) {
        if (hand == InteractionHand.OFF_HAND && dragonmaid$guard != null && dragonmaid$guard.usesOffhand(dragonmaid$selfForShield()))
            DragonHands.inventory(dragonmaid$selfForShield()).setItem(DragonHands.OFF, stack);
        else super.setItemInHand(hand, stack);
    }

    @Override public ItemStack getUseItem() {
        // A newly tracking client can receive the active-hand flags before our two hands packet.
        // Item-model predicates should see the shield as soon as that packet arrives.
        if (level().isClientSide && DragonShield.isRaised(dragonmaid$selfForShield()))
            return DragonHands.offHand(dragonmaid$selfForShield());
        if (level().isClientSide && dragonmaid$guard != null && dragonmaid$guard.usesMainHand(dragonmaid$selfForShield()))
            return DragonHands.availableMainHand(dragonmaid$selfForShield());
        return super.getUseItem();
    }

    @Override public boolean isBlocking() {
        if (dragonmaid$guard == null || !dragonmaid$guard.guarding()) return super.isBlocking();
        EntityDragonBase dragon = dragonmaid$selfForShield();
        return DragonShield.isRaised(dragon) && DragonHands.offHand(dragon) == getUseItem()
                && (dragon.getCommand() != 1 || dragonmaid$guard.riderGuarding())
                && !dragon.isSleeping() && !dragon.isPassenger()
                && dragonmaid$guard.pastWindup(dragon);
    }

    @Override protected void hurtCurrentlyUsedShield(float amount) {
        EntityDragonBase dragon = dragonmaid$selfForShield();
        if (!dragonmaid$guard.guarding() || !DragonShield.isRaised(dragon)) {
            super.hurtCurrentlyUsedShield(amount);
            return;
        }
        if (amount < 3.0F) return;
        ItemStack shield = DragonHands.offHand(dragon);
        shield.hurtAndBreak(1 + Mth.floor(amount), dragon, entity ->
                entity.playSound(SoundEvents.SHIELD_BREAK, 0.8F, 0.8F + entity.getRandom().nextFloat() * 0.4F));
        if (shield.isEmpty()) dragonmaid$guard.lower(dragon);
        DragonHands.inventory(dragon).setChanged();
    }

    @Override protected void blockUsingShield(LivingEntity attacker) {
        super.blockUsingShield(attacker);
        EntityDragonBase dragon = dragonmaid$selfForShield();
        if (!dragonmaid$guard.guarding() || TailShieldBreak.handlesAxeDisable(dragon, attacker)) return;
        ItemStack weapon = attacker instanceof EntityDragonBase other && com.example.dragonmaid.data.DragonForms.isHumanoid(other)
                ? DragonHands.mainHand(other) : attacker.getMainHandItem();
        if (weapon.canDisableShield(getUseItem(), dragon, attacker))
            DragonShield.disable(dragon);
    }
}
