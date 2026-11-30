package com.example.dragonmaid.entity;

import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.combat.GuardEscort;
import com.example.dragonmaid.combat.HumanoidCombat;
import com.example.dragonmaid.combat.HumanoidTargetGoal;
import com.example.dragonmaid.combat.LongswordProjectiles;
import com.example.dragonmaid.combat.SpecialWeapons;
import com.example.dragonmaid.combat.TailSweepSync;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import javax.annotation.Nullable;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Nonpersistent flight representation. The equipment slot retains the only item. */
public final class DragonTridentFlight extends ThrownTrident {
    private static final int FLIGHT_TIMEOUT_TICKS = 80;
    private static final int RETURN_DELAY_TICKS = 10;
    private static final int WAITING = -1;
    public static final float LAUNCH_SPEED = 2.5F;
    // AbstractArrow applies these after moving; ThrownTrident uses the same drag in water.
    private static final double DRAG = .99F, GRAVITY = .05F;
    private static final double[] AIM_HEIGHTS = {.5, .90, .20};
    private static final EntityDataAccessor<Boolean> GLINT =
            SynchedEntityData.defineId(DragonTridentFlight.class, EntityDataSerializers.BOOLEAN);
    // Zero is outbound, WAITING is an impact pause, and positive values are vanilla return strengths.
    private static final EntityDataAccessor<Integer> RETURN_STRENGTH =
            SynchedEntityData.defineId(DragonTridentFlight.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<ItemStack> DISPLAY_STACK =
            SynchedEntityData.defineId(DragonTridentFlight.class, EntityDataSerializers.ITEM_STACK);

    private ItemStack original = ItemStack.EMPTY;
    private long returnAt;
    private long returnStartsAt;
    private int loyalty;
    private LivingEntity reflector;

    public record Shot(Vec3 aim, Vec3 origin, Vec3 velocity) {}
    private record Ballistic(Vec3 velocity, double flightTicks) {}

    public DragonTridentFlight(EntityType<? extends ThrownTrident> type, Level level) {
        super(type, level);
        pickup = Pickup.DISALLOWED;
    }

    /** Hand release point at the authored frame, pitched around the throwing shoulder. */
    public static Vec3 launchOrigin(EntityDragonBase dragon) {
        return launchOrigin(dragon, dragon.yBodyRot, dragon.getXRot());
    }

    private static Vec3 launchOrigin(EntityDragonBase dragon, float yaw, float pitchDegrees) {
        Vec3 forward = Vec3.directionFromRotation(0, yaw);
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        double scale = DragonForms.modelScale(dragon) / 16.0;
        boolean airborne = HumanoidFlight.airborne(dragon);
        double lift = airborne ? 2.3 : 2.8;
        double reach = airborne ? 12.5 : 8.4;
        float pitch = Mth.clamp(pitchDegrees * Mth.DEG_TO_RAD, -.9F, .9F);
        double sin = Mth.sin(pitch), cos = Mth.cos(pitch);
        return dragon.position().add(right.scale((airborne ? 6.8 : 7) * scale))
                .add(0, (22 + lift * cos - reach * sin) * scale, 0)
                .add(forward.scale((reach * cos + lift * sin) * scale));
    }

    /** Aim at visible parts of the hitbox, and reject an arc blocked before impact. */
    @Nullable
    public static Shot prepareTargetShot(EntityDragonBase dragon, LivingEntity target) {
        return targetShot(dragon, target, true);
    }

    @Nullable
    public static Shot targetShot(EntityDragonBase dragon, LivingEntity target) {
        return targetShot(dragon, target, false);
    }

    @Nullable
    private static Shot targetShot(EntityDragonBase dragon, LivingEntity target, boolean afterTurning) {
        Vec3 eye = dragon.getEyePosition();
        Vec3 currentOrigin = launchOrigin(dragon);
        var box = target.getBoundingBox();
        Vec3 center = box.getCenter();
        for (double height : AIM_HEIGHTS) {
            Vec3 aim = new Vec3(center.x, box.minY + box.getYsize() * height, center.z);
            if (!clearSegment(dragon, eye, aim)) continue;
            Vec3 origin = currentOrigin;
            if (afterTurning) {
                Vec3 offset = aim.subtract(eye);
                double horizontal = offset.horizontalDistanceSqr();
                float yaw = horizontal > 1E-4 ? (float)(Mth.atan2(offset.z, offset.x) * Mth.RAD_TO_DEG) - 90
                        : dragon.yBodyRot;
                float pitch = (float)(-Math.atan2(offset.y, Math.sqrt(horizontal)) * Mth.RAD_TO_DEG);
                origin = launchOrigin(dragon, yaw, pitch);
            }
            if (!clearSegment(dragon, eye, origin)) continue;
            Ballistic arc = ballistic(aim.subtract(origin));
            if (clearArc(dragon, origin, arc)) return new Shot(aim, origin, arc.velocity());
        }
        return null;
    }

    private static boolean clearSegment(EntityDragonBase dragon, Vec3 start, Vec3 end) {
        return dragon.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, dragon)).getType() == HitResult.Type.MISS;
    }

    private static boolean clearArc(EntityDragonBase dragon, Vec3 point, Ballistic arc) {
        Vec3 velocity = arc.velocity();
        for (int tick = 0; tick < arc.flightTicks(); tick++) {
            Vec3 next = point.add(velocity.scale(Math.min(1, arc.flightTicks() - tick)));
            if (!clearSegment(dragon, point, next)) return false;
            point = next;
            velocity = velocity.scale(DRAG).add(0, -GRAVITY, 0);
        }
        return true;
    }

    @Nullable
    public static DragonTridentFlight launchAt(EntityDragonBase dragon, Vec3 target) {
        Vec3 origin = launchOrigin(dragon);
        Vec3 velocity = ballistic(target.subtract(origin)).velocity();
        return launch(dragon, origin, velocity, (float) velocity.length());
    }

    @Nullable
    public static DragonTridentFlight launchAt(EntityDragonBase dragon, Shot shot) {
        return launch(dragon, shot.origin(), shot.velocity(), (float) shot.velocity().length());
    }

    private static Ballistic ballistic(Vec3 offset) {
        double horizontalSqr = offset.horizontalDistanceSqr();
        double travel = 0, drop = 0, step = 1, fall = 0;
        double bestSpeedSqr = Double.POSITIVE_INFINITY;
        double bestTravel = 1, bestDrop = 0;
        int bestTick = 1;
        for (int tick = 1; tick <= FLIGHT_TIMEOUT_TICKS; tick++) {
            double nextTravel = travel + step;
            double nextDrop = drop + fall;
            double y = offset.y + nextDrop;
            double speedSqr = (horizontalSqr + y * y) / (nextTravel * nextTravel);
            if (speedSqr <= LAUNCH_SPEED * LAUNCH_SPEED) {
                // The collision ray covers a whole tick's straight segment; solve inside it.
                double lower = 0, upper = 1;
                for (int i = 0; i < 12; i++) {
                    double fraction = (lower + upper) * .5;
                    double distance = travel + step * fraction;
                    double height = offset.y + drop + fall * fraction;
                    if (horizontalSqr + height * height > LAUNCH_SPEED * LAUNCH_SPEED * distance * distance)
                        lower = fraction;
                    else upper = fraction;
                }
                return new Ballistic(offset.add(0, drop + fall * upper, 0).normalize().scale(LAUNCH_SPEED),
                        tick - 1 + upper);
            }
            if (speedSqr < bestSpeedSqr) {
                bestSpeedSqr = speedSqr;
                bestTravel = nextTravel;
                bestDrop = nextDrop;
                bestTick = tick;
            }
            travel = nextTravel;
            drop = nextDrop;
            step *= DRAG;
            fall = fall * DRAG + GRAVITY;
        }
        // A high configured breath range can exceed the reach of the base launch speed.
        return new Ballistic(offset.add(0, bestDrop, 0).scale(1 / bestTravel), bestTick);
    }

    /** Called at the authored release marker, without changing breath state. */
    @Nullable
    public static DragonTridentFlight launch(EntityDragonBase dragon, Vec3 direction, float speed) {
        return launch(dragon, launchOrigin(dragon), direction, speed);
    }

    @Nullable
    private static DragonTridentFlight launch(EntityDragonBase dragon, Vec3 origin, Vec3 direction, float speed) {
        if (!(dragon.level() instanceof ServerLevel level) || !canHoldFlight(dragon) || TailSweepSync.isBusy(dragon)
                || !Double.isFinite(direction.lengthSqr()) || direction.lengthSqr() < 1.0E-6
                || !Float.isFinite(speed) || speed <= 0) return null;
        DragonHands hands = DragonHands.inventory(dragon);
        ItemStack weapon = DragonHands.mainHand(dragon);
        if (hands.tridentAway() || !SpecialWeapons.throwableIceTrident(dragon, weapon)) return null;
        if (!clearSegment(dragon, dragon.getEyePosition(), origin)) return null;

        DragonTridentFlight flight = new DragonTridentFlight(ModEntities.DRAGON_TRIDENT.get(), level);
        flight.original = weapon;
        flight.returnAt = level.getGameTime() + FLIGHT_TIMEOUT_TICKS;
        flight.loyalty = EnchantmentHelper.getLoyalty(weapon);
        flight.entityData.set(GLINT, weapon.hasFoil());
        flight.entityData.set(DISPLAY_STACK, weapon.copyWithCount(1));
        flight.setOwner(dragon);
        flight.setPos(origin);
        flight.shoot(direction.x, direction.y, direction.z, speed, 0);
        if (!level.addFreshEntity(flight) || !hands.trackFlight(flight)) {
            flight.discard();
            return null;
        }
        com.example.dragonmaid.combat.LivingSealCombat.rememberShot(dragon, flight);
        dragon.playSound(SoundEvents.TRIDENT_THROW, 1, 1);
        return flight;
    }

    public long returnAt() { return returnAt; }
    public int loyalty() { return loyalty; }

    public void markReflectedBy(LivingEntity defender) { reflector = defender; }

    /** A lost projection leaves the equipment slot authoritative until the fallback deadline. */
    public boolean validFor(EntityDragonBase dragon) {
        return dragon.level() == level() && getOwner() == dragon && level().getGameTime() < returnAt
                && canHoldFlight(dragon) && DragonHands.mainHand(dragon) == original
                && SpecialWeapons.throwableIceTrident(dragon, original);
    }

    private static boolean canHoldFlight(EntityDragonBase dragon) {
        return dragon.isAddedToWorld() && dragon.isAlive() && !dragon.isRemoved() && !dragon.isModelDead()
                && !HumanoidLife.isInjured(dragon) && !EntityGorgon.isStoneMob(dragon) && !dragon.isNoAi()
                && !dragon.isSleeping() && !dragon.isPassenger()
                && (dragon.isVehicle()
                    ? dragon.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player pilot
                            && HumanoidFlight.validRider(dragon, pilot)
                    : dragon.getCommand() != 1 && !dragon.isOrderedToSit());
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(GLINT, false);
        entityData.define(RETURN_STRENGTH, 0);
        entityData.define(DISPLAY_STACK, ItemStack.EMPTY);
    }

    @Override public boolean isFoil() { return entityData.get(GLINT); }
    public ItemStack displayStack() { return entityData.get(DISPLAY_STACK); }

    @Override public void tick() {
        Entity owner = getOwner();
        int strength = entityData.get(RETURN_STRENGTH);
        if (!level().isClientSide) {
            if (!(owner instanceof EntityDragonBase dragon) || !validFor(dragon)
                    || !DragonHands.inventory(dragon).ownsFlight(this)) {
                discard();
                return;
            }
            if (strength == WAITING && level().getGameTime() >= returnStartsAt) {
                strength = loyalty + 1;
                entityData.set(RETURN_STRENGTH, strength);
                setNoPhysics(true);
                hasImpulse = true;
                playSound(SoundEvents.TRIDENT_RETURN, 1, 1);
            }
        }
        if (strength == WAITING) {
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (strength > 0 && owner instanceof EntityDragonBase dragon) {
            flyBack(dragon, strength);
            return;
        }
        super.tick();
    }

    private void flyBack(EntityDragonBase dragon, int strength) {
        Vec3 forward = Vec3.directionFromRotation(0, dragon.yBodyRot);
        double scale = DragonForms.modelScale(dragon) / 16.0;
        // The right-hand pivot is 14 model units high, with the shaft held 1.5 units below it.
        Vec3 hand = dragon.position().add(-forward.z * 5.5 * scale, 12.5 * scale, forward.x * 5.5 * scale);
        Vec3 start = position();
        Vec3 toHand = hand.subtract(start);
        // Vanilla Loyalty's lift, acceleration and drag, aimed at the dragon's grip.
        setPos(start.add(0, toHand.y * .015 * strength, 0));
        setDeltaMovement(getDeltaMovement().scale(.95).add(toHand.normalize().scale(.05 * strength)));
        super.tick();
        if (!level().isClientSide) {
            Vec3 step = position().subtract(start);
            double along = Mth.clamp(toHand.dot(step) / Math.max(step.lengthSqr(), 1E-8), 0, 1);
            if (toHand.subtract(step.scale(along)).lengthSqr() <= .35 * .35)
                DragonHands.inventory(dragon).finishFlight(this);
        }
    }

    private void waitAfterImpact() {
        returnStartsAt = level().getGameTime() + RETURN_DELAY_TICKS;
        returnAt = returnStartsAt + FLIGHT_TIMEOUT_TICKS;
        entityData.set(RETURN_STRENGTH, WAITING);
        setDeltaMovement(Vec3.ZERO);
        setNoGravity(true);
        hasImpulse = true;
    }

    @Override protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        if (!level().isClientSide) {
            setPos(hit.getLocation().subtract(getDeltaMovement().normalize().scale(.05)));
            waitAfterImpact();
        }
    }

    @Override protected boolean canHitEntity(Entity entity) {
        return !level().isClientSide && entityData.get(RETURN_STRENGTH) == 0 && getOwner() instanceof EntityDragonBase dragon
                && entity instanceof LivingEntity living && super.canHitEntity(entity)
                && (reflector != null ? living == dragon && (reflector instanceof EntityDragonBase reflectingDragon
                        ? HumanoidTargetGoal.isEnemy(reflectingDragon, living) : LongswordProjectiles.canReturnTo(reflector, living))
                : HumanoidTargetGoal.isEnemy(dragon, living) && GuardEscort.reachableTarget(dragon, living));
    }

    @Override protected void onHitEntity(EntityHitResult hit) {
        if (!canHitEntity(hit.getEntity()) || !(getOwner() instanceof EntityDragonBase dragon)
                || !(hit.getEntity() instanceof LivingEntity victim)) return;
        setPos(hit.getLocation());
        waitAfterImpact();
        if (reflector != null) {
            victim.hurt(damageSources().trident(this, reflector),
                    8 + EnchantmentHelper.getDamageBonus(original, victim.getMobType()));
        } else if (HumanoidCombat.thrownTrident(dragon, victim, original, damageSources().trident(this, dragon))) {
            EnchantmentHelper.doPostHurtEffects(victim, dragon);
            EnchantmentHelper.doPostDamageEffects(dragon, victim);
            original.hurtAndBreak(1, dragon, d -> d.broadcastBreakEvent(net.minecraft.world.entity.EquipmentSlot.MAINHAND));
            DragonHands.inventory(dragon).setChanged();
        }
        playSound(SoundEvents.TRIDENT_HIT, 1, 1);
    }

    @Override public void playerTouch(Player player) {}
    @Override protected ItemStack getPickupItem() { return ItemStack.EMPTY; }
}
