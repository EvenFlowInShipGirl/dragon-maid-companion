package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Adjusts the one native hurt impulse instead of adding a second knockback. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class TailSweepKnockback {
    static final float ORDINARY = 1.5F, ARMED = 1.75F, WATERFOWL = 2F;
    private static final ThreadLocal<Attempt> ATTEMPT = new ThreadLocal<>();
    private static final class Attempt {
        final LivingEntity victim;
        final float multiplier;
        boolean adjusted;
        Attempt(LivingEntity victim, float multiplier) {
            this.victim = victim;
            this.multiplier = multiplier;
        }
    }

    private TailSweepKnockback() {}

    public static boolean hurt(LivingEntity victim, DamageSource source, float damage) {
        return hurt(victim, source, damage, ORDINARY);
    }

    static boolean hurt(LivingEntity victim, DamageSource source, float damage, float multiplier) {
        Attempt previous = ATTEMPT.get();
        ATTEMPT.set(new Attempt(victim, multiplier));
        try {
            return victim.hurt(source, damage);
        } finally {
            if (previous == null) ATTEMPT.remove();
            else ATTEMPT.set(previous);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void knockback(LivingKnockBackEvent event) {
        Attempt attempt = ATTEMPT.get();
        if (attempt == null || attempt.adjusted || event.getEntity() != attempt.victim) return;
        attempt.adjusted = true;
        // Retain native resistance, direction, and cancellation by other event listeners.
        event.setStrength(event.getStrength() * attempt.multiplier);
    }
}
