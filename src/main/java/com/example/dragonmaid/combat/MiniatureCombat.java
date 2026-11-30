package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.MiniatureForm;
import com.example.dragonmaid.network.DragonNetwork;
import com.example.dragonmaid.network.BreathWaveMessage;
import com.example.dragonmaid.network.BreathImpactMessage;
import com.github.alexthe666.iceandfire.IafConfig;
import com.github.alexthe666.iceandfire.entity.*;
import com.github.alexthe666.iceandfire.entity.props.EntityDataProvider;
import com.github.alexthe666.iceandfire.misc.IafDamageRegistry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.WeakHashMap;

/** Native dragon-form combat only. Times and powers are initial balance settings in ticks/blocks. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class MiniatureCombat {
    private static final Map<EntityDragonBase, Aim> AIMS = new WeakHashMap<>();
    private static final class Aim {
        UUID target;
        long shotAt, readyAt, pounceAt;
        boolean followUp;
        void cancel() { target = null; followUp = false; }
    }
    private MiniatureCombat() {}

    @SubscribeEvent public static void livingTick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity() instanceof EntityDragonBase dragon && dragon.level() instanceof ServerLevel level)
            tick(dragon, level);
    }

    public static void tick(EntityDragonBase dragon, ServerLevel level) {
        MiniaturePounce.tick(dragon);
        if (MiniaturePounce.isPouncing(dragon)) {
            Aim aim = AIMS.get(dragon);
            if (aim != null) aim.cancel();
            return;
        }
        if (!MiniatureForm.isMatureMini(dragon) || dragon.isNoAi() || dragon.isSleeping()
                || dragon.burningTarget != null) {
            AIMS.remove(dragon);
            return;
        }
        LivingEntity target;
        double range = MiniatureBalance.range.get();
        boolean perched = dragon.isPassenger();
        if (perched && dragon.getVehicle() instanceof Player carrier && dragon.isOwnedBy(carrier)) {
            target = MiniatureShoulder.target(dragon, range);
        } else if (perched || dragon.getCommand() == 1) {
            AIMS.remove(dragon);
            return;
        } else if (dragon.getControllingPassenger() instanceof Player rider) {
            target = dragon.isStriking() ? firstEnemy(dragon, rider.getEyePosition(),
                    rider.getEyePosition().add(rider.getLookAngle().scale(range))) : null;
        } else {
            target = dragon.getTarget();
        }
        long now = level.getGameTime();
        if (target == null || !HumanoidTargetGoal.isEnemy(dragon, target) || dragon.distanceToSqr(target) > range * range) {
            Aim old = AIMS.get(dragon);
            if (old != null) {
                old.cancel();
                if (now >= old.readyAt && now >= old.pounceAt) AIMS.remove(dragon);
            }
            return;
        }
        Aim aim = AIMS.computeIfAbsent(dragon, ignored -> new Aim());
        double pounceRange = MiniatureBalance.pounceRange.get();
        if (!perched && dragon.getControllingPassenger() == null && dragon.distanceToSqr(target) <= pounceRange * pounceRange) {
            aim.cancel();
            if (dragon.onGround() && !dragon.isFlying() && !dragon.isHovering()) {
                // An existing attack roll can predate the charm or have come from flight.
                if (dragon.groundAttack == IafDragonAttacks.Ground.FIRE) dragon.groundAttack = IafDragonAttacks.Ground.WING_BLAST;
                if (now >= aim.pounceAt && MiniaturePounce.tryStart(dragon, target))
                    aim.pounceAt = now + MiniatureBalance.pounceCooldown.get();
            }
            return;
        }
        if (now < aim.readyAt) return;
        Vec3 origin = dragon.getHeadPosition();
        Vec3 point = target.getBoundingBox().getCenter();
        if (!clear(dragon, dragon.getEyePosition(), origin) || !clear(dragon, origin, point)) {
            aim.cancel();
            return;
        }
        dragon.getLookControl().setLookAt(target, 60, 45);
        if (!target.getUUID().equals(aim.target)) {
            aim.target = target.getUUID();
            aim.followUp = false;
            aim.shotAt = now + MiniatureBalance.windup.get();
            if (dragon.getAnimation() == EntityDragonBase.NO_ANIMATION) dragon.setAnimation(EntityDragonBase.ANIMATION_FIRECHARGE);
        }
        if (now < aim.shotAt) {
            if ((aim.shotAt - now) % 6 == 0) level.sendParticles(element(dragon), origin.x, origin.y, origin.z,
                    3, 0.08, 0.08, 0.08, 0.012);
            return;
        }
        fire(dragon, level, origin, point);
        if (dragon.getDragonStage() >= 4 && !aim.followUp) {
            aim.followUp = true;
            aim.shotAt = now + MiniatureBalance.betweenShots.get();
        } else {
            aim.cancel();
            aim.readyAt = now + BoneSealCombat.recoveryTicks(dragon,
                    DragonAccessories.breathRecoveryTicks(dragon, MiniatureBalance.recovery.get()));
        }
    }

    static void fire(EntityDragonBase dragon, ServerLevel level, Vec3 origin, Vec3 point) {
        Vec3 direction = point.subtract(origin).normalize();
        if (direction.lengthSqr() < 0.5) return;
        int stage = dragon.getDragonStage();
        if (dragon instanceof EntityLightningDragon) {
            MiniatureLightningCharge.launch(dragon, origin, direction);
            return;
        }
        MiniatureBreathSounds.launch(dragon, origin);
        var attack = LivingSealCombat.beginAttack(dragon);
        Vec3 desiredEnd = origin.add(direction.scale(MiniatureBalance.range.get()));
        var blockHit = level.clip(new ClipContext(origin, desiredEnd, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, dragon));
        Vec3 end = blockHit.getLocation();
        LivingEntity hit = firstEnemy(dragon, origin, end);
        if (hit != null) {
            end = hit.getBoundingBox().clip(origin, end).orElse(origin);
            elementalHit(dragon, hit, stage, attack);
        }
        if (hit != null || blockHit.getType() == HitResult.Type.BLOCK)
            MiniatureBreathSounds.impact(dragon, end, 0.55F);
        boolean ice = dragon instanceof EntityIceDragon;
        var beam = new BreathFan(origin, direction, Math.max(0.1, origin.distanceTo(end)), 0,
                BreathProfile.forDragon(dragon).speed());
        DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon),
                new BreathWaveMessage(level.dimension().location(), beam, ice, level.getGameTime()));
        if (hit != null) {
            long shotId = ((long)dragon.getId() << 32) ^ level.getGameTime();
            DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon),
                    new BreathImpactMessage(level.dimension().location(), shotId, level.getGameTime(),
                            ice, List.of(end)));
        }
    }

    private static void elementalHit(EntityDragonBase dragon, LivingEntity hit, int stage, LivingSealCombat.Attack attack) {
        // The trace already used the humanoid hostility predicate. IAF's native
        // destruction manager applies these durations to a fire/ice stream hit.
        boolean ice = dragon instanceof EntityIceDragon;
        DamageSource source = ice ? IafDamageRegistry.causeDragonIceDamage(dragon) : IafDamageRegistry.causeDragonFireDamage(dragon);
        if (!LivingSealCombat.hit(dragon, attack, () -> hit.hurt(source, damage(dragon)))) return;
        if (ice) {
            EntityDataProvider.getCapability(hit).ifPresent(data -> {
                if (data.frozenData != null) data.frozenData.setFrozen(hit, stage * 50);
            });
            hit.setTicksFrozen(Math.max(hit.getTicksFrozen(), hit.getTicksRequiredToFreeze() + stage * 20));
        } else {
            hit.setSecondsOnFire(5 + 5 * stage);
            if (DragonCombatAccessories.fireFang(dragon)) DragonCombatAccessories.poison(hit, dragon);
        }
    }

    public static float damage(EntityDragonBase dragon) {
        double growth = com.example.dragonmaid.data.CompanionGrowth.growthFraction(dragon);
        float bonus = DragonAccessories.breathDamageMultiplier(dragon);
        if (dragon instanceof EntityLightningDragon) {
            // Relative to IAF's fifth-stage charge damage (configured base × 5).
            return (float)(IafConfig.dragonAttackDamageLightning * 5
                    * Math.min(0.95, MiniatureBalance.lightningBase.get() + MiniatureBalance.lightningGrowth.get() * growth) * bonus);
        }
        double nativeDamage = dragon instanceof EntityIceDragon ? IafConfig.dragonAttackDamageIce : IafConfig.dragonAttackDamageFire;
        return (float)(nativeDamage * dragon.getDragonStage()
                * (MiniatureBalance.breathMultiplier.get() + MiniatureBalance.breathGrowth.get() * growth) * bonus);
    }

    private static ParticleOptions element(EntityDragonBase dragon) {
        return dragon instanceof EntityLightningDragon ? ParticleTypes.ELECTRIC_SPARK
                : dragon instanceof EntityIceDragon ? ParticleTypes.SNOWFLAKE : ParticleTypes.FLAME;
    }

    static boolean clear(EntityDragonBase dragon, Vec3 from, Vec3 to) {
        return dragon.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, dragon)).getType() == HitResult.Type.MISS;
    }

    private static LivingEntity firstEnemy(EntityDragonBase dragon, Vec3 from, Vec3 to) {
        LivingEntity first = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (LivingEntity living : dragon.level().getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(0.2),
                other -> HumanoidTargetGoal.isEnemy(dragon, other))) {
            AABB bounds = living.getBoundingBox();
            Vec3 point = bounds.contains(from) ? from : bounds.clip(from, to).orElse(null);
            if (point != null && from.distanceToSqr(point) < nearest) {
                nearest = from.distanceToSqr(point);
                first = living;
            }
        }
        return first;
    }
}
