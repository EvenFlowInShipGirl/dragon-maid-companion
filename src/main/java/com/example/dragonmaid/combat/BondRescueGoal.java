package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.animation.TailSweepState;
import com.example.dragonmaid.data.CompanionAffinity;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.citadel.animation.AnimationHandler;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** One health crossing picks one nearby companion. The animation owns movement, never player input. */
public final class BondRescueGoal extends Goal {
    private static final String NEXT_RESCUE = "DragonMaidNextBondRescue";
    private static final String RESCUE_WEAKNESS = "DragonMaidRescueWeakness";
    private static final int COOLDOWN_TICKS = RescueRules.COOLDOWN_TICKS;
    private static final double REACH = 6.0;
    private record Alert(UUID owner, UUID attacker, long tick, float yaw, double attackBeforeWeakness) {}
    private static final Map<EntityDragonBase, Alert> ALERTS = new WeakHashMap<>();
    private final EntityDragonBase dragon;
    private Alert alert;
    private long started;
    private float yaw;
    private boolean human, struck;

    public BondRescueGoal(EntityDragonBase dragon) {
        this.dragon = dragon;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    private static boolean canShare(EntityDragonBase dragon, ServerPlayer owner, long now) {
        if (!dragon.isTame() || !dragon.isOwnedBy(owner) || !dragon.isAlive() || dragon.isModelDead()
                || dragon.getHealth() <= 0 || dragon.isAiDisabled() || EntityGorgon.isStoneMob(dragon)
                || now < dragon.getPersistentData().getLong(NEXT_RESCUE)
                || CompanionAffinity.value(dragon) < CompanionAffinity.MAX) return false;
        // A rider can be across a block face from the mount's eye, especially underwater.
        return owner.getVehicle() == dragon || dragon.getVehicle() == owner || dragon.hasLineOfSight(owner);
    }

    private static boolean canSweep(EntityDragonBase dragon) {
        return CompanionDefense.canRespond(dragon) && !HumanoidLife.isInjured(dragon)
                && !dragon.isVehicle() && !dragon.isFlying() && !dragon.isHovering()
                && !HumanoidFlight.airborne(dragon) && !dragon.isInWaterOrBubble() && !dragon.isInLava();
    }

    /** Vanilla has already spent existing yellow hearts. Return the damage still owed to red hearts. */
    public static float protect(ServerPlayer owner, DamageSource source, float absorptionBefore, float damage) {
        if (!owner.isAlive() || owner.isSpectator()) return damage;
        float maximum = owner.getMaxHealth();
        float health = owner.getHealth();
        float remaining = owner.getAbsorptionAmount();
        if (!RescueRules.crossesThreshold(health, maximum, absorptionBefore, remaining, damage)) return damage;
        long now = owner.level().getGameTime();
        double range = DragonMaidConfig.GUARD_COMBAT_RADIUS.get();
        var dragon = owner.serverLevel().getEntitiesOfClass(EntityDragonBase.class,
                owner.getBoundingBox().inflate(range), d -> d.distanceToSqr(owner) <= range * range
                        && canShare(d, owner, now))
                .stream().min(Comparator.<EntityDragonBase>comparingDouble(d -> d.distanceToSqr(owner))
                        .thenComparing(EntityDragonBase::getUUID)).orElse(null);
        if (dragon == null) return damage;
        dragon.getPersistentData().putLong(NEXT_RESCUE, now + COOLDOWN_TICKS);
        double attack = dragon.getAttributeValue(Attributes.ATTACK_DAMAGE);
        var share = RescueRules.share(dragon.getHealth(), health, maximum, remaining, damage);
        dragon.setHealth(share.dragonHealth);
        owner.setAbsorptionAmount(share.ownerAbsorption);
        syncWeakness(dragon);
        pulse(owner.serverLevel(), owner);
        pulse(owner.serverLevel(), dragon);
        owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.6F, 0.8F);
        dragon.playSound(dragon.getRoarSound(), 2.5F, dragon.getVoicePitch());
        // The gift is already paid. Never take the controls away from a rider to play the sweep.
        if (canSweep(dragon)) {
            LivingEntity attacker = source.getEntity() instanceof LivingEntity enemy
                    && HumanoidTargetGoal.isEnemy(dragon, enemy) ? enemy : null;
            var focus = attacker == null ? owner : attacker;
            float yaw = (float)Math.toDegrees(Math.atan2(dragon.getX() - focus.getX(), focus.getZ() - dragon.getZ()));
            UUID sourceId = source.getEntity() instanceof LivingEntity living ? living.getUUID() : null;
            ALERTS.put(dragon, new Alert(owner.getUUID(), sourceId, now, yaw, attack));
            DragonForms.state(dragon).dragonmaid$wakeForCompanionDamage(attacker);
        }
        return share.remainingDamage;
    }

