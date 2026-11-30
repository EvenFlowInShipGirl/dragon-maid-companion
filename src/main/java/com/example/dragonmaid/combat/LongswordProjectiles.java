package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.compat.CompanionRelations;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.entity.DragonTridentFlight;
import com.example.dragonmaid.item.BladeEnchantments;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonCharge;
import com.github.alexthe666.iceandfire.entity.EntityHydraBreath;
import com.github.alexthe666.iceandfire.entity.EntityMutlipartPart;
import com.github.alexthe666.iceandfire.entity.EntitySeaSerpentBubbles;
import com.github.alexthe666.iceandfire.misc.IafDamageRegistry;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class LongswordProjectiles {
    private static final String REFLECTED = "DragonMaidWingGuardReflected";
    private static final String DEFLECTOR = "DragonMaidLongswordDeflector";
    private static final String CHARGE_DAMAGE = "DragonMaidDeflectedChargeDamage";
    private static final float WING_GUARD_CHANCE = .50F;
    private record DeflectionAttempt(UUID defender, long tick) {}
    private static final Map<Projectile, DeflectionAttempt> ATTEMPTS = new WeakHashMap<>();

    private LongswordProjectiles() {}

    static boolean isProjectile(DamageSource source) {
        return !source.is(DamageTypeTags.IS_EXPLOSION)
                && (source.is(DamageTypeTags.IS_PROJECTILE) || source.getDirectEntity() instanceof Projectile);
    }

    static void observeRangedDamage(EntityDragonBase dragon, DamageSource source) {
        if (source.getEntity() instanceof LivingEntity attacker
                && (isProjectile(source) || source.is(DamageTypes.SONIC_BOOM) || source.is(DamageTypes.INDIRECT_MAGIC)
                || source.is(IafDamageRegistry.DRAGON_FIRE_TYPE) || source.is(IafDamageRegistry.DRAGON_ICE_TYPE)
                || source.is(IafDamageRegistry.DRAGON_LIGHTNING_TYPE))) {
            recordShot(dragon, attacker);
        }
    }

    private static void recordShot(EntityDragonBase dragon, LivingEntity attacker) {
        if (SpecialWeapons.wingGuard(dragon) && SpecialWeapons.trained(dragon) && canReturnTo(dragon, attacker)) {
            DragonShield.of(dragon).recordRangedHit(dragon.level().getGameTime());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @SuppressWarnings("deprecation") // Cancellation also works on Forge builds before ImpactResult was added.
    public static void impact(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        if (!(shot.level() instanceof ServerLevel level) || shot.isRemoved() || shot.noPhysics
                || shot instanceof FishingHook || !(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
        Entity struck = hit.getEntity();
        if (struck instanceof EntityMutlipartPart part) struck = part.getParent();
        if (!(struck instanceof LivingEntity defender)) return;
        LivingEntity reflector = reflectedBy(level, shot);
        if (reflector != null && !canReturnTo(reflector, defender)) {
            event.setCanceled(true);
            return;
        }
        if (reflector != null && hitWithReturnedIafProjectile(shot, hit.getEntity(), defender, reflector)) {
            event.setCanceled(true);
            return;
        }
        if (!BladeCombat.longswordGuardActive(defender)) return;
        boolean wingGuard = defender instanceof EntityDragonBase dragon && SpecialWeapons.wingGuard(dragon);
        Vec3 motion = shot.getDeltaMovement();
        Vec3 incoming = new Vec3(-motion.x, 0, -motion.z);
        if (incoming.lengthSqr() < 1E-6)
            incoming = new Vec3(shot.getX() - defender.getX(), 0, shot.getZ() - defender.getZ());
        if (!BladeCombat.facesIncoming(defender, incoming.normalize())) return;

        if (wingGuard && defender instanceof EntityDragonBase dragon && shot.getOwner() instanceof LivingEntity attacker)
            recordShot(dragon, attacker);
        if (tryDeflect(level, shot, defender, wingGuard)) {
            event.setCanceled(true);
            return;
        }
        if (!wingGuard) return;
        event.setCanceled(true);
        if (shot instanceof AbstractArrow) {
            Vec3 away = incoming.normalize();
            shot.setDeltaMovement(away.x * .15 + away.z * .25, -.20, away.z * .15 - away.x * .25);
            shot.hasImpulse = true;
            shot.hurtMarked = true;
        } else {
            shot.discard();
        }
        blocked(defender);
    }

    /** Projectiles that apply damage directly without a Forge impact still respect the guard. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void directAttack(LivingAttackEvent event) {
        DamageSource source = event.getSource();
        LivingEntity defender = event.getEntity();
        if (event.getAmount() <= 0 || !(defender.level() instanceof ServerLevel level)) return;
        Projectile shot = source.getDirectEntity() instanceof Projectile projectile ? projectile : null;
        LivingEntity reflector = shot == null ? null : reflectedBy(level, shot);
        if (reflector != null && !canReturnTo(reflector, defender)) {
            event.setCanceled(true);
            return;
        }
        if (!isProjectile(source) || source.is(DamageTypeTags.BYPASSES_SHIELD) || !BladeCombat.longswordGuardActive(defender)
                || !BladeCombat.facesIncoming(defender, BladeCombat.incomingDirection(defender, source))) return;
        boolean wingGuard = defender instanceof EntityDragonBase dragon && SpecialWeapons.wingGuard(dragon);
        boolean reflected = shot != null && tryDeflect(level, shot, defender, wingGuard);
        if (reflected || wingGuard) {
            if (defender instanceof EntityDragonBase dragon) observeRangedDamage(dragon, source);
            if (!reflected) blocked(defender);
            event.setCanceled(true);
        }
    }

    private static boolean tryDeflect(ServerLevel level, Projectile shot, LivingEntity defender, boolean wingGuard) {
        if (shot.isRemoved() || shot.noPhysics || shot instanceof FishingHook
                || shot.getPersistentData().getBoolean(REFLECTED)
                || !(shot.getOwner() instanceof LivingEntity attacker) || !canReturnTo(defender, attacker)) return false;
        float chance = BladeEnchantments.deflectionChance(defender.getUseItem()) + (wingGuard ? WING_GUARD_CHANCE : 0);
        if (chance <= 0) return false;

        // A projectile can post both collision and damage events for the same contact.
        DeflectionAttempt last = ATTEMPTS.get(shot);
        if (last != null && last.tick() == level.getGameTime() && last.defender().equals(defender.getUUID())) return false;
        ATTEMPTS.put(shot, new DeflectionAttempt(defender.getUUID(), level.getGameTime()));
        if (defender.getRandom().nextFloat() >= chance || !reflect(level, shot, defender, attacker)) return false;

        markReflected(shot, defender);
        if (!defender.isSilent()) level.playSound(null, defender.getX(), defender.getY(), defender.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, defender.getSoundSource(), 1F, 1.35F);
        playGuardImpact(defender);
        return true;
    }

    public static boolean canReturnTo(LivingEntity defender, LivingEntity attacker) {
        if (attacker == defender || !attacker.isAlive() || attacker.isSpectator() || attacker.level() != defender.level()
                || defender.isAlliedTo(attacker)) return false;
        Player owner = defender instanceof Player player ? player : null;
        if (defender instanceof EntityDragonBase dragon) {
            if (CompanionRelations.isAlly(dragon, attacker)) return false;
            if (dragon.getOwner() instanceof Player player) owner = player;
        } else if (owner != null && CompanionRelations.protectedOwners(attacker).contains(owner.getUUID())) return false;
        return !(attacker instanceof Player player) || !player.isCreative()
                && defender.getServer() != null && defender.getServer().isPvpAllowed()
                && (owner == null || owner.canHarmPlayer(player));
    }

    private static LivingEntity reflectedBy(ServerLevel level, Projectile shot) {
        var data = shot.getPersistentData();
        if (!data.getBoolean(REFLECTED)) return null;
        // Loyalty requires tridents to keep their thrower even after a successful deflection.
        var entity = data.hasUUID(DEFLECTOR) ? level.getEntity(data.getUUID(DEFLECTOR))
                : shot instanceof ThrownTrident ? null : shot.getOwner();
        return entity instanceof LivingEntity living ? living : null;
    }

    private static void markReflected(Projectile shot, LivingEntity defender) {
        shot.getPersistentData().putBoolean(REFLECTED, true);
        shot.getPersistentData().putUUID(DEFLECTOR, defender.getUUID());
    }

    private static boolean reflect(ServerLevel level, Projectile shot, LivingEntity defender, LivingEntity attacker) {
        if (shot instanceof ShulkerBullet) {
            // The bullet's target is separate from its owner and overrides its velocity each tick.
            var returned = new ShulkerBullet(level, defender, attacker, Direction.Axis.Y);
            returned.setPos(shot.position());
            markReflected(returned, defender);
            if (!level.addFreshEntity(returned)) return false;
            shot.discard();
            return true;
        }

        Vec3 aim = attacker.getBoundingBox().getCenter().subtract(shot.position());
        if (aim.lengthSqr() < 1E-6) return false;
        float speed = (float) Math.max(1.4, shot.getDeltaMovement().length());
        if (shot instanceof AbstractArrow && !shot.isNoGravity()) {
            double travel = Math.min(20, aim.horizontalDistance() / speed);
            aim = aim.add(0, .025 * travel * travel, 0);
        }
        Vec3 direction = aim.normalize();
        if (shot instanceof EntityDragonCharge charge && attacker instanceof EntityDragonBase dragon)
            shot.getPersistentData().putFloat(CHARGE_DAMAGE, charge.getDamage() * dragon.getDragonStage());
        // Trident return and ender pearl teleport belong to the original thrower.
        if (shot instanceof DragonTridentFlight trident) trident.markReflectedBy(defender);
        if (!(shot instanceof ThrownTrident || shot instanceof ThrownEnderpearl)) {
            if (shot instanceof AbstractArrow arrow) {
                var pickup = arrow.pickup;
                arrow.setOwner(defender);
                arrow.pickup = pickup;
            } else shot.setOwner(defender);
        }
        if (shot instanceof AbstractHurtingProjectile powered) {
            Vec3 acceleration = direction.scale(.1);
            powered.xPower = acceleration.x;
            powered.yPower = acceleration.y;
            powered.zPower = acceleration.z;
        }
        shot.shoot(aim.x, aim.y, aim.z, speed, 0);
        shot.hasImpulse = true;
        shot.hurtMarked = true;
        return true;
    }

    private static boolean hitWithReturnedIafProjectile(Projectile shot, Entity struck, LivingEntity victim, LivingEntity reflector) {
        // These projectiles require a specific mob as owner in IAF's native hit callback.
        if (shot instanceof EntityDragonCharge charge) {
            var data = shot.getPersistentData();
            if (!data.contains(CHARGE_DAMAGE)) return false;
            var damage = new DamageSource(charge.causeDamage(reflector).typeHolder(), shot, reflector);
            struck.hurt(damage, data.getFloat(CHARGE_DAMAGE));
        } else if (shot instanceof EntityHydraBreath) {
            if (struck.hurt(shot.damageSources().mobProjectile(shot, reflector), 2))
                victim.addEffect(new MobEffectInstance(MobEffects.POISON, 60));
        } else if (shot instanceof EntitySeaSerpentBubbles) {
            struck.hurt(shot.damageSources().mobProjectile(shot, reflector), 6);
        } else return false;
        shot.discard();
        return true;
    }

    private static void blocked(LivingEntity defender) {
        defender.playSound(SoundEvents.SHIELD_BLOCK, .8F, 1.15F);
        playGuardImpact(defender);
    }

    private static void playGuardImpact(LivingEntity defender) {
        if (defender instanceof EntityDragonBase dragon
                && DragonForms.state(dragon).dragonmaid$getAction() != BladeMotion.LONG_RIPOSTE)
            BladeMotion.begin(dragon, BladeMotion.LONG_IMPACT);
    }
}
