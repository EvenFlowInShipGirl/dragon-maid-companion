package com.example.dragonmaid.combat;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.item.CompanionBladeItem;
import com.github.alexthe666.iceandfire.entity.*;
import com.github.alexthe666.iceandfire.misc.IafDamageRegistry;
import com.github.alexthe666.iceandfire.misc.IafSoundRegistry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.WeakHashMap;

/** Entity-only attacks: no explosions, lightning entities, fire blocks or terrain conversions. */
public final class HumanoidCombat {
    public static final double PRIMARY_SAFETY_REACH = 5.0;
    private static final double WEAPON_REACH_BONUS = 1.0;
    private static final Map<EntityDragonBase, Integer> FORGE_SOUND_TICKS = new WeakHashMap<>();
    private HumanoidCombat() {}

    public static void stopBreath(EntityDragonBase dragon) {
        dragon.setBreathingFire(false);
        if (dragon instanceof EntityLightningDragon lightning) lightning.setHasLightningTarget(false);
    }

    /** Combat reach depends on growth stage, independently of the model's sex or height. */
    public static double clawReach(EntityDragonBase dragon) {
        return naturalClawReach(dragon) + (DragonHands.availableMainHand(dragon).isEmpty() ? 0 : WEAPON_REACH_BONUS)
                + SpecialWeapons.longswordExtraReach(dragon);
    }

    /** Tail reach stays independent of the equipped weapon. */
    public static double naturalClawReach(EntityDragonBase dragon) {
        return switch (dragon.getDragonStage()) {
            case 4 -> 2.3;
            case 5 -> 2.5;
            default -> 2.2;
        };
    }

    public static void claw(EntityDragonBase dragon, double reach) {
        // Immediate/legacy attacks still require ordinary reach, rather than acquiring a target at five blocks.
        claw(dragon, reach, dragon.getTarget(), DragonCombatAccessories.clawRadius(dragon, reach));
    }

