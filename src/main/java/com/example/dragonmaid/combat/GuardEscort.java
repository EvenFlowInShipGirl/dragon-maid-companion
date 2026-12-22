package com.example.dragonmaid.combat;

import com.example.dragonmaid.data.CompanionAffinity;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.example.dragonmaid.movement.HumanoidHazards;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.props.EntityDataProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;

/** Owns only escort movement; aiming and breath may continue while navigation is active. */
public final class GuardEscort {
    private static final double FOLLOW_DISTANCE = 3.0;
    private final EntityDragonBase dragon;
    private boolean returning;
    private int pathCooldown;
    private int teleportCooldown;
    private int nextPatrolTick;
    private boolean patrolling;
    private boolean settling;
    private boolean ownerFollowing;
    private boolean followingOwner;
    private boolean combatReturning;
    private LivingEntity motionOwner;
    private double lastOwnerX;
    private double lastOwnerZ;
    private double ownerTravel;
    private int ownerStillTicks;
    private Vec3 combatReturnOwnerPosition;
    private Vec3 followPathOwnerPosition;
    private double returnApproachDistance;
    private int nextChainCheckTick;
    private boolean idleChained;
    private Vec3 failedOwnerPosition;
    private Vec3 failedTargetPosition;

    public GuardEscort(EntityDragonBase dragon) { this.dragon = dragon; }

    boolean canAdvanceForAttack(LivingEntity owner) {
        double radius = combatMovementRadius(dragon, dragon.getTarget());
        return !combatReturning && dragon.distanceToSqr(owner) <= radius * radius;
    }

    public static double combatMovementRadius(EntityDragonBase dragon, LivingEntity target) {
        double radius = DragonMaidConfig.GUARD_COMBAT_RADIUS.get();
        return DragonRetaliation.isAttacker(dragon, target) ? Math.max(radius, DragonRetaliation.RANGE) : radius;
    }

    public static LivingEntity owner(EntityDragonBase dragon) {
        LivingEntity owner = dragon.getOwner();
        return dragon.getCommand() == 2 && owner != null && owner.isAlive() && !owner.isSpectator()
                && owner.level() == dragon.level() ? owner : null;
    }

    public static boolean reachableTarget(EntityDragonBase dragon, LivingEntity target) {
        LivingEntity owner = owner(dragon);
        if (owner == null || DragonRetaliation.isAttacker(dragon, target)) return true;
        if (com.example.dragonmaid.accessory.MiniatureForm.hasDragonEffect(dragon)) {
            double radius = MiniatureEscortGoal.combatRadius();
            return WildDragonCombat.distanceToSqr(dragon, owner, target) <= radius * radius;
        }
        double reach = WildDragonCombat.isHostileWildDragon(dragon, target) ? WildDragonCombat.targetRange()
                : DragonMaidConfig.GUARD_COMBAT_RADIUS.get() + BreathProfile.forDragon(dragon).range();
        return WildDragonCombat.distanceToSqr(dragon, owner, target) <= reach * reach;
    }

    public void reset() {
        if (patrolling || settling || returning || followingOwner || combatReturning) dragon.getNavigation().stop();
        patrolling = false;
        settling = false;
        nextPatrolTick = 0;
        nextChainCheckTick = 0;
        idleChained = false;
        returning = false;
        ownerFollowing = false;
        followingOwner = false;
        combatReturning = false;
        combatReturnOwnerPosition = null;
        followPathOwnerPosition = null;
        motionOwner = null;
        ownerTravel = 0;
        ownerStillTicks = 0;
        pathCooldown = 0;
        teleportCooldown = 0;
        clearFailedPositions();
    }

    public void targetChanged() {
        dragon.getNavigation().stop();
        patrolling = false;
        settling = false;
        returning = false;
        followingOwner = false;
        combatReturning = false;
        combatReturnOwnerPosition = null;
        followPathOwnerPosition = null;
        nextPatrolTick = 0;
        pathCooldown = 0;
        clearFailedPositions();
    }

