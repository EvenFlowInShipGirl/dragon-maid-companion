package com.example.dragonmaid.inventory;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.accessory.DragonStorage;
import com.example.dragonmaid.combat.GuardEscort;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.mixin.ItemPickupTargetAccessor;
import com.github.alexthe666.citadel.animation.IAnimatedEntity;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.pathfinding.raycoms.AdvancedPathNavigate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import java.util.Comparator;
import java.util.UUID;

/** Runs alongside the humanoid movement goal. Only an unused navigator can be borrowed. */
public final class DragonBagPickupGoal extends Goal {
    private static final int RANGE = 8;
    private static final int NEARBY_RANGE = 4;
    private static final int POST_COMBAT_TICKS = 60;
    public interface Holder { DragonBagPickupGoal dragonmaid$pickupGoal(); }
    private final EntityDragonBase dragon;
    private ItemEntity target;
    private PathNavigation navigator;
    private BlockPos destination;
    private int nextScan, giveUpAt, skipUntil, failedId = -1;
    private int lootUntil;
    private boolean wasFighting, beforeReturn;

    public DragonBagPickupGoal(EntityDragonBase dragon) {
        this.dragon = dragon;
    }

    private static boolean canCollect(EntityDragonBase dragon) {
        return !dragon.level().isClientSide && dragon.isTame() && dragon.getOwnerUUID() != null
                && dragon.isAlive() && dragon.getHealth() > 0 && !dragon.isModelDead() && !dragon.isNoAi()
                && !dragon.isSleeping() && !dragon.isPassenger() && !dragon.isVehicle();
    }

    private static boolean idle(EntityDragonBase dragon) {
        return canCollect(dragon) && dragon.canMove() && dragon.getCommand() != 1 && !dragon.isLeashed()
                && !DragonForms.state(dragon).dragonmaid$isReturningToRest()
                && dragon.getTarget() == null && dragon.burningTarget == null && !dragon.isBreathingFire()
                && !dragon.isTackling() && !dragon.lookingForRoostAIFlag
                && (dragon.getAnimation() == null || dragon.getAnimation() == IAnimatedEntity.NO_ANIMATION
                    || dragon.getAnimation() == EntityDragonBase.ANIMATION_SPEAK)
                && DragonForms.state(dragon).dragonmaid$getAction() == 0;
    }

    private static boolean available(EntityDragonBase dragon, ItemEntity item) {
        if (item == null || !item.isAlive() || item.level() != dragon.level() || item.hasPickUpDelay()) return false;
        UUID reservedFor = ((ItemPickupTargetAccessor) item).dragonmaid$pickupTarget();
        return (reservedFor == null || reservedFor.equals(dragon.getUUID()))
                && DragonStorage.canPickup(dragon, item.getItem());
    }

    private static boolean touching(EntityDragonBase dragon, ItemEntity item) {
        return dragon.getBoundingBox().inflate(2, 0.75, 2).intersects(item.getBoundingBox())
                && dragon.hasLineOfSight(item);
    }

    /** Recheck permission, capacity and contact immediately before touching either stack. */
    public static int tryCollect(EntityDragonBase dragon, ItemEntity item) {
        if (!canCollect(dragon) || !available(dragon, item) || !touching(dragon, item)) return 0;
        ItemStack original = item.getItem();
        ItemStack leftover = DragonStorage.insert(dragon, original);
        int taken = original.getCount() - leftover.getCount();
        if (taken <= 0) return 0;
        dragon.onItemPickup(item);
        dragon.take(item, taken);
        if (leftover.isEmpty()) item.discard();
        else item.setItem(leftover);
        return taken;
    }

    /** Collection never borrows navigation or interrupts combat. Scan only local item sections, staggered at 4 Hz. */
    public static void livingTick(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return;
        var goal = ((Holder)dragon).dragonmaid$pickupGoal();
        if (goal != null) goal.observeCombat();
        if (Math.floorMod(dragon.tickCount + dragon.getId(), 5) != 0 || !canCollect(dragon)
                || !DragonStorage.hasPickupRoom(dragon)) return;
        for (var item : dragon.level().getEntitiesOfClass(ItemEntity.class,
                dragon.getBoundingBox().inflate(2, 0.75, 2), candidate -> available(dragon, candidate)))
            tryCollect(dragon, item);
    }

    private void observeCombat() {
        if (dragon.getTarget() != null) {
            wasFighting = true;
            lootUntil = 0;
        } else if (wasFighting) {
            wasFighting = false;
            lootUntil = dragon.tickCount + POST_COMBAT_TICKS;
            nextScan = 0;
        }
    }

