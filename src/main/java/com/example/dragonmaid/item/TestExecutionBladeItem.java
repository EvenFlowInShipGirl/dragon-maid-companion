package com.example.dragonmaid.item;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

/** Hidden legacy test item; keep its registration and damage hooks for existing saves. */
public final class TestExecutionBladeItem extends Item {
    public static final float TEST_DAMAGE = 9999F;

    public TestExecutionBladeItem() {
        super(new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC));
    }

    @Override public boolean onLeftClickEntity(ItemStack stack, Player player, Entity target) {
        // Forge has already posted AttackEntityEvent. Do not use the attack-damage attribute:
        // Minecraft 1.20.1 clamps it at 2048, below the requested testing damage.
        if (!player.level().isClientSide && !player.isSpectator()
                && target.isAttackable() && !target.skipAttackInteraction(player)) {
            if (target.hurt(player.damageSources().playerAttack(player), TEST_DAMAGE)
                    && target instanceof LivingEntity living) player.setLastHurtMob(living);
            player.resetAttackStrengthTicker();
        }
        // One direct hit only; prevent the vanilla second hit, critical multiplier and sweep.
        // A downed dragon rejects damage normally; execution still requires the right-click prompt.
        return true;
    }
}