    /** Same candidate offsets and walkable-ground checks as vanilla FollowOwnerGoal, sized for this human. */
    public void tryTeleport(LivingEntity owner) {
        if (HumanoidFlight.airborne(dragon)) return;
        if (!com.example.dragonmaid.command.CompanionTeleport.allowed(dragon)) return;
        if (teleportCooldown > 0) { teleportCooldown--; return; }
        double threshold = Math.max(DragonMaidConfig.GUARD_TELEPORT_DISTANCE.get(), DragonMaidConfig.GUARD_COMBAT_RADIUS.get() + 1);
        if (DragonRetaliation.isAttacker(dragon, dragon.getTarget())) threshold = Math.max(threshold, DragonRetaliation.RANGE);
        if (!(dragon.level() instanceof ServerLevel level) || dragon.distanceToSqr(owner) <= threshold * threshold
                || dragon.isLeashed() || hasChain(dragon) || dragon.isPassenger() || dragon.isVehicle()) return;
        // A non-diving dragon waiting above a deep-diving owner is already as close
        // as it can safely get; do not repeatedly teleport between surface points.
        if (owner.isInWaterOrBubble() && !com.example.dragonmaid.data.HumanoidWater.canDive(dragon)
                && owner.getY() < dragon.getY()
                && dragon.position().subtract(owner.position()).horizontalDistanceSqr() <= 64
                && (dragon.isInWaterOrBubble() || level.getFluidState(dragon.blockPosition().below()).is(FluidTags.WATER))
                && level.getFluidState(BlockPos.containing(dragon.getX(), dragon.getBoundingBox().maxY, dragon.getZ())).isEmpty()) {
            teleportCooldown = 10;
            var surfaceSpace = dragon.getBoundingBox().inflate(0.5, 0, 0.5).expandTowards(0, 1, 0);
            if (loadedAndSafe(level, surfaceSpace) && level.noCollision(dragon, surfaceSpace)) return;
        }
        teleportCooldown = 10;
        BlockPos anchor = owner.blockPosition();
        for (int attempt = 0; attempt < 10; attempt++) {
            BlockPos feet = anchor.offset(dragon.getRandom().nextInt(7) - 3,
                    dragon.getRandom().nextInt(3) - 1, dragon.getRandom().nextInt(7) - 3);
            if (Math.abs(feet.getX() - owner.getX()) < 2 && Math.abs(feet.getZ() - owner.getZ()) < 2) continue;
            if (!level.hasChunkAt(feet) || level.isOutsideBuildHeight(feet)
                    || level.getBlockState(feet.below()).getBlock() instanceof LeavesBlock) continue;
            Vec3 destination = new Vec3(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
            var box = dragon.getBoundingBox().move(destination.subtract(dragon.position()));
            if (box.maxY > level.getMaxBuildHeight() || !loadedAndSafe(level, box)
                    || HumanoidHazards.pathType(dragon, level, feet.getX(), feet.getY(), feet.getZ(),
                            WalkNodeEvaluator.getBlockPathTypeStatic(level, feet.mutable())) != BlockPathTypes.WALKABLE
                    || !level.getWorldBorder().isWithinBounds(box)
                    || !level.noCollision(dragon, box) || level.containsAnyLiquid(box)) continue;
            finishTeleport(destination);
            return;
        }
        // Water often has no walkable shore near the owner. Keep the search bounded and
        // only permit underwater destinations for ice dragons that can breathe there.
        if (!owner.isInWaterOrBubble()) return;
        boolean canDive = com.example.dragonmaid.data.HumanoidWater.canDive(dragon);
        for (int attempt = 0; attempt < (canDive ? 10 : 4); attempt++) {
            BlockPos column = anchor.offset(dragon.getRandom().nextInt(7) - 3, 0,
                    dragon.getRandom().nextInt(7) - 3);
            if (Math.abs(column.getX() - owner.getX()) < 2 && Math.abs(column.getZ() - owner.getZ()) < 2) continue;
            if (!level.hasChunkAt(column)) continue;
            int firstY = canDive ? -1 : 0;
            int lastY = canDive ? 1 : 64;
            for (int dy = firstY; dy <= lastY; dy++) {
                BlockPos feet = column.offset(0, dy, 0);
                if (level.isOutsideBuildHeight(feet)) continue;
                if (canDive ? !level.getFluidState(feet).is(FluidTags.WATER)
                        : !level.getFluidState(feet.below()).is(FluidTags.WATER)) continue;
                Vec3 destination = new Vec3(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
                var box = dragon.getBoundingBox().move(destination.subtract(dragon.position()));
                if (box.minY < level.getMinBuildHeight() || box.maxY > level.getMaxBuildHeight()
                        || !loadedAndSafe(level, box) || !level.getWorldBorder().isWithinBounds(box)
                        || !level.noCollision(dragon, box)) continue;
                if (!canDive && level.containsAnyLiquid(box)) continue;
                finishTeleport(destination);
                return;
            }
        }
    }

    private boolean loadedAndSafe(ServerLevel level, net.minecraft.world.phys.AABB box) {
        int minX = Mth.floor(box.minX), maxX = Mth.floor(box.maxX - 1.0E-7);
        int minY = Mth.floor(box.minY), maxY = Mth.floor(box.maxY - 1.0E-7);
        int minZ = Mth.floor(box.minZ), maxZ = Mth.floor(box.maxZ - 1.0E-7);
        // Hazard checks inspect neighboring blocks; never load a chunk just for a candidate.
        for (int cx = Math.floorDiv(minX - 1, 16); cx <= Math.floorDiv(maxX + 1, 16); cx++)
            for (int cz = Math.floorDiv(minZ - 1, 16); cz <= Math.floorDiv(maxZ + 1, 16); cz++)
                if (!level.hasChunkAt(new BlockPos(cx * 16, minY, cz * 16))) return false;
        for (BlockPos pos : BlockPos.betweenClosed(minX, minY - 1, minZ, maxX, maxY, maxZ)) {
            if (level.isOutsideBuildHeight(pos)) return false;
            if (level.getFluidState(pos).is(FluidTags.LAVA)) return false;
            BlockPathTypes type = HumanoidHazards.pathType(dragon, level, pos.getX(), pos.getY(), pos.getZ(),
                    WalkNodeEvaluator.getBlockPathTypeStatic(level, pos.mutable()));
            if (type == BlockPathTypes.LAVA || type.name().startsWith("DANGER_")
                    || type.name().startsWith("DAMAGE_")) return false;
        }
        return true;
    }

    private void finishTeleport(Vec3 destination) {
        dragon.moveTo(destination.x, destination.y, destination.z, dragon.getYRot(), dragon.getXRot());
        dragon.setDeltaMovement(Vec3.ZERO);
        dragon.fallDistance = 0;
        dragon.getNavigation().stop();
        reset();
        teleportCooldown = 10;
    }

    public static boolean hasChain(EntityDragonBase dragon) {
        // beta 5's isChained() returns list.isEmpty(), reversing this teleport restriction.
        return EntityDataProvider.getCapability(dragon)
                .map(data -> {
                    if (data == null || data.chainData == null) return false;
                    var chainedTo = data.chainData.getChainedTo();
                    return chainedTo != null && !chainedTo.isEmpty();
                }).orElse(false);
    }

    public void followDuringTouchdown(LivingEntity owner, boolean nearShelter) {
        if (pathCooldown > 0) pathCooldown--;
        var navigation = dragon.getNavigation();
        if (dragon.isLeashed() || idleHasChain()) {
            navigation.stop();
            return;
        }
        updateOwnerMotion(owner, false);
        if (nearShelter) {
            // A close owner can still be across a wall. Hand off to the door-aware ground navigator.
            if (pathCooldown == 0 && navigation.isDone()) {
                pathCooldown = 10;
                Path path = navigation.createPath(owner, 1);
                if (path != null && path.canReach()) navigation.moveTo(path, 1.2);
            }
        } else if (dragon.distanceToSqr(owner) > FOLLOW_DISTANCE * FOLLOW_DISTANCE) {
            returnApproachDistance = 2.0;
            followNearby(owner);
        }
    }

    public void move(LivingEntity owner, LivingEntity target, BreathProfile profile, boolean pursueMelee, double clawReach) {
        if (pathCooldown > 0) pathCooldown--;
        updateOwnerMotion(owner, target == null);
        double radius = combatMovementRadius(dragon, target);
        double ownerDistance = dragon.distanceToSqr(owner);
        if (target == null) {
            clearFailedPositions();
            if (com.example.dragonmaid.inventory.DragonBagPickupGoal.deferEscort(dragon, owner)) return;
            patrol(owner, radius, ownerDistance);
            return;
        }
        // Retry a failed search promptly when its reference positions change, not for small idle jitter.
        if (failedOwnerPosition != null && (failedOwnerPosition.distanceToSqr(owner.position()) >= 1
                || target != null && failedTargetPosition.distanceToSqr(target.position()) >= 1)) {
            pathCooldown = 0;
            clearFailedPositions();
        }
        if (ownerDistance > radius * radius && !combatReturning) {
            combatReturning = true;
            combatReturnOwnerPosition = null;
            dragon.getNavigation().stop();
            pathCooldown = 0;
        }
        if (combatReturning) {
            // The boundary starts the return; it does not abruptly end the current path.
            // Finish a route well inside the boundary before resuming combat positioning.
            double inner = radius * 0.72;
            double arrived = Math.min(radius - 0.1, inner + 1.0);
            if (ownerDistance <= arrived * arrived && dragon.getNavigation().isDone()) {
                combatReturning = false;
                pathCooldown = 0;
            } else {
                combatReturn(owner, inner);
                return;
            }
        }
        // Do not allow a path planned before the player moved to carry the dragon outside the new boundary.
        if (!withinBoundary(dragon.getNavigation().getPath(), owner, radius)) {
            dragon.getNavigation().stop();
            pathCooldown = 0;
        }
        if (pursueMelee && dragon.distanceTo(target) <= clawReach && dragon.hasLineOfSight(target)) {
            dragon.getNavigation().stop();
            return;
        }
        // A usable shot is already a good position, including during recovery. Never walk into melee for it.
        if (!pursueMelee && profile.canHit(dragon, target)) {
            dragon.getNavigation().stop();
            return;
        }
        Vec3 fromOwner = target.position().subtract(owner.position());
        double distance = fromOwner.length();
        // Keep a little range margin. Recompute relative to the moving owner, not a fixed combat origin.
        double advance = pursueMelee ? distance : Math.max(0, distance - profile.range() * 0.85);
        advance = Math.min(radius - 1, advance);
        Vec3 destination = owner.position().add(fromOwner.normalize().scale(advance));
        // Flying targets cannot provide a walkable destination; seek a ground firing position instead.
        if (!pursueMelee) destination = new Vec3(destination.x, owner.getY(), destination.z);
        if (pathCooldown > 0) return;
        pathCooldown = 10;
        clearFailedPositions();
        Vec3 side = new Vec3(-fromOwner.z, 0, fromOwner.x).normalize();
        if (side.lengthSqr() < 0.5) side = new Vec3(1, 0, 0);
        Path fallback = null;
        // Try a few lateral positions around an obstruction; every node must remain inside the owner's radius.
        for (int offset : new int[] {0, 2, -2, 4, -4}) {
            if (pursueMelee && offset != 0) break;
            Vec3 candidate = destination.add(side.scale(offset));
            if (candidate.distanceToSqr(owner.position()) > radius * radius) continue;
            Path path = dragon.getNavigation().createPath(candidate.x, candidate.y, candidate.z, 0);
            if (path == null || path.getEndNode() == null || !withinBoundary(path, owner, radius)) continue;
            if (fallback == null) fallback = path;
            var end = path.getEndNode();
            Vec3 eye = new Vec3(end.x + 0.5, end.y + dragon.getEyeHeight(), end.z + 0.5);
            Vec3 aim = target.getBoundingBox().getCenter();
            if (pursueMelee && path.canReach() || !pursueMelee && eye.distanceTo(aim) <= profile.range()
                    && dragon.level().clip(new ClipContext(eye, aim, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, dragon)).getType() == HitResult.Type.MISS) {
                dragon.getNavigation().moveTo(path, 1.2);
                return;
            }
        }
        if (fallback != null) {
            dragon.getNavigation().moveTo(fallback, 1.2);
            // A partial route or obstructed fallback is allowed once, but avoid rebuilding it
            // at a wall until a short retry interval or a meaningful change in position.
            pathCooldown = 40;
            failedOwnerPosition = owner.position();
            failedTargetPosition = target.position();
        }
        else {
            dragon.getNavigation().stop();
            // An unreachable enemy must not send the dragon to its owner, then back to the same wall.
            // Retry occasionally, or promptly if either reference position changes.
            pathCooldown = 40;
            failedOwnerPosition = owner.position();
            failedTargetPosition = target.position();
        }
    }

    /** Idle guards can explore close to their owner, while combat keeps its existing boundary. */
    private void patrol(LivingEntity owner, double radius, double ownerDistance) {
        double teleportDistance = Math.max(DragonMaidConfig.GUARD_TELEPORT_DISTANCE.get(), radius + 1.0);
        double returnDistance = Math.min(radius, FOLLOW_DISTANCE + (teleportDistance - FOLLOW_DISTANCE) * 0.6);
        double stopDistance = Math.max(FOLLOW_DISTANCE, returnDistance * 0.55);
        double patrolDistance = Math.max(FOLLOW_DISTANCE, returnDistance * 0.75);

        // Only poll the chain capability while an idle escort path is active or needed.
        // This also cancels a return/settling path if a chain is attached mid-walk.
        boolean needsEscortPath = returning || patrolling || settling || ownerFollowing || followingOwner
                || ownerDistance > returnDistance * returnDistance;
        if (dragon.isLeashed() || needsEscortPath && idleHasChain()) {
            if (returning || patrolling || settling || followingOwner) dragon.getNavigation().stop();
            returning = false;
            patrolling = false;
            settling = false;
            followingOwner = false;
            return;
        }

        if (ownerDistance > returnDistance * returnDistance && !returning) {
            returning = true;
            patrolling = false;
            settling = false;
            followingOwner = false;
            // The distance at which following is no longer required is not a fixed destination.
            // Pick a closer destination so arrivals do not all end in the same ring around the owner.
            double approachMax = Math.min(4.0, stopDistance - 0.5);
            double approachMin = Math.min(2.0, approachMax);
            returnApproachDistance = approachMin + dragon.getRandom().nextDouble() * (approachMax - approachMin);
            dragon.getNavigation().stop();
            pathCooldown = 0;
        }
        if (returning) {
            if (ownerDistance > stopDistance * stopDistance) {
                followNearby(owner);
                return;
            }
            returning = false;
            // Keep the current path and let the navigator finish naturally instead of braking
            // at the threshold. A new command, obstacle or owner movement may still interrupt it.
            settling = !dragon.getNavigation().isDone();
            nextPatrolTick = dragon.tickCount + 80 + dragon.getRandom().nextInt(121);
        }

        if (ownerFollowing) {
            // A moving owner has priority over an idle patrol, but a nearby dragon need not crowd them.
            if (!followingOwner) {
                if (patrolling || settling) dragon.getNavigation().stop();
                patrolling = false;
                settling = false;
                followingOwner = true;
                returnApproachDistance = 2.0 + dragon.getRandom().nextDouble();
                pathCooldown = 0;
            }
            if (ownerDistance > FOLLOW_DISTANCE * FOLLOW_DISTANCE) followNearby(owner);
            return;
        }
        if (followingOwner) {
            followingOwner = false;
            settling = !dragon.getNavigation().isDone();
            nextPatrolTick = dragon.tickCount + 80 + dragon.getRandom().nextInt(121);
        }

        // Respect restraints and existing water navigation instead of starting new walks there.
        if (dragon.isInWaterOrBubble() || dragon.isInLava()) {
            if (patrolling) dragon.getNavigation().stop();
            patrolling = false;
            // Being close to an owner on land does not mean an underwater return is finished.
            // Keep its existing route through the bank instead of stranding the dragon below it.
            if (dragon.getNavigation().isDone()) settling = false;
            return;
        }
        if (settling) {
            if (!withinBoundary(dragon.getNavigation().getPath(), owner, radius)) {
                dragon.getNavigation().stop();
                settling = false;
            } else if (dragon.getNavigation().isDone()) settling = false;
            else return;
        }
        if (patrolling) {
            if (!withinBoundary(dragon.getNavigation().getPath(), owner, radius)) {
                dragon.getNavigation().stop();
                patrolling = false;
            } else if (dragon.getNavigation().isDone()) patrolling = false;
            else return;
        }
        // A short hop while following an existing path must not cancel the patrol.
        if (!dragon.onGround() || !dragon.getNavigation().isDone()) return;
        if (nextPatrolTick == 0) nextPatrolTick = dragon.tickCount + 80 + dragon.getRandom().nextInt(121);
        if (dragon.tickCount < nextPatrolTick) return;
        nextPatrolTick = dragon.tickCount + 80 + dragon.getRandom().nextInt(121);
        if (hasChain(dragon)) return;

        // Limit expensive random-position and path searches to occasional patrol starts.
        for (int attempt = 0; attempt < 3; attempt++) {
            Vec3 candidate = DefaultRandomPos.getPos(dragon, 7, 3);
            if (candidate == null || candidate.distanceToSqr(owner.position()) > patrolDistance * patrolDistance) continue;
            Path path = dragon.getNavigation().createPath(candidate.x, candidate.y, candidate.z, 0);
            if (path != null && path.canReach() && withinBoundary(path, owner, radius)) {
                patrolling = dragon.getNavigation().moveTo(path, 1.0);
                return;
            }
        }
    }

    private void clearFailedPositions() {
        failedOwnerPosition = null;
        failedTargetPosition = null;
    }

    /** The goal already ticks on the server. Ignore tiny jitter, not the owner's actual walking. */
    private void updateOwnerMotion(LivingEntity owner, boolean idle) {
        if (motionOwner != owner) {
            motionOwner = owner;
            lastOwnerX = owner.getX();
            lastOwnerZ = owner.getZ();
            ownerTravel = 0;
            ownerStillTicks = 0;
            ownerFollowing = false;
            return;
        }
        double dx = owner.getX() - lastOwnerX;
        double dz = owner.getZ() - lastOwnerZ;
        lastOwnerX = owner.getX();
        lastOwnerZ = owner.getZ();
        double deltaSqr = dx * dx + dz * dz;
        if (deltaSqr > 0.000004) {
            ownerStillTicks = 0;
            if (!ownerFollowing) {
                ownerTravel += Math.sqrt(deltaSqr);
                double threshold = idle && patrolling && DragonForms.isHumanoid(dragon) && dragon.onGround()
                        && !dragon.isInWaterOrBubble() && !dragon.isInLava()
                        && CompanionAffinity.delaysPatrolReturn(dragon) ? 5.0 : 1.0;
                if (ownerTravel >= threshold) ownerFollowing = true;
            }
        } else if (++ownerStillTicks >= 10) {
            ownerStillTicks = 10;
            ownerTravel = 0;
            ownerFollowing = false;
        }
    }

    private void combatReturn(LivingEntity owner, double innerRadius) {
        if (pathCooldown > 0) return;
        if (!dragon.getNavigation().isDone() && combatReturnOwnerPosition != null
                && combatReturnOwnerPosition.distanceToSqr(owner.position()) < 1.0) return;
        pathCooldown = 10;
        Vec3 offset = dragon.position().subtract(owner.position());
        Vec3 horizontal = new Vec3(offset.x, 0, offset.z).normalize();
        Vec3 destination = owner.position().add(horizontal.scale(innerRadius));
        Path path = dragon.getNavigation().createPath(destination.x, destination.y, destination.z, 0);
        if (path != null && path.canReach()) {
            dragon.getNavigation().moveTo(path, 1.2);
            combatReturnOwnerPosition = owner.position();
        }
        else {
            path = dragon.getNavigation().createPath(owner, 0);
            if (path != null && path.canReach()) {
                dragon.getNavigation().moveTo(path, 1.2);
                combatReturnOwnerPosition = owner.position();
            }
        }
    }

    private boolean idleHasChain() {
        if (dragon.tickCount >= nextChainCheckTick) {
            idleChained = hasChain(dragon);
            nextChainCheckTick = dragon.tickCount + 20;
        }
        return idleChained;
    }

    private void followNearby(LivingEntity owner) {
        if (pathCooldown > 0) return;
        pathCooldown = 10;
        Path current = dragon.getNavigation().getPath();
        // Replanning while crossing the waterline can choose a new start below the bank.
        // Finish a usable route while the owner remains there; moving owners still trigger replans.
        if (current != null && !dragon.getNavigation().isDone() && current.canReach()
                && followPathOwnerPosition != null && followPathOwnerPosition.distanceToSqr(owner.position()) < 1.0)
            return;
        Vec3 offset = dragon.position().subtract(owner.position());
        Vec3 horizontal = new Vec3(offset.x, 0, offset.z).normalize();
        Vec3 destination = owner.position().add(horizontal.scale(returnApproachDistance));
        Path path = dragon.getNavigation().createPath(destination.x, destination.y, destination.z, 0);
        // Returning from outside may require nodes outside the current guard boundary.
        followPathOwnerPosition = owner.position();
        if (path != null && path.canReach()) dragon.getNavigation().moveTo(path, 1.2);
        else {
            path = dragon.getNavigation().createPath(owner, 0);
            if (path != null) dragon.getNavigation().moveTo(path, 1.2);
            else dragon.getNavigation().stop();
        }
    }

    private void follow(LivingEntity owner, double radius) {
        if (dragon.distanceToSqr(owner) <= FOLLOW_DISTANCE * FOLLOW_DISTANCE) dragon.getNavigation().stop();
        else if (pathCooldown == 0) {
            pathCooldown = 10;
            Path path = dragon.getNavigation().createPath(owner, 0);
            // Returning from outside may require outside nodes; a combat fallback inside may not take a wide detour.
            if (path != null && (returning || withinBoundary(path, owner, radius))) dragon.getNavigation().moveTo(path, 1.2);
            else dragon.getNavigation().stop();
        }
    }

    private boolean withinBoundary(Path path, LivingEntity owner, double radius) {
        if (path == null) return true;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            var node = path.getNode(i);
            if (owner.position().distanceToSqr(new Vec3(node.x + 0.5, node.y, node.z + 0.5)) > radius * radius) return false;
        }
        return true;
    }
}