    /** A brief local cleanup can precede escort, but never emergency return or a new fight. */
    public static boolean deferEscort(EntityDragonBase dragon, LivingEntity owner) {
        var goal = ((Holder)dragon).dragonmaid$pickupGoal();
        return goal != null && goal.nearbyBeforeReturn(owner);
    }

    private boolean nearbyBeforeReturn(LivingEntity owner) {
        double limit = DragonMaidConfig.GUARD_TELEPORT_DISTANCE.get();
        if (dragon.tickCount >= lootUntil || !idle(dragon) || dragon.getCommand() != 2
                || owner == null || owner.level() != dragon.level() || !owner.isAlive()
                || dragon.distanceToSqr(owner) >= limit * limit
                || !DragonStorage.hasPickupRoom(dragon)) {
            if (beforeReturn) stop();
            return false;
        }
        if (target != null && available(dragon, target) && (ownsRoute() || touching(dragon, target))) {
            beforeReturn = true;
            return true;
        }
        if (beforeReturn) stop();
        if (dragon.tickCount < nextScan) return false;
        nextScan = dragon.tickCount + 10;
        if (GuardEscort.hasChain(dragon)) return false;
        target = nearest(NEARBY_RANGE, owner, limit);
        if (target == null) return false;
        beforeReturn = true;
        start();
        return target != null && (ownsRoute() || touching(dragon, target));
    }

    @Override public boolean canUse() {
        if (beforeReturn && target != null && idle(dragon) && dragon.tickCount < lootUntil
                && (ownsRoute() || touching(dragon, target))) return true;
        if (!idle(dragon) || !DragonStorage.hasPickupRoom(dragon) || !dragon.getNavigation().isDone()) return false;
        if (dragon.tickCount < nextScan) return false;
        nextScan = dragon.tickCount + 10 + Math.floorMod(dragon.getId(), 4);
        if (GuardEscort.hasChain(dragon)) return false;
        boolean escorting = dragon.getCommand() == 2;
        LivingEntity owner = escorting ? GuardEscort.owner(dragon) : null;
        if (escorting && (owner == null || dragon.distanceToSqr(owner) > RANGE * RANGE)) return false;
        target = nearest(RANGE, owner, RANGE);
        return target != null;
    }

    private ItemEntity nearest(int range, LivingEntity owner, double ownerRange) {
        return dragon.level().getEntitiesOfClass(ItemEntity.class, dragon.getBoundingBox().inflate(range, 3, range),
                        item -> (dragon.tickCount >= skipUntil || item.getId() != failedId)
                                && dragon.isWithinRestriction(item.blockPosition())
                                && (owner == null || item.distanceToSqr(owner) <= ownerRange * ownerRange)
                                && available(dragon, item))
                .stream().min(Comparator.comparingDouble(item -> dragon.distanceToSqr(item))).orElse(null);
    }

    @Override public void start() {
        if (ownsRoute()) return;
        if (target == null || !idle(dragon) || !beforeReturn && !dragon.getNavigation().isDone()) {
            target = null;
            return;
        }
        giveUpAt = dragon.tickCount + 60;
        if (touching(dragon, target)) return;
        PathNavigation nav = dragon.getNavigation();
        if (!nav.moveTo(target.getX(), target.getY(), target.getZ(), 1.0)) {
            skipUnreachable();
            return;
        }
        navigator = nav;
        destination = destination(nav);
    }

    // IAF's native path search is asynchronous. It records its request destination before
    // a Path exists. In humanoid form the vanilla navigator exposes getTargetPos() instead.
    private static BlockPos destination(PathNavigation nav) {
        return nav instanceof AdvancedPathNavigate iaf ? iaf.getDestination() : nav.getTargetPos();
    }

    private boolean ownsRoute() {
        return navigator != null && navigator == dragon.getNavigation() && destination != null
                && destination.equals(destination(navigator));
    }

    @Override public boolean canContinueToUse() {
        return target != null && idle(dragon) && (!beforeReturn || dragon.tickCount < lootUntil)
                && (ownsRoute() || touching(dragon, target));
    }

    @Override public void tick() {
        if (target == null) return;
        if (!idle(dragon) || !available(dragon, target) || beforeReturn && dragon.tickCount >= lootUntil) {
            stop();
        } else if (touching(dragon, target)) {
            tryCollect(dragon, target);
            stop();
        } else if (dragon.tickCount >= giveUpAt || navigator == null || navigator.isDone()) {
            skipUnreachable();
        }
    }

    private void skipUnreachable() {
        failedId = target.getId();
        skipUntil = dragon.tickCount + 80;
        stop();
    }

    @Override public void stop() {
        if (ownsRoute()) navigator.stop();
        navigator = null;
        destination = null;
        target = null;
        beforeReturn = false;
    }
}