    /** The deadline keeps running inside a horn or unloaded chunk, while vanilla effects pause. */
    public static void syncWeakness(EntityDragonBase dragon) {
        var data = dragon.getPersistentData();
        long deadline = data.getLong(NEXT_RESCUE);
        if (deadline == 0) return;
        long remaining = deadline - dragon.level().getGameTime();
        if (remaining <= 0) data.remove(NEXT_RESCUE);
        var active = dragon.getEffect(MobEffects.WEAKNESS);
        boolean marker = data.getBoolean(RESCUE_WEAKNESS);
        if (remaining <= 0) data.remove(RESCUE_WEAKNESS);
        if (active != null) {
            // Other weakness sources keep their own level and duration.
            if (!marker || !active.isAmbient() || active.getAmplifier() != 0 || active.isInfiniteDuration()
                    || active.getDuration() > COOLDOWN_TICKS) return;
            if (remaining > 0 && Math.abs(active.getDuration() - remaining) <= 1) return;
            dragon.removeEffect(MobEffects.WEAKNESS);
        }
        if (remaining > 0 && dragon.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,
                (int)Math.min(remaining, COOLDOWN_TICKS), 0, true, true, true)))
            data.putBoolean(RESCUE_WEAKNESS, true);
    }

    private static void pulse(ServerLevel level, LivingEntity entity) {
        double width = Math.min(1.8, Math.max(.32, entity.getBbWidth() * .4));
        double height = Math.min(1.5, entity.getBbHeight() * .28);
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, entity.getX(), entity.getY(.55), entity.getZ(),
                40, width, height, width, .16);
    }

    public static boolean sweeping(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return false;
        var a = ALERTS.get(dragon);
        if (a == null) return false;
        long elapsed = dragon.level().getGameTime() - a.tick;
        if (elapsed >= 0 && elapsed <= TailSweepState.RESCUE_DURATION + 10) return true;
        ALERTS.remove(dragon);
        return false;
    }

    @Override public boolean canUse() {
        if (!sweeping(dragon)) return false;
        alert = ALERTS.get(dragon);
        if (dragon.level().getGameTime() - alert.tick > 10 || !canSweep(dragon)) {
            ALERTS.remove(dragon);
            return false;
        }
        return valid();
    }

    private boolean valid() {
        return alert.owner.equals(dragon.getOwnerUUID()) && canSweep(dragon)
                && !dragon.isSleeping() && !dragon.isOrderedToSit() && dragon.getCommand() != 1;
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void start() {
        started = dragon.level().getGameTime();
        human = DragonForms.isHumanoid(dragon);
        struck = false;
        dragon.getNavigation().stop();
        HumanoidCombat.stopBreath(dragon);
        yaw = aim(alert.yaw).yaw();
        if (human) TailSweepSync.begin(dragon, yaw, TailSweepState.RESCUE);
        else AnimationHandler.INSTANCE.sendAnimationMessage(dragon, EntityDragonBase.ANIMATION_TAILWHACK);
    }

    private RescueArc aim(float fallback) {
        double radius = human ? REACH : Math.max(REACH, NativeTailReach.baseStrikeRadius(dragon));
        return RescueArc.aim(dragon, radius, alert.attacker, fallback);
    }

    @Override public boolean canContinueToUse() {
        long elapsed = dragon.level().getGameTime() - started;
        return elapsed >= 0 && elapsed < TailSweepState.RESCUE_DURATION && alert == ALERTS.get(dragon)
                && valid() && DragonForms.isHumanoid(dragon) == human;
    }

    @Override public void tick() {
        dragon.getNavigation().stop();
        dragon.setSpeed(0);
        long elapsed = dragon.level().getGameTime() - started;
        // The native dragon's tail makes contact at 21. The authored humanoid clip hits at 22.75.
        int hitTick = human ? TailSweepState.RESCUE_HIT : 21;
        boolean contact = !struck && elapsed >= hitTick;
        if (elapsed == hitTick - 5) dragon.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.8F, .85F);
        RescueArc arc = contact || (!struck && elapsed > 0 && elapsed % 6 == 0) ? aim(yaw) : null;
        if (arc != null) yaw = arc.yaw();
        dragon.setYRot(yaw);
        dragon.yBodyRot = dragon.yHeadRot = yaw;
        if (!contact) return;
        struck = true;
        dragon.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 3.0F, 0.65F);
        var level = (ServerLevel)dragon.level();
        // Trace the actual sweep even when no enemy is in reach.
        double radius = human ? REACH : Math.max(REACH, NativeTailReach.baseStrikeRadius(dragon));
        for (int offset = -120; offset <= 120; offset += 15) {
            double angle = Math.toRadians(yaw + offset);
            double x = dragon.getX() - Math.sin(angle) * radius;
            double z = dragon.getZ() + Math.cos(angle) * radius;
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, x, dragon.getY() + .75, z, 1, 0, 0, 0, 0);
        }
        // Unarmed tail damage only. Do not add DragonHands damage, effects or durability costs.
        float damage = (float)(alert.attackBeforeWeakness * DragonMaidConfig.RESCUE_SWEEP_DAMAGE.get());
        float knockback = DragonMaidConfig.RESCUE_SWEEP_KNOCKBACK.get().floatValue();
        var attack = LivingSealCombat.beginAttack(dragon);
        for (var target : arc.targets()) {
            boolean primary = alert.attacker == null ? target == dragon.getTarget() : target.getUUID().equals(alert.attacker);
            if (LivingSealCombat.hit(dragon, attack, () -> DragonCombatAccessories.humanoidTail(dragon, target,
                    level.damageSources().mobAttack(dragon), damage, primary, false, knockback)))
                level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.5), target.getZ(), 9, .2, .2, .2, .1);
        }
    }

    @Override public void stop() {
        ALERTS.remove(dragon, alert);
        if (human) TailSweepSync.cancel(dragon);
        else if (dragon.getAnimation() == EntityDragonBase.ANIMATION_TAILWHACK)
            AnimationHandler.INSTANCE.sendAnimationMessage(dragon, EntityDragonBase.NO_ANIMATION);
        alert = null;
    }
}
