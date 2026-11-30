package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidWater;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityHydra;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.IafDragonAttacks;
import com.github.alexthe666.iceandfire.misc.IafDamageRegistry;
import com.github.alexthe666.iceandfire.misc.IafSoundRegistry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.Map;
import java.util.WeakHashMap;

/** Checks only the companion's owner and already assigned enemy. Neither form needs a new target search. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class KnowledgeSupport {
    public interface FireRiderAccess {
        boolean dragonmaid$hasFireRiderProtection();
        void dragonmaid$setFireRiderProtection(boolean learned);
    }

    private static final Map<EntityDragonBase, Long> LAST_BREATH = new WeakHashMap<>();
    private static ForgeConfigSpec.DoubleValue rescueRange, protectionRange;
    private static ForgeConfigSpec.IntValue breathCooldown, hydraFireSeconds, protectionTicks;

    private KnowledgeSupport() {}

    public static void configure(ForgeConfigSpec.Builder builder) {
        builder.push("knowledgeSupport");
        rescueRange = builder.comment("Maximum distance to extinguish a burning owner, with a clear breath path.")
                .translation("config.dragonmaid.knowledgeSupport.rescueRange").defineInRange("rescueRange", 12.0, 1.0, 48.0);
        protectionRange = builder.comment("Maximum distance for level-three elemental protection.")
                .translation("config.dragonmaid.knowledgeSupport.protectionRange").defineInRange("protectionRange", 16.0, 1.0, 48.0);
        breathCooldown = builder.comment("Minimum ticks between ice breaths used to extinguish the owner.")
                .translation("config.dragonmaid.knowledgeSupport.breathCooldownTicks").defineInRange("breathCooldownTicks", 40, 5, 400);
        hydraFireSeconds = builder.comment("Burn duration when knowledge II+ fire dragon breath damages a hydra. Normal combat range and cooldown; no extra hunger cost.")
                .translation("config.dragonmaid.knowledgeSupport.hydraFireSeconds").defineInRange("hydraFireSeconds", 20, 1, 600);
        protectionTicks = builder.comment("Duration of a level-three protection effect after it is granted.")
                .translation("config.dragonmaid.knowledgeSupport.protectionTicks").defineInRange("protectionTicks", 60, 21, 600);
        builder.pop();
    }

    @SubscribeEvent public static void tick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity() instanceof EntityDragonBase dragon && !dragon.level().isClientSide
                && Math.floorMod(dragon.tickCount + dragon.getId(), 5) == 0) assist(dragon);
    }

    public static void assist(EntityDragonBase dragon) {
        boolean ice = dragon instanceof EntityIceDragon;
        if ((!ice && !(dragon instanceof EntityFireDragon)) || !(dragon.level() instanceof ServerLevel level)
                || !dragon.isTame() || dragon.getOwnerUUID() == null || !dragon.isAlive() || dragon.isModelDead()
                || dragon.isRemoved() || dragon.isNoAi() || dragon.isSleeping()) return;
        int rank = DragonForms.state(dragon).dragonmaid$getKnowledgeLevel();
        if (rank < 2) return;
        if ((ice || rank >= 3) && dragon.getOwner() instanceof Player owner && owner.isAlive() && !owner.isSpectator()
                && !owner.isRemoved() && owner.level() == level) {
            double distance = dragon.distanceToSqr(owner);
            boolean ridingFireDragon = hasRiddenFireProtection(dragon, owner);
            if (ridingFireDragon) {
                // Give the rider time to get under the surface without taking the first lava hit.
                protect(owner, MobEffects.FIRE_RESISTANCE);
            } else if (rank >= 3 && within(distance, protectionRange)) {
                if (ice && owner.isEyeInFluid(FluidTags.WATER)) protect(owner, MobEffects.WATER_BREATHING);
                else if (!ice && (level.dimension().equals(Level.NETHER) || owner.isOnFire()))
                    protect(owner, MobEffects.FIRE_RESISTANCE);
            }
            if (ice && owner.isOnFire() && within(distance, rescueRange) && readyToBreathe(dragon, level)
                    && sendExtinguishingBreath(level, dragon, owner)) owner.clearFire();
        }
        if (!DragonForms.isHumanoid(dragon) && needsHydraFire(dragon, dragon.getTarget())
                && !dragon.isPassenger() && dragon.burningTarget == null
                && dragon.getAnimation() == com.github.alexthe666.citadel.animation.IAnimatedEntity.NO_ANIMATION) {
            // Select the native breath attack; IAF still owns its range, aim, windup and damage.
            dragon.groundAttack = IafDragonAttacks.Ground.FIRE;
            if (dragon.onGround()) dragon.usingGroundAttack = true;
            else if (dragon.isFlying() || dragon.isHovering()) dragon.airAttack = IafDragonAttacks.Air.SCORCH_STREAM;
        }
    }

    public static boolean hasRiddenFireProtection(EntityDragonBase dragon, Player rider) {
        return dragon instanceof FireRiderAccess fire && fire.dragonmaid$hasFireRiderProtection()
                && HumanoidFlight.validRider(dragon, rider);
    }

    /** No scan and no second skill timer: inspect only the current combat target. */
    public static boolean needsHydraFire(EntityDragonBase dragon, LivingEntity target) {
        return dragon instanceof EntityFireDragon && dragon.isTame() && dragon.getOwnerUUID() != null
                && DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() >= 2
                && dragon.getCommand() != 1 && !dragon.isOrderedToSit()
                && target instanceof EntityHydra hydra && hydra.isAlive() && !hydra.isRemoved()
                && hydra.level() == dragon.level() && !hydra.isOnFire() && !hydra.fireImmune()
                && !hydra.isInWaterOrBubble() && HumanoidTargetGoal.isEnemy(dragon, hydra);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fireDamage(LivingDamageEvent event) {
        if (event.getAmount() <= 0 || event.getEntity().level().isClientSide
                || !(event.getEntity() instanceof EntityHydra hydra)
                || !event.getSource().is(IafDamageRegistry.DRAGON_FIRE_TYPE)) return;
        var attacker = event.getSource().getEntity();
        if (attacker == null) attacker = event.getSource().getDirectEntity();
        if (attacker instanceof net.minecraft.world.entity.projectile.Projectile projectile) attacker = projectile.getOwner();
        if (attacker instanceof EntityFireDragon dragon && dragon.isTame() && dragon.getOwnerUUID() != null
                && DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() >= 2
                && !hydra.fireImmune() && !hydra.isInWaterOrBubble()) hydra.setSecondsOnFire(hydraFireSeconds.get());
    }

    private static boolean within(double squaredDistance, ForgeConfigSpec.DoubleValue setting) {
        double range = setting.get();
        return squaredDistance <= range * range;
    }

    private static boolean readyToBreathe(EntityDragonBase dragon, ServerLevel level) {
        if (dragon.burningTarget != null || dragon.isVehicle()
                || dragon.isPassenger() && dragon.getVehicle() != dragon.getOwner()) return false;
        Long last = LAST_BREATH.get(dragon);
        return last == null || level.getGameTime() < last || level.getGameTime() - last >= breathCooldown.get();
    }

    private static void protect(Player owner, MobEffect effect) {
        var existing = owner.getEffect(effect);
        if (existing != null && (existing.getAmplifier() > 0 || existing.isInfiniteDuration()
                || existing.getDuration() > 20)) return;
        owner.addEffect(new MobEffectInstance(effect, protectionTicks.get(), 0, true, false, true));
    }

    private static boolean sendExtinguishingBreath(ServerLevel level, EntityDragonBase dragon, LivingEntity recipient) {
        if (!dragon.hasLineOfSight(recipient)) return false;
        Vec3 start = DragonForms.isHumanoid(dragon) ? HumanoidWater.breathOrigin(dragon) : dragon.getHeadPosition();
        Vec3 end = recipient.getBoundingBox().getCenter();
        if (level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, dragon))
                .getType() != HitResult.Type.MISS) return false;
        LAST_BREATH.put(dragon, level.getGameTime());
        dragon.getLookControl().setLookAt(recipient, 40, 35);
        int steps = Math.max(2, Math.min(12, (int)Math.ceil(start.distanceTo(end))));
        for (int i = 1; i <= steps; i++) {
            Vec3 p = start.lerp(end, (double)i / steps);
            level.sendParticles(ParticleTypes.SNOWFLAKE,
                    p.x, p.y, p.z, 2, 0.075, 0.075, 0.075, 0.01);
        }
        if (!dragon.isSilent()) level.playSound(null, start.x, start.y, start.z,
                IafSoundRegistry.ICEDRAGON_BREATH,
                dragon.getSoundSource(), 0.8F, 1.2F);
        return true;
    }
}
