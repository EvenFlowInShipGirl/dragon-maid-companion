package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.compat.CompanionRelations;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.BooleanSupplier;

/** Match a shield block to the exact attack that requested a disable. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class TailShieldBreak {
    private static final ThreadLocal<Attempt> ATTEMPT = new ThreadLocal<>();
    private static final int FIRE_AXE_DISABLE_TICKS = 40;

    private static final class Attempt {
        final LivingEntity defender;
        final DamageSource source;
        final boolean fireAxe;
        ShieldBlockEvent block;
        ItemStack shield;

        Attempt(LivingEntity defender, DamageSource source, boolean fireAxe) {
            this.defender = defender;
            this.source = source;
            this.fireAxe = fireAxe;
        }
    }

    private TailShieldBreak() {}

    /** Wrap the existing hit without altering damage, target checks, or knockback. */
    public static boolean hurt(EntityDragonBase dragon, LivingEntity target,
            DamageSource source, BooleanSupplier hit) {
        return hurt(dragon, target, source, hit, false);
    }

    public static boolean fireAxeHit(EntityDragonBase dragon, LivingEntity target,
            DamageSource source, BooleanSupplier hit) {
        return hurt(dragon, target, source, hit, true);
    }

    private static boolean hurt(EntityDragonBase dragon, LivingEntity target,
            DamageSource source, BooleanSupplier hit, boolean fireAxe) {
        if (dragon.level().isClientSide || !canBreakShield(dragon, target)) {
            return hit.getAsBoolean();
        }
        Attempt previous = ATTEMPT.get();
        Attempt attempt = new Attempt(target, source, fireAxe);
        ATTEMPT.set(attempt);
        boolean result;
        try {
            result = hit.getAsBoolean();
        } finally {
            if (previous == null) ATTEMPT.remove();
            else ATTEMPT.set(previous);
        }
        // The initial hit remains blocked. Avoid disrupting other mods that cancel
        // the event, change the blocked amount to zero, or remove the shield.
        if (attempt.block != null && !attempt.block.isCanceled() && attempt.block.getBlockedDamage() > 0
                && target.isBlocking() && target.getUseItem() == attempt.shield) {
            if (fireAxe) disableOrdinaryShield(target);
            else if (target instanceof Player player) player.disableShield(true);
            else if (target instanceof EntityDragonBase defendingDragon) DragonShield.disable(defendingDragon);
        }
        return result;
    }

    private static void disableOrdinaryShield(LivingEntity target) {
        if (target instanceof Player player) {
            player.getCooldowns().addCooldown(Items.SHIELD, FIRE_AXE_DISABLE_TICKS);
            player.stopUsingItem();
            player.level().broadcastEntityEvent(player, (byte) 30);
        } else if (target instanceof EntityDragonBase dragon) {
            DragonShield.disable(dragon, FIRE_AXE_DISABLE_TICKS);
        }
    }

    /** The matched fire-axe hit owns the disable duration instead of the generic axe path. */
    public static boolean handlesAxeDisable(EntityDragonBase defender, LivingEntity attacker) {
        Attempt attempt = ATTEMPT.get();
        return attempt != null && attempt.fireAxe && attempt.defender == defender
                && attempt.source.getDirectEntity() == attacker && attempt.block != null
                && !attempt.block.isCanceled() && attempt.block.getBlockedDamage() > 0
                && defender.getUseItem() == attempt.shield;
    }

    private static boolean canBreakShield(EntityDragonBase attacker, LivingEntity target) {
        if (target instanceof Player player) {
            if (player.isCreative() || player.isSpectator()) return false;
            if (attacker.getOwner() instanceof Player owner && (attacker.getServer() == null
                    || !attacker.getServer().isPvpAllowed() || !owner.canHarmPlayer(player))) return false;
        } else if (!(target instanceof EntityDragonBase dragon) || !DragonShield.isRaised(dragon)) return false;
        return !CompanionRelations.isAlly(attacker, target);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onShieldBlock(ShieldBlockEvent event) {
        Attempt attempt = ATTEMPT.get();
        if (attempt == null || event.getEntity() != attempt.defender || event.getDamageSource() != attempt.source) return;
        ItemStack shield = attempt.defender.getUseItem();
        if (attempt.fireAxe) {
            if (!shield.is(Items.SHIELD)) return;
            attempt.block = event;
            attempt.shield = shield;
            if (!event.isCanceled() && event.getBlockedDamage() > 0) event.setShieldTakesDamage(false);
            return;
        }
        if (attempt.defender instanceof Player ? shield.canPerformAction(ToolActions.SHIELD_BLOCK)
                : DragonHands.accepts(DragonHands.OFF, shield)) {
            attempt.block = event;
            attempt.shield = shield;
        }
    }
}
