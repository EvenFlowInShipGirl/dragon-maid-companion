package com.example.dragonmaid.combat;

import com.example.dragonmaid.entity.ModEntities;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.misc.IafDamageRegistry;
import com.github.alexthe666.iceandfire.entity.EntityDragonLightningCharge;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** A small, tracked IAF lightning projectile. Its explosion affects exposed enemies only. */
public final class MiniatureLightningCharge extends EntityDragonLightningCharge {
    private static final EntityDataAccessor<Boolean> LARGE =
            SynchedEntityData.defineId(MiniatureLightningCharge.class, EntityDataSerializers.BOOLEAN);
    private int stage, life;
    private float damage;
    private double remaining;

    public MiniatureLightningCharge(EntityType<? extends MiniatureLightningCharge> type, Level level) {
        super(type, level);
    }

    static void launch(EntityDragonBase dragon, Vec3 origin, Vec3 direction) {
        MiniatureLightningCharge shot = new MiniatureLightningCharge(ModEntities.MINI_LIGHTNING.get(), dragon.level());
        shot.setOwner(dragon);
        shot.setPos(origin);
        shot.stage = dragon.getDragonStage();
        shot.entityData.set(LARGE, shot.stage >= 5);
        shot.damage = MiniatureCombat.damage(dragon);
        shot.remaining = MiniatureBalance.range.get();
        shot.setDeltaMovement(direction.scale(MiniatureBalance.boltSpeed.get()));
        if (dragon.level().addFreshEntity(shot)) {
            LivingSealCombat.rememberShot(dragon, shot);
            MiniatureBreathSounds.launch(dragon, origin);
        }
    }

    public boolean enhanced() { return entityData.get(LARGE); }
    public double blastRadius() { return enhanced() ? Math.max(MiniatureBalance.elderRadius.get(), MiniatureBalance.boltRadius.get())
            : MiniatureBalance.boltRadius.get(); }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(LARGE, false);
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (LARGE.equals(key)) refreshDimensions();
    }

    @Override public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(enhanced() ? 0.48F : 0.28F, enhanced() ? 0.48F : 0.28F);
    }

    @Override public void tick() {
        if (!level().isClientSide) {
            if (++life > Math.ceil(MiniatureBalance.range.get() / MiniatureBalance.boltSpeed.get()) + 2
                    || remaining <= 0.0001 || !(getOwner() instanceof EntityDragonBase owner)
                    || !owner.isAlive() || owner.isModelDead()) { discard(); return; }
            double step = getDeltaMovement().length();
            if (step > remaining) setDeltaMovement(getDeltaMovement().scale(remaining / step));
            remaining -= Math.min(step, remaining);
        }
        super.tick();
    }

    @Override protected float getInertia() { return 1F; }
    @Override protected ParticleOptions getTrailParticle() { return ParticleTypes.ELECTRIC_SPARK; }

    @Override protected boolean canHitMob(Entity candidate) {
        return getOwner() instanceof EntityDragonBase dragon && candidate instanceof LivingEntity living
                && HumanoidTargetGoal.isEnemy(dragon, living);
    }

    @Override protected void onHit(HitResult hit) {
        if (isRemoved() || !(level() instanceof ServerLevel level) || hit.getType() == HitResult.Type.MISS) return;
        Vec3 center = contactPoint(hit).subtract(getDeltaMovement().normalize().scale(0.04));
        double radius = blastRadius();
        if (getOwner() instanceof EntityDragonBase dragon && dragon.isAlive() && !dragon.isModelDead()) {
            for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class,
                    new AABB(center, center).inflate(radius), target -> HumanoidTargetGoal.isEnemy(dragon, target))) {
                AABB box = enemy.getBoundingBox();
                Vec3 sample = box.contains(center) ? center : box.clip(center, box.getCenter()).orElse(box.getCenter());
                if (center.distanceToSqr(sample) <= radius * radius && MiniatureCombat.clear(dragon, center, box.getCenter())
                        && LivingSealCombat.hit(dragon, LivingSealCombat.shot(this),
                                () -> enemy.hurt(IafDamageRegistry.causeDragonLightningDamage(dragon), damage))) {
                    // Native lightning pushes away from its dragon. The small charge has a lighter impulse.
                    enemy.knockback(enhanced() ? 0.65 : 0.4, dragon.getX() - enemy.getX(), dragon.getZ() - enemy.getZ());
                }
            }
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z, enhanced() ? 28 : 13,
                radius / 4, radius / 4, radius / 4, 0.12);
        level.sendParticles(ParticleTypes.FLASH, center.x, center.y, center.z, 1, 0, 0, 0, 0);
        if (!isSilent() && getOwner() instanceof EntityDragonBase dragon)
            MiniatureBreathSounds.impact(dragon, center, enhanced() ? 0.8F : 0.55F);
        discard();
    }

    private Vec3 contactPoint(HitResult hit) {
        if (!(hit instanceof EntityHitResult entityHit)) return hit.getLocation();
        // ProjectileUtil's moving-projectile overload drops the intersection and supplies
        // EntityHitResult(entity): its location is the victim's feet, not the contact point.
        // Reuse the same 0.3 collision expansion and this tick's segment. In particular,
        // an upward shot must not move the explosion center underneath the victim's floor.
        Vec3 from = position();
        AABB bounds = entityHit.getEntity().getBoundingBox().inflate(0.3F);
        return bounds.contains(from) ? from
                : bounds.clip(from, from.add(getDeltaMovement())).orElse(hit.getLocation());
    }

    @Override public void addAdditionalSaveData(CompoundTag nbt) {
        super.addAdditionalSaveData(nbt);
        nbt.putInt("ShotStage", stage);
        nbt.putFloat("ShotDamage", damage);
        nbt.putInt("ShotLife", life);
        nbt.putDouble("ShotRemaining", remaining);
    }
    @Override public void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        stage = nbt.getInt("ShotStage");
        entityData.set(LARGE, stage >= 5);
        damage = nbt.getFloat("ShotDamage");
        life = nbt.getInt("ShotLife");
        remaining = nbt.getDouble("ShotRemaining");
    }
}
