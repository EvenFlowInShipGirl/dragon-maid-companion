package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.DragonAccessoryBehavior;
import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.compat.CompanionRelations;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.citadel.animation.AnimationEvent;
import com.github.alexthe666.citadel.animation.AnimationHandler;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Shared hit helpers for native and humanoid attacks; nothing is scanned per tick. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class DragonCombatAccessories {
    private static final float FANG_LIFE_STEAL = 0.2F;
    private record MeleeAttempt(EntityDragonBase dragon, LivingEntity victim, DamageSource source,
                                float lifeStealRate, boolean fireAxe) {}
    private static final ThreadLocal<MeleeAttempt> MELEE = new ThreadLocal<>();
    private DragonCombatAccessories() {}

    public static boolean wild(EntityDragonBase dragon) {
        return DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.WILD_RHYTHM);
    }

    public static float meleeMultiplier(EntityDragonBase dragon) {
        if (!DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.MELEE_DAMAGE)) return 1F;
        return DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.CLAW_SWEEP) ? 1.15F : 1.10F;
    }

    public static float tailMultiplier(EntityDragonBase dragon) {
        return dragon instanceof EntityIceDragon && DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.ICE_TAIL)
                ? 1.40F : 1F;
    }

    public static double clawRadius(EntityDragonBase dragon, double base) {
        return DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.CLAW_SWEEP) ? base * 1.2 : base;
    }

    @SubscribeEvent
    public static void nativeMeleeRecovery(AnimationEvent.Tick<?> event) {
        var animation = event.getAnimation();
        if (animation != EntityDragonBase.ANIMATION_BITE && animation != EntityDragonBase.ANIMATION_TAILWHACK) return;
        // Preserve all of IAF's hit ticks and trim the recovery after the damage window.
        int endOfHits = animation == EntityDragonBase.ANIMATION_BITE ? 25 : 30;
        int shortened = endOfHits + (int) Math.ceil((animation.getDuration() - endOfHits) * .8);
        if (event.getTick() >= shortened && event.getEntity() instanceof EntityDragonBase dragon
                && !dragon.level().isClientSide && !DragonForms.isHumanoid(dragon) && wild(dragon)) {
            AnimationHandler.INSTANCE.sendAnimationMessage(dragon, EntityDragonBase.NO_ANIMATION);
            dragon.setAnimationTick(0);
        }
    }

    /** Entry point after vanilla's actual health write, shared with thorn reflection. */
    public static void onActualHealthLoss(LivingEntity victim, DamageSource source, float previous) {
        MeleeAttempt attempt = MELEE.get();
        if (attempt == null || attempt.lifeStealRate == 0 || attempt.victim != victim || attempt.source != source) return;
        float loss = Math.max(0F, previous - Math.max(0F, victim.getHealth()));
        EntityDragonBase dragon = attempt.dragon;
        if (loss > 0 && dragon.isAlive() && !dragon.isModelDead() && !dragon.isRemoved())
            dragon.heal(loss * attempt.lifeStealRate);
    }

    private static float lifeStealRate(boolean fang, boolean primaryHit, boolean armed) {
        if (!fang) return 0F;
        if (primaryHit) return FANG_LIFE_STEAL;
        return armed ? 0F : FANG_LIFE_STEAL * 0.5F;
    }

    public static boolean melee(EntityDragonBase dragon, Entity victim, DamageSource source, float base, boolean tail) {
        return melee(dragon, victim, source, base, tail, false, true);
    }

    static boolean melee(EntityDragonBase dragon, Entity victim, DamageSource source, float base,
            boolean tail, boolean fireAxe, boolean primaryHit) {
        if (!(victim instanceof LivingEntity living) || dragon.level().isClientSide)
            return victim.hurt(source, base);
        if (CombatLists.protectedFrom(dragon, living)) return false;
        boolean own = dragon.isTame();
        boolean fang = own && dragon instanceof EntityFireDragon
                && DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.FIRE_FANG);
        float amount = own ? base * meleeMultiplier(dragon) * (tail ? tailMultiplier(dragon) : 1F) : base;
        MeleeAttempt previous = MELEE.get();
        boolean armedSecondary = fang && !primaryHit && !DragonHands.availableMainHand(dragon).isEmpty();
        MELEE.set(new MeleeAttempt(dragon, living, source, lifeStealRate(fang, primaryHit, armedSecondary), own && fireAxe));
        boolean success;
        try {
            if (tail) success = TailShieldBreak.hurt(dragon, living, source, () -> victim.hurt(source, amount));
            else if (own && fireAxe)
                success = TailShieldBreak.fireAxeHit(dragon, living, source, () -> victim.hurt(source, amount));
            else success = victim.hurt(source, amount);
        }
        finally { if (previous == null) MELEE.remove(); else MELEE.set(previous); }
        if (success && own) {
            if (fang) poison(living, dragon);
            if (tail && dragon instanceof EntityIceDragon
                    && DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.ICE_TAIL)) {
                freezeTail(living);
                living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 2), dragon);
                living.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 2), dragon);
            }
        }
        return success;
    }

    public static boolean humanoidTail(EntityDragonBase dragon, LivingEntity victim, DamageSource source, float base) {
        return humanoidTail(dragon, victim, source, base, true, false);
    }

    /** Dedicated tail knockback wrapper is retained rather than introducing a second impulse. */
    static boolean humanoidTail(EntityDragonBase dragon, LivingEntity victim, DamageSource source, float base,
            boolean primaryHit, boolean armedSweep) {
        return humanoidTail(dragon, victim, source, base, primaryHit, armedSweep,
                armedSweep ? TailSweepKnockback.ARMED : TailSweepKnockback.ORDINARY);
    }

    static boolean humanoidTail(EntityDragonBase dragon, LivingEntity victim, DamageSource source, float base,
            boolean primaryHit, boolean armedSweep, float knockbackMultiplier) {
        boolean own = dragon.isTame() && !CompanionRelations.isAlly(dragon, victim);
        boolean fang = own && dragon instanceof EntityFireDragon
                && DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.FIRE_FANG);
        MeleeAttempt previous = MELEE.get();
        // Normal tails count as unarmed. A jump sweep stays armed even if the weapon breaks on contact.
        float rate = lifeStealRate(fang, primaryHit, armedSweep);
        MELEE.set(new MeleeAttempt(dragon, victim, source, rate, false));
        boolean success;
        try { success = TailShieldBreak.hurt(dragon, victim, source,
                () -> TailSweepKnockback.hurt(victim, source,
                        own ? base * meleeMultiplier(dragon) * tailMultiplier(dragon) : base, knockbackMultiplier)); }
        finally { if (previous == null) MELEE.remove(); else MELEE.set(previous); }
        if (success && own) {
            if (fang) poison(victim, dragon);
            if (dragon instanceof EntityIceDragon && DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.ICE_TAIL)) {
                freezeTail(victim);
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 2), dragon);
                victim.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 2), dragon);
            }
        }
        return success;
    }

    public static boolean isFireAxeHit(LivingEntity victim, DamageSource source) {
        MeleeAttempt attempt = MELEE.get();
        return attempt != null && attempt.fireAxe && attempt.victim == victim && attempt.source == source;
    }

    /** Brief native IAF ice encasement on a successful hostile tail strike. */
    private static void freezeTail(LivingEntity victim) {
        if (!victim.isAlive() || victim instanceof EntityIceDragon) return;
        com.github.alexthe666.iceandfire.entity.props.EntityDataProvider.getCapability(victim)
                .ifPresent(data -> {
                    if (data.frozenData != null) data.frozenData.setFrozen(victim, Math.max(60, data.frozenData.frozenTicks));
                });
    }
    public static boolean fireFang(EntityDragonBase dragon) {
        return dragon instanceof EntityFireDragon && DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.FIRE_FANG);
    }

    public static void poison(LivingEntity target, EntityDragonBase dragon) {
        if (target.isAlive() && !CompanionRelations.isAlly(dragon, target))
            target.addEffect(new MobEffectInstance(MobEffects.POISON, 120, 1), dragon);
    }
}