    /** The committed primary has its own safety distance; incidental enemies still need the local sweep. */
    public static void claw(EntityDragonBase dragon, double reach, LivingEntity primary, double primaryReach) {
        if (TailSweepSync.isBusy(dragon) || !(dragon.level() instanceof ServerLevel level)) return;
        reach = DragonCombatAccessories.clawRadius(dragon, reach);
        ItemStack weapon = DragonHands.availableMainHand(dragon);
        double unarmed = dragon.getAttributeValue(Attributes.ATTACK_DAMAGE);
        double armed = armedDamage(unarmed, weapon);
        LivingEntity struck = null;
        var attack = LivingSealCombat.beginAttack(dragon);
        Vec3 forward = primary == null || primary.level() != level ? dragon.getLookAngle()
                : primary.position().subtract(dragon.position()).normalize();
        if (primary != null && HumanoidTargetGoal.isEnemy(dragon, primary)
                && GuardEscort.reachableTarget(dragon, primary) && dragon.distanceToSqr(primary) <= primaryReach * primaryReach
                && dragon.hasLineOfSight(primary) && LivingSealCombat.hit(dragon, attack,
                        () -> clawHit(dragon, primary, weapon, unarmed, armed, true, 1))) {
            struck = primary;
        }
        for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class,
                dragon.getBoundingBox().inflate(reach), e -> e != primary && HumanoidTargetGoal.isEnemy(dragon, e))) {
            Vec3 delta = enemy.position().subtract(dragon.position());
            if (delta.lengthSqr() > reach * reach || delta.normalize().dot(forward) < 0
                    || !GuardEscort.reachableTarget(dragon, enemy) || !dragon.hasLineOfSight(enemy)) continue;
            if (LivingSealCombat.hit(dragon, attack,
                    () -> clawHit(dragon, enemy, weapon, unarmed, armed, false, 1)) && struck == null) struck = enemy;
        }
        if (struck != null) applyWeaponHit(dragon, weapon, struck);
        if (SpecialWeapons.isLongsword(weapon)) BladeCombat.longswordSweepVisual(dragon, forward, reach);
        else level.sendParticles(ParticleTypes.SWEEP_ATTACK, dragon.getX() + forward.x,
                dragon.getY() + dragon.getBbHeight() * 0.55, dragon.getZ() + forward.z, 1, 0, 0, 0, 0);
    }

    /** Run the item's native on-hit effects and durability logic once per landed attack. */
    static void applyWeaponHit(EntityDragonBase dragon, ItemStack weapon, LivingEntity victim) {
        var hands = DragonHands.inventory(dragon);
        if (weapon.isEmpty() || hands.getItem(DragonHands.MAIN) != weapon) return;
        int before = weapon.getDamageValue();
        boolean handled = weapon.getItem().hurtEnemy(weapon, victim, dragon);
        if (!handled && weapon.isDamageableItem() && weapon.getDamageValue() == before) {
            // Data pack weapons may have durability but no native hit implementation.
            weapon.hurtAndBreak(1, dragon, owner -> owner.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        }
        hands.setChanged();
    }

    private static boolean clawHit(EntityDragonBase dragon, LivingEntity enemy, ItemStack weapon,
            double unarmed, double armed, boolean primaryHit, double multiplier) {
        double total = enchantedDamage(enemy, weapon, unarmed, armed);
        boolean fireAxe = SpecialWeapons.fireAxe(dragon, weapon);
        if (fireAxe) total *= SpecialWeapons.fireAxeDamageMultiplier(enemy.getMaxHealth());
        if (SpecialWeapons.isKatana(weapon)) total *= KatanaCharge.lightArmorMultiplier(enemy.getArmorValue());
        float damage = (float)Math.min(Float.MAX_VALUE, total * multiplier + CompanionBladeItem.undeadBonus(weapon, enemy));
        if (!DragonCombatAccessories.melee(dragon, enemy, dragon.damageSources().mobAttack(dragon), damage,
                false, fireAxe, primaryHit)) return false;
        if (SpecialWeapons.riptideIceTrident(dragon, weapon))
            com.github.alexthe666.iceandfire.entity.props.EntityDataProvider.getCapability(enemy).ifPresent(data -> {
                if (data.frozenData != null) data.frozenData.setFrozen(enemy, 60);
            });
        Vec3 delta = enemy.position().subtract(dragon.position());
        enemy.knockback(0.5 + dragon.getDragonStage() * 0.1, -delta.x, -delta.z);
        return true;
    }

    public static boolean thrownTrident(EntityDragonBase dragon, LivingEntity enemy, ItemStack weapon, DamageSource source) {
        double base = dragon.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float damage = (float)Math.min(Float.MAX_VALUE, enchantedDamage(enemy, weapon, base, armedDamage(base, weapon)));
        return DragonCombatAccessories.melee(dragon, enemy, source, damage, false);
    }

    private static double enchantedDamage(LivingEntity enemy, ItemStack weapon, double unarmed, double armed) {
        float enchantment = weapon.isEmpty() ? 0 : EnchantmentHelper.getDamageBonus(weapon, enemy.getMobType());
        return Math.max(unarmed, armed + (Float.isFinite(enchantment) ? enchantment : 0));
    }

    static boolean wingThrust(EntityDragonBase dragon, LivingEntity enemy, ItemStack weapon) {
        double base = dragon.getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (!LivingSealCombat.hit(dragon, LivingSealCombat.beginAttack(dragon),
                () -> clawHit(dragon, enemy, weapon, base, armedDamage(base, weapon), true, 2.0))) return false;
        applyWeaponHit(dragon, weapon, enemy);
        double lift = .48 * Math.max(0, 1 - enemy.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        Vec3 velocity = enemy.getDeltaMovement();
        if (lift > velocity.y) {
            enemy.setDeltaMovement(velocity.x, lift, velocity.z);
            enemy.hurtMarked = true;
        }
        return true;
    }

    /** IAF reserves its native hand slots. Apply this separate stack's modifiers only to a weapon strike. */
    static double armedDamage(double base, ItemStack weapon) {
        if (weapon.isEmpty()) return base;
        double added = 0, multipliedBase = 0, multipliedTotal = 1;
        for (var modifier : weapon.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE)) {
            double amount = modifier.getAmount();
            if (!Double.isFinite(amount)) continue;
            switch (modifier.getOperation()) {
                case ADDITION -> added += amount;
                case MULTIPLY_BASE -> multipliedBase += amount;
                case MULTIPLY_TOTAL -> multipliedTotal *= 1 + amount;
            }
        }
        double damage = (base + added) * (1 + multipliedBase) * multipliedTotal;
        return Double.isFinite(damage) ? Math.max(base, damage) : base;
    }

    public static void breath(EntityDragonBase dragon, LivingEntity target, boolean damageTick) {
        if (!(dragon instanceof EntityLightningDragon) && !BreathProfile.forDragon(dragon).canHit(dragon, target)) return;
        breath(dragon, target.getBoundingBox().getCenter(), damageTick);
    }

    static void breath(EntityDragonBase dragon, Vec3 aim, boolean damageTick) {
        breath(dragon, aim, damageTick, null);
    }

    static void breath(EntityDragonBase dragon, Vec3 aim, boolean damageTick, LivingSealCombat.Attack burst) {
        if (TailSweepSync.isBusy(dragon) || !(dragon.level() instanceof ServerLevel level)) return;
        BreathProfile profile = BreathProfile.forDragon(dragon);
        if (!(dragon instanceof EntityLightningDragon)) {
            if (damageTick) MovingBreaths.emit(dragon, aim, profile, burst);
            return;
        }
        Vec3 start = dragon.getEyePosition();
        Vec3 direction = aim.subtract(start).normalize();
        Vec3 desiredEnd = start.add(direction.scale(Math.min(profile.range(), start.distanceTo(aim) + 0.5)));
        Vec3 end = level.clip(new ClipContext(start, desiredEnd, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, dragon)).getLocation();
        if (dragon instanceof EntityLightningDragon lightning) {
            if (!dragon.isBreathingFire() || dragon.tickCount % 5 == 0)
                dragon.playSound(com.github.alexthe666.iceandfire.misc.IafSoundRegistry.LIGHTNINGDRAGON_BREATH, 2F, 1F);
            dragon.setBreathingFire(true);
            // RenderLightningDragon draws the original bolt after the living-model render,
            // even when ClientEvents replaces that model with our human. Reuse its synced
            // endpoint and renderer; never invoke the terrain-damaging stimulateFire method.
            lightning.setLightningTargetVec((float) end.x, (float) end.y, (float) end.z);
            lightning.setHasLightningTarget(true);
        }
        if (!damageTick) return;
        var attack = LivingSealCombat.sustainedBreath(dragon);
        double radius = 0.35; // Constant-width line, never a widening fire/ice fan.
        for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(radius),
                e -> HumanoidTargetGoal.isEnemy(dragon, e))) {
            AABB hitbox = enemy.getBoundingBox().inflate(radius);
            if ((!hitbox.contains(start) && hitbox.clip(start, end).isEmpty()) || !dragon.hasLineOfSight(enemy)) continue;
            LivingSealCombat.hit(dragon, attack, () -> damage(dragon, enemy, profile.stage()));
        }
    }

    /** Shared by instant lightning and moving fire/ice, including fronts remaining after a form change. */
    public static boolean damage(EntityDragonBase dragon, LivingEntity enemy, int stage) {
        return damage(dragon, enemy, stage, breathDamageAmount(dragon, stage));
    }

    public static float breathDamageAmount(EntityDragonBase dragon, int stage) {
        return stage * (dragon instanceof EntityLightningDragon ? 1.5F : 3F)
                * DragonAccessories.breathDamageMultiplier(dragon);
    }

    public static boolean damage(EntityDragonBase dragon, LivingEntity enemy, int stage, float amount) {
        return damage(dragon, enemy, stage, amount, DragonCombatAccessories.fireFang(dragon));
    }

    public static boolean damage(EntityDragonBase dragon, LivingEntity enemy, int stage, float amount, boolean poison) {
        if (!(dragon.level() instanceof ServerLevel) || !HumanoidTargetGoal.isEnemy(dragon, enemy)) return false;
        DamageSource source = dragon instanceof EntityIceDragon ? IafDamageRegistry.causeDragonIceDamage(dragon)
                : dragon instanceof EntityLightningDragon ? IafDamageRegistry.causeDragonLightningDamage(dragon)
                : IafDamageRegistry.causeDragonFireDamage(dragon);
        if (!enemy.hurt(source, amount * WildDragonCombat.humanoidBreathMultiplier(dragon, enemy))) return false;
        if (dragon instanceof EntityFireDragon) {
            enemy.setSecondsOnFire(stage);
            if (poison) DragonCombatAccessories.poison(enemy, dragon);
        }
        if (dragon instanceof EntityIceDragon) {
            com.github.alexthe666.iceandfire.entity.props.EntityDataProvider.getCapability(enemy)
                    .ifPresent(data -> data.frozenData.setFrozen(enemy, stage * 40));
            enemy.setTicksFrozen(Math.max(enemy.getTicksFrozen(), enemy.getTicksRequiredToFreeze() + stage * 20));
            enemy.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, stage * 40, 1));
        }
        return true;
    }

    /** The old focused stream is visual only; forge power never uses combat damage or terrain breath. */
    public static void forgeStream(EntityDragonBase dragon, Vec3 end) {
        if (!(dragon.level() instanceof ServerLevel level)) return;
        int interval = dragon instanceof EntityLightningDragon ? 7 : 5;
        if (dragon.tickCount % interval == 0
                && !Integer.valueOf(dragon.tickCount).equals(FORGE_SOUND_TICKS.get(dragon))) {
            FORGE_SOUND_TICKS.put(dragon, dragon.tickCount);
            dragon.playSound(dragon instanceof EntityLightningDragon ? IafSoundRegistry.LIGHTNINGDRAGON_BREATH
                    : dragon instanceof EntityIceDragon ? IafSoundRegistry.ICEDRAGON_BREATH
                    : IafSoundRegistry.FIREDRAGON_BREATH, 4F, 1F);
        }
        if (dragon instanceof EntityLightningDragon lightning) {
            dragon.setBreathingFire(true);
            lightning.setLightningTargetVec((float) end.x, (float) end.y, (float) end.z);
            lightning.setHasLightningTarget(true);
        } else {
            if (dragon.tickCount % 3 != 0) return;
            Vec3 start = com.example.dragonmaid.data.HumanoidWater.breathOrigin(dragon);
            ParticleOptions particle = dragon instanceof EntityIceDragon ? ParticleTypes.SNOWFLAKE : ParticleTypes.FLAME;
            int steps = Math.max(1, (int) Math.ceil(start.distanceTo(end) * 4));
            for (int i = 0; i <= steps; i++) {
                Vec3 pos = start.lerp(end, (double) i / steps);
                level.sendParticles(particle, pos.x, pos.y, pos.z, 1, 0.035, 0.035, 0.035, 0.001);
            }
        }
    }
}
