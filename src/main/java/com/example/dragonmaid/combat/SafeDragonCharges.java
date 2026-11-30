package com.example.dragonmaid.combat;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Original entities, models and flight with a persistent, entity-only impact policy. */
public final class SafeDragonCharges {
    private static final String SAFE = "DragonMaidSafeCharge";
    private static final String AGE = "DragonMaidChargeAge";
    public static final int MAX_AGE_TICKS = 160;
    private SafeDragonCharges() {}

    public static boolean isSafe(EntityDragonCharge charge) { return charge.getPersistentData().getBoolean(SAFE); }

    public static EntityDragonCharge launch(EntityDragonBase dragon, LivingEntity target) {
        if (!HumanoidTargetGoal.isEnemy(dragon, target) || !dragon.hasLineOfSight(target)) return null;
        return launch(dragon, target.getBoundingBox().getCenter());
    }

    static EntityDragonCharge launch(EntityDragonBase dragon, Vec3 aim) {
        if (!(dragon.level() instanceof ServerLevel level) || !DragonForms.isHumanoid(dragon)
                || dragon.getDragonStage() < 5) return null;
        Vec3 origin = dragon.getEyePosition();
        Vec3 direction = aim.subtract(origin).normalize();
        if (direction.lengthSqr() < 0.5) return null;
        EntityDragonCharge charge = dragon instanceof EntityIceDragon
                ? new EntityDragonIceCharge(IafEntityRegistry.ICE_DRAGON_CHARGE.get(), level, dragon, direction.x, direction.y, direction.z)
                : dragon instanceof EntityLightningDragon
                ? new EntityDragonLightningCharge(IafEntityRegistry.LIGHTNING_DRAGON_CHARGE.get(), level, dragon, direction.x, direction.y, direction.z)
                : new EntityDragonFireCharge(IafEntityRegistry.FIRE_DRAGON_CHARGE.get(), level, dragon, direction.x, direction.y, direction.z);
        charge.setPos(origin);
        charge.setDeltaMovement(direction.scale(0.65));
        charge.getPersistentData().putBoolean(SAFE, true);
        charge.getPersistentData().putInt("DragonMaidChargeStage", dragon.getDragonStage());
        charge.getPersistentData().putFloat("DragonMaidChargeBreathMultiplier", DragonAccessories.breathDamageMultiplier(dragon));
        if (!level.addFreshEntity(charge)) return null;
        LivingSealCombat.rememberShot(dragon, charge);
        BreathAnimationSync.shot(dragon, com.example.dragonmaid.animation.BreathState.BALL);
        return charge;
    }

    public static void age(EntityDragonCharge charge) {
        if (charge.level().isClientSide || !isSafe(charge)) return;
        int age = charge.getPersistentData().getInt(AGE) + 1;
        charge.getPersistentData().putInt(AGE, age);
        // Expiry is removal only: no extra area scan, damage, particles or explosion packet.
        if (age >= MAX_AGE_TICKS) charge.discard();
    }

    public static void impact(EntityDragonCharge charge, HitResult hit) {
        if (!(charge.level() instanceof ServerLevel level) || hit.getType() == HitResult.Type.MISS) return;
        // Shift off the wall surface so the near side can be hit while the far side remains protected.
        Vec3 center = hit.getLocation().subtract(charge.getDeltaMovement().normalize().scale(0.05));
        if (charge.getOwner() instanceof EntityDragonBase dragon && dragon.isAlive() && !dragon.isModelDead()) {
            int stage = charge.getPersistentData().getInt("DragonMaidChargeStage");
            var data = charge.getPersistentData();
            float bonus = data.contains("DragonMaidChargeBreathMultiplier")
                    ? data.getFloat("DragonMaidChargeBreathMultiplier") : DragonAccessories.breathDamageMultiplier(dragon);
            for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(3),
                    entity -> HumanoidTargetGoal.isEnemy(dragon, entity))) {
                if (enemy.getBoundingBox().getCenter().distanceToSqr(center) > 9) continue;
                if (level.clip(new ClipContext(center, enemy.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, charge)).getType() != HitResult.Type.MISS) continue;
                LivingSealCombat.hit(dragon, LivingSealCombat.shot(charge),
                        () -> HumanoidCombat.damage(dragon, enemy, stage, charge.getDamage() * stage * bonus));
            }
        }
        impactParticles(level, charge, center);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1F, 0.95F);
        charge.discard();
    }

    private static void impactParticles(ServerLevel level, EntityDragonCharge charge, Vec3 center) {
        boolean ice = charge instanceof EntityDragonIceCharge;
        boolean lightning = charge instanceof EntityDragonLightningCharge;
        ParticleOptions primary = ice ? ParticleTypes.SNOWFLAKE
                : lightning ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.FLAME;
        ParticleOptions accent = ice ? new DustParticleOptions(new Vector3f(0.45F, 0.8F, 1F), 1.8F)
                : lightning ? new DustParticleOptions(new Vector3f(0.7F, 0.4F, 1F), 1.8F) : ParticleTypes.LARGE_SMOKE;
        level.sendParticles(primary, center.x, center.y, center.z, 48, 1.1, 1.1, 1.1, 0.2);
        level.sendParticles(accent, center.x, center.y, center.z, 24, 1.4, 1.4, 1.4, 0.06);
        // A broad shell and ring communicate the existing three-block blast; these have no terrain effects.
        for (int i = 0; i < 48; i++) {
            double y = 1 - 2 * (i + 0.5) / 48;
            double radius = Math.sqrt(1 - y * y);
            double angle = i * 2.399963229728653;
            double x = Math.cos(angle) * radius;
            double z = Math.sin(angle) * radius;
            level.sendParticles(primary, center.x + x * 1.5, center.y + y * 1.5, center.z + z * 1.5,
                    0, x * 0.4, y * 0.4, z * 0.4, 1);
        }
        for (int i = 0; i < 40; i++) {
            double angle = i * Math.PI * 2 / 40;
            level.sendParticles(primary, center.x + Math.cos(angle) * 2.6, center.y, center.z + Math.sin(angle) * 2.6,
                    0, Math.cos(angle) * 0.18, 0.03, Math.sin(angle) * 0.18, 1);
        }
        if (lightning) level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 16, 0.7, 0.7, 0.7, 0.25);
    }
}
