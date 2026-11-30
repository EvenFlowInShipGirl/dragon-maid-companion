package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.DragonAccessoryBehavior;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.ForgeEventFactory;
import com.example.dragonmaid.compat.CompanionRelations;

/** Human-form battle cry: native sound/animation, explicit ally/enemy filters, persistent cooldown. */
public final class HumanoidRoar {
    private static final String NEXT_ROAR = "DragonMaidNextRoar";
    private HumanoidRoar() {}

    public static boolean isRoaring(EntityDragonBase dragon) {
        return (dragon.getAnimation() == EntityDragonBase.ANIMATION_ROAR
                || dragon.getAnimation() == EntityDragonBase.ANIMATION_EPIC_ROAR) && dragon.getAnimationTick() < 20;
    }

    /** Called only when Ice and Fire has started a new native roar. */
    public static void onNativeRoar(EntityDragonBase dragon) {
        if (!(dragon instanceof EntityLightningDragon lightning) || !(dragon.level() instanceof ServerLevel level)
                || DragonForms.isHumanoid(dragon) || !dragon.isTame() || dragon.getDragonStage() < 4
                || !dragon.isAlive() || dragon.isModelDead() || dragon.isSleeping() || dragon.isOrderedToSit()
                || dragon.isPassenger() || dragon.isNoAi()
                || DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() < 3) return;
        long now = level.getGameTime();
        LivingEntity target = dragon.getTarget();
        double radius = dragon.getDragonStage() >= 5 ? 16 : 12;
        if (dragon.getPersistentData().getLong(NEXT_ROAR) > now || target == null
                || !HumanoidTargetGoal.isEnemy(dragon, target) || dragon.distanceToSqr(target) > radius * radius
                || !dragon.hasLineOfSight(target)) return;
        dragon.getPersistentData().putLong(NEXT_ROAR, now + DragonMaidConfig.ROAR_COOLDOWN.get());
        strikeWithRoar(level, lightning);
    }

    public static void tryRoar(EntityDragonBase dragon) {
        if (!(dragon.level() instanceof ServerLevel level) || !DragonForms.isHumanoid(dragon)
                || TailSweepSync.isBusy(dragon)
                || !dragon.isTame() || !dragon.isAlive() || dragon.isModelDead() || dragon.getDragonStage() < 4
                || dragon.isOrderedToSit() || dragon.isSleeping() || dragon.isPassenger() || dragon.isNoAi()
                || EntityGorgon.isStoneMob(dragon)) return;
        long now = level.getGameTime();
        if (dragon.getPersistentData().getLong(NEXT_ROAR) > now) return;
        LivingEntity target = dragon.getTarget();
        double radius = dragon.getDragonStage() >= 5 ? 16 : 12;
        if (target == null || !HumanoidTargetGoal.isEnemy(dragon, target)
                || dragon.distanceToSqr(target) > radius * radius || !dragon.hasLineOfSight(target)) return;
        dragon.getPersistentData().putLong(NEXT_ROAR, now + DragonMaidConfig.ROAR_COOLDOWN.get());
        dragon.setAnimation(dragon.getDragonStage() >= 5 ? EntityDragonBase.ANIMATION_EPIC_ROAR : EntityDragonBase.ANIMATION_ROAR);
        dragon.setAnimationTick(0);
        dragon.playSound(dragon.getRoarSound(), 1.5F, dragon.getVoicePitch());
        int duration = dragon.getDragonStage() >= 5 ? 300 : 200;
        boolean enhanced = DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.ROAR_MAJESTY);
        if (enhanced) duration = Math.round(duration * 1.25F);
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, dragon.getBoundingBox().inflate(radius),
                e -> e != dragon && e.isAlive() && dragon.distanceToSqr(e) <= radius * radius && dragon.hasLineOfSight(e))) {
            if (isAlly(dragon, living)) {
                living.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration, enhanced ? 1 : 0));
            } else if (HumanoidTargetGoal.isEnemy(dragon, living)
                    && !(living instanceof EntityDragonBase other && other.getDragonStage() >= dragon.getDragonStage())
                    && !living.getItemBySlot(EquipmentSlot.HEAD).is(IafItemRegistry.EARPLUGS.get())) {
                living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration, enhanced ? 1 : 0));
            }
        }
        var mouth = dragon.getEyePosition();
        level.sendParticles(ParticleTypes.POOF, mouth.x, mouth.y, mouth.z, 16, 0.35, 0.2, 0.35, 0.12);
        if (dragon instanceof EntityLightningDragon lightning
                && DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() >= 3) strikeWithRoar(level, lightning);
    }

    private static void strikeWithRoar(ServerLevel level, EntityLightningDragon dragon) {
        var bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return;
        var center = dragon.position();
        bolt.moveTo(center);
        bolt.setVisualOnly(true);
        if (!level.addFreshEntity(bolt)) return;
        // Ice and Fire heals a lightning dragon struck by this damage type and grants brief fire resistance.
        if (!ForgeEventFactory.onEntityStruckByLightning(dragon, bolt))
            dragon.hurt(dragon.damageSources().lightningBolt(), bolt.getDamage());
        var strike = new AABB(center.x - 3, center.y - 3, center.z - 3,
                center.x + 3, center.y + 9, center.z + 3);
        for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class, strike,
                living -> !living.fireImmune() && HumanoidTargetGoal.isEnemy(dragon, living))) {
            if (!ForgeEventFactory.onEntityStruckByLightning(enemy, bolt)) enemy.setSecondsOnFire(8);
        }
    }

    private static boolean isAlly(EntityDragonBase dragon, LivingEntity living) {
        return CompanionRelations.isAlly(dragon, living);
    }
}
