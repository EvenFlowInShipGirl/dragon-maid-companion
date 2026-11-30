package com.example.dragonmaid.movement;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.combat.AirTridentThrow;
import com.example.dragonmaid.combat.BreathProfile;
import com.example.dragonmaid.combat.GuardEscort;
import com.example.dragonmaid.combat.HumanoidTargetGoal;
import com.example.dragonmaid.combat.TailSweepSync;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidGroundMount;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.mixin.RiderJumpAccessor;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Owns humanoid flight intent and the collision-aware movement step. */
public final class HumanoidFlight {
    public enum Phase {
        GROUND, TAKEOFF, AIR, LANDING, TOUCHDOWN;

        private static final Phase[] VALUES = values();

        public static Phase decode(int value) {
            return value >= 0 && value < VALUES.length ? VALUES[value] : GROUND;
        }

        public boolean airborne() {
            return this == TAKEOFF || this == AIR || this == LANDING;
        }
    }

    public interface Access {
        int dragonmaid$flightData();
        void dragonmaid$flightData(int data);
        HumanoidFlight dragonmaid$flightControl();
    }

    private static final int TAKEOFF_TICKS = 12;
    private static final int TAKEOFF_HOLD_TICKS = 21;
    private static final int TOUCHDOWN_TICKS = 27;
    private static final int PLAN_INTERVAL = 8;
    private static final int CATCHUP_PLAN_INTERVAL = 4;
    private static final double CATCHUP_START_DISTANCE = 12;
    private static final double CATCHUP_STOP_DISTANCE = 8;
    private static final double CATCHUP_MIN_SPEED = 2.25;
    private static final double CATCHUP_MAX_SPEED = 4;
    private static final double CATCHUP_SPEED_ADVANTAGE = .55;
    private static final double FLIGHT_RESPONSE = .35;
    private static final int CATCHUP_BRAKE_TICKS = 5;
    private static final double CATCHUP_BRAKE_RESPONSE = .15;
    private static final int LEDGE_PATH_INTERVAL = 20;
    private static final int TAKEOFF_SEARCH_RADIUS = 16;
    private static final double INDOOR_LANDING_DISTANCE_SQR = 16 * 16;
    private static final int INDOOR_LANDING_RADIUS = 6;
    private static final double ESCORT_LIFTOFF_HEIGHT = 1.8;
    private static final double ESCORT_LIFT_CLEARANCE = 4;
    private static final double LEDGE_RISE = 1.25;
    private static final double LIFT_SPEED = .23;
    private static final double LAND_SPEED = .18;
    private static final double RIDDEN_ASCENT_SPEED = .46;
    private static final double RIDDEN_DESCENT_SPEED = .52;
    private static final double RIDDEN_VERTICAL_RESPONSE = .50;
    private static final double RIDDEN_VERTICAL_BRAKING = .60;
    private static final double LAVA_SWIM_SPEED_FACTOR = .55;
    private static final double LAVA_RISE_SPEED = .26;
    private static final double LAVA_DIVE_SPEED = .28;
    private static final double LAVA_SURFACE_DEPTH = .08;
    private static final double LAVA_TAKEOFF_DEPTH = .40;
    private static final float BREATH_BODY_TURN = 20;
    private static final float BREATH_HEAD_TURN = 30;
    private static final int[] BYPASS_ANGLES = {45, -45, 90, -90, 135, -135};

    private final EntityDragonBase dragon;
    private Vec3 waypoint, landing, takeoff;
    private Player orbitOwner;
    private Player landingNearShelterFor;
    private Vec3 ownerStillAnchor;
    private long ownerStillSince;
    private Player sampledOwner;
    private Vec3 sampledOwnerPosition;
    private long sampledOwnerTick;
    private boolean catchingUp;
    private double waypointBoostSpeed;
    private int catchupBrakeTicks;
    private long nextPlan;
    private long nextLedgePathCheck;
    private long nextTakeoffSearch;
    private long nextWaterTakeoffCheck;
    private Path takeoffPath;
    private Player walkingToTakeoffFor;
    private int ownerGroundTicks;
    private int blockedTicks;
    private int heldJumpTicks;
    private boolean unescortedLanding;
    private boolean requestedLanding, ridden, descend, breathe, strike, returningFromCombat, ledgeEscort;
    private boolean guardHeld;

    public HumanoidFlight(EntityDragonBase dragon) {
        this.dragon = dragon;
    }

    public static HumanoidFlight of(EntityDragonBase dragon) {
        return ((Access) dragon).dragonmaid$flightControl();
    }

    public static Phase phase(EntityDragonBase dragon) {
        return Phase.decode(((Access) dragon).dragonmaid$flightData() & 7);
    }

    public static int phaseAge(EntityDragonBase dragon) {
        int phaseStart = ((Access) dragon).dragonmaid$flightData() >>> 3;
        int elapsed = ((int) dragon.level().getGameTime() - phaseStart) & 0x7fff;
        return elapsed > 0x4000 ? 0 : elapsed;
    }

    public static boolean airborne(EntityDragonBase dragon) {
        return DragonForms.isHumanoid(dragon) && phase(dragon).airborne();
    }

    public static boolean hasBreathFacing(EntityDragonBase dragon) {
        if (!autonomousInAir(dragon)) return false;
        int action = DragonForms.state(dragon).dragonmaid$getAction();
        return action == 2 || action == 3;
    }

    public static boolean autonomousInAir(EntityDragonBase dragon) {
        return !dragon.isVehicle() && DragonForms.isHumanoid(dragon) && phase(dragon) == Phase.AIR;
    }

    public boolean allowsCombat() {
        return !unescortedLanding && !returningFromCombat && !catchingUp;
    }

    public boolean landedNearShelter(LivingEntity owner) {
        return landingNearShelterFor == owner;
    }

    public void glance(Vec3 target, boolean trackingEnemy) {
        boolean hovering = (waypoint == null || dragon.position().distanceToSqr(waypoint) < .25)
                && dragon.getDeltaMovement().lengthSqr() < .0025;
        aimAt(dragon, target, hovering ? (trackingEnemy ? 8 : 3) : 0, trackingEnemy ? 14 : 7, false);
    }

    /** Keep the current flight direction, turning the body only as far as the head needs. */
    public static boolean aimBreath(EntityDragonBase dragon, Vec3 target) {
        return aimAt(dragon, target, BREATH_BODY_TURN, BREATH_HEAD_TURN, true);
    }

    private static boolean aimAt(EntityDragonBase dragon, Vec3 target, float bodySpeed, float headSpeed, boolean immediate) {
        Vec3 delta = target.subtract(dragon.getEyePosition());
        if (delta.horizontalDistanceSqr() < 1.0E-6) {
            var forward = dragon.position().add(Vec3.directionFromRotation(0, dragon.getYHeadRot()).scale(.001));
            dragon.getLookControl().setLookAt(forward.x, target.y, forward.z, headSpeed, headSpeed);
            return true;
        }
        float desired = (float) (Mth.atan2(delta.z, delta.x) * Mth.RAD_TO_DEG) - 90;
        float facing = dragon.getYRot();
        float limit = dragon.getMaxHeadYRot();
        float relative = Mth.wrapDegrees(desired - facing);
        float bodyTurn = relative - Mth.clamp(relative, -limit, limit);
        facing += Mth.clamp(bodyTurn, -bodySpeed, bodySpeed);
        dragon.setYRot(facing);
        dragon.setYBodyRot(facing);

        relative = Mth.wrapDegrees(desired - facing);
        float aim = facing + Mth.clamp(relative, -limit, limit);
        if (immediate) dragon.setYHeadRot(aim);
        Vec3 glance = dragon.position().add(Vec3.directionFromRotation(0, aim).scale(delta.horizontalDistance()));
        dragon.getLookControl().setLookAt(glance.x, target.y, glance.z, headSpeed, headSpeed);
        return Math.abs(relative) <= limit + .01F;
    }

    public static boolean eligible(EntityDragonBase dragon) {
        return DragonForms.isHumanoid(dragon) && dragon.getDragonStage() >= 4 && dragon.isTame()
                && dragon.isAlive() && !dragon.isModelDead() && !dragon.isPassenger() && !dragon.isSleeping()
                && !dragon.isNoAi() && !HumanoidLife.isInjured(dragon) && !EntityGorgon.isStoneMob(dragon)
                && (!dragon.isInLava() || swimsInLava(dragon)) && !dragon.isLeashed();
    }

    public static boolean validPilot(EntityDragonBase dragon, Player player) {
        return validRider(dragon, player) && eligible(dragon);
    }

    public static boolean validRider(EntityDragonBase dragon, Player player) {
        return player != null && dragon.getControllingPassenger() == player && player.getVehicle() == dragon
                && HumanoidGroundMount.canRemainMounted(dragon, player)
                && !dragon.isSleeping() && !HumanoidLife.isInjured(dragon);
    }

    public static boolean swimsInLava(EntityDragonBase dragon) {
        return dragon instanceof EntityFireDragon && dragon.isInLava()
                && dragon.getControllingPassenger() instanceof Player rider && validRider(dragon, rider);
    }

    public static boolean groundedForMelee(EntityDragonBase dragon) {
        if (airborne(dragon) || dragon.isInWaterOrBubble() || dragon.isInLava()) return false;
        if (dragon.onGround()) return true;
        // A stationary client does not send another vehicle move to refresh onGround.
        return dragon.getDeltaMovement().y <= 0 && dragon.level().getBlockCollisions(dragon,
                dragon.getBoundingBox().deflate(1.0E-5, 0, 1.0E-5).move(0, -.002, 0)).iterator().hasNext();
    }

    public static boolean dismountInAir(Player player) {
        return player.getVehicle() instanceof EntityDragonBase dragon
                && airborne(dragon) && !dragon.onGround();
    }

    /** This uses each stage's actual ridden ground pace pending flight multiplier tuning. */
    public static double cruiseSpeed(EntityDragonBase dragon) {
        return dragon.getAttributeValue(Attributes.MOVEMENT_SPEED) / (1 - .6 * .91);
    }

    public static boolean ownerFlying(EntityDragonBase dragon, Player owner) {
        if (owner.getVehicle() instanceof EntityDragonBase mount)
            return mount != dragon && (airborne(mount) || mount.isFlying() || mount.isHovering());
        if (owner.onGround() || owner.isInWaterOrBubble() || owner.isInLava()) return false;
        return owner.getAbilities().flying || owner.isFallFlying()
                || PerchFlight.supportsAirMovement(owner) && PerchFlight.count(owner) == 3;
    }

    private static boolean ownerStillAloft(Player owner) {
        var support = owner.getVehicle() != null ? owner.getVehicle() : owner;
        return !support.onGround() && !support.isInWaterOrBubble() && !support.isInLava();
    }

    public void setDescend(boolean down) {
        descend = down;
    }

    public void setRiderAttacks(boolean breathe, boolean strike) {
        this.breathe = breathe;
        this.strike = strike;
    }

    public boolean wantsBreath() {
        return breathe;
    }

    public boolean wantsStrike() { return strike; }

    public void setRiderGuard(boolean held) {
        guardHeld = held;
    }

    public boolean wantsGuard() { return guardHeld; }

    public static boolean emptyHands(Player player) {
        return player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
    }

    public void clearRiderInput() {
        descend = breathe = strike = false;
        setRiderGuard(false);
    }

    public void reset() {
        clearTakeoffWalk();
        releaseOrbit();
        clearCatchup();
        unescortedLanding = false;
        ledgeEscort = false;
        landingNearShelterFor = null;
        if (phase(dragon) == Phase.GROUND) return;
        change(Phase.GROUND);
        waypoint = landing = takeoff = null;
        requestedLanding = ridden = false;
        returningFromCombat = false;
        ownerGroundTicks = blockedTicks = 0;
    }

    /** Runs before the existing AI so it can choose one movement and combat path for the tick. */
    public void tick() {
        Phase phase = phase(dragon);
        if (!dragon.isVehicle()) clearRiderInput();
        if (!eligible(dragon)) {
            heldJumpTicks = 0;
            reset();
            return;
        }
        boolean inWater = dragon.isInWaterOrBubble();
        boolean inLava = dragon.isInLava();
        boolean inLiquid = inWater || inLava;
        if (inLiquid && (phase == Phase.AIR || phase == Phase.LANDING || inLava && phase == Phase.TOUCHDOWN)) {
            reset();
            return;
        }
        if (phase == Phase.TOUCHDOWN) {
            if (phaseAge(dragon) >= TOUCHDOWN_TICKS || !dragon.onGround() && !hasFooting()) reset();
            return;
        }
        Player pilot = dragon.getControllingPassenger() instanceof Player player ? player : null;
        if (phase == Phase.GROUND && dragon.isVehicle()) {
            clearTakeoffWalk();
            if (validPilot(dragon, pilot) && ((RiderJumpAccessor) pilot).dragonmaid$riderJumping()
                    && (!inLava || !descend)) {
                if (++heldJumpTicks >= TAKEOFF_HOLD_TICKS) {
                    heldJumpTicks = TAKEOFF_HOLD_TICKS - 5;
                    if (!GuardEscort.hasChain(dragon)) {
                        if (inLava) startFromFluid(true, false, FluidTags.LAVA);
                        else if (inWater) startFromFluid(true, false, FluidTags.WATER);
                        else start(true);
                    }
                }
            } else heldJumpTicks = 0;
            return;
        }
        heldJumpTicks = 0;
        if (phase == Phase.GROUND && dragon.getCommand() != 2) {
            clearTakeoffWalk();
            return;
        }
        Player owner = GuardEscort.owner(dragon) instanceof Player player ? player : null;
        if (phase == Phase.GROUND) {
            tickGroundEscort(owner, inWater);
            return;
        }
        dragon.resetFallDistance();
        if (pilot != null) pilot.resetFallDistance();
        if (phase == Phase.TAKEOFF && !inLiquid && phaseAge(dragon) >= TAKEOFF_TICKS) {
            change(Phase.AIR);
            phase = Phase.AIR;
        }
        if (phase != Phase.TAKEOFF && (dragon.onGround() || phase == Phase.LANDING || ridden && descend) && hasFooting()) {
            change(Phase.TOUCHDOWN);
            releaseOrbit();
            clearCatchup();
            return;
        }
        if (ridden && !validPilot(dragon, pilot)) {
            ridden = false;
            requestedLanding = true;
            nextPlan = 0;
        }
        if (ridden) {
            releaseOrbit();
            if (phase != Phase.TAKEOFF) change(descend ? Phase.LANDING : Phase.AIR);
            return;
        }
        boolean follow = owner != null && !dragon.isOrderedToSit() && !GuardEscort.hasChain(dragon) && !requestedLanding;
        unescortedLanding = !follow;
        ledgeEscort = follow && owner.onGround() && (ledgeEscort || higherGround(owner));
        if (orbitOwner != null && (!follow || owner != orbitOwner)) releaseOrbit();
        boolean ownerAloft = follow && ownerStillAloft(owner);
        if (ownerAloft) {
            ownerGroundTicks = 0;
            // A jump across a canopy gap is not a new flight to follow.
            if (phase == Phase.LANDING && ownerFlying(dragon, owner)) {
                landingNearShelterFor = null;
                change(Phase.AIR);
                phase = Phase.AIR;
                nextPlan = 0;
            }
        } else {
            ownerGroundTicks++;
            catchupBrakeTicks = 0;
        }
        if (phase == Phase.TAKEOFF) return;
        double catchupDistance = catchingUp && owner == sampledOwner ? CATCHUP_STOP_DISTANCE : CATCHUP_START_DISTANCE;
        boolean shouldCatchUp = ownerAloft && phase != Phase.LANDING
                && dragon.distanceToSqr(owner) > catchupDistance * catchupDistance;
        if (shouldCatchUp != catchingUp) {
            catchupBrakeTicks = !shouldCatchUp && ownerAloft && owner == sampledOwner && waypointBoostSpeed > 0
                    ? CATCHUP_BRAKE_TICKS : 0;
            catchingUp = shouldCatchUp;
            nextPlan = 0;
        }
        long now = dragon.level().getGameTime();
        if (now < nextPlan) return;
        nextPlan = now + PLAN_INTERVAL;
        waypointBoostSpeed = 0;
        boolean shouldLand = !follow || ownerGroundTicks >= 6 || phase == Phase.LANDING;
        Vec3 anchor = follow ? owner.position() : dragon.position();
        if (ownerAloft) {
            long elapsed = now - sampledOwnerTick;
            // Movement packets set a player's position without a reliable velocity on the server.
            if (catchingUp) {
                Vec3 motion = owner == sampledOwner && elapsed > 0 && elapsed <= PLAN_INTERVAL * 2
                        ? anchor.subtract(sampledOwnerPosition).scale(1.0 / elapsed) : owner.getDeltaMovement();
                nextPlan = now + CATCHUP_PLAN_INTERVAL;
                releaseOrbit();
                Vec3 destination = anchor.add(0, .8, 0);
                double ownerSpeed = motion.length();
                double speed = Mth.clamp(ownerSpeed + CATCHUP_SPEED_ADVANTAGE, CATCHUP_MIN_SPEED, CATCHUP_MAX_SPEED);
                // Aim a few ticks ahead, otherwise the dragon brakes for a waypoint the owner has already passed.
                Vec3 lead = motion.scale(Math.min(3, 9 / Math.max(ownerSpeed, .01)));
                waypoint = boostRoute(destination.add(lead), speed);
                if (waypoint != null) waypointBoostSpeed = speed;
                else waypoint = route(destination);
            }
            sampledOwner = owner;
            sampledOwnerPosition = anchor;
            sampledOwnerTick = now;
            if (catchingUp) return;
        } else clearCatchup();
        double ownerHorizontalDistance = anchor.subtract(dragon.position()).horizontalDistanceSqr();
        boolean nearOwner = !follow || ownerHorizontalDistance <= 64;
        if (shouldLand && follow && ownerHorizontalDistance <= INDOOR_LANDING_DISTANCE_SQR
                && dragon.level().hasChunkAt(owner.blockPosition()) && !exposed(owner.blockPosition())) {
            // Land on this side of the wall and let the ground navigator handle the door.
            Vec3 approach = new Vec3(dragon.getX(), anchor.y, dragon.getZ());
            Vec3 point = findLanding(approach, Double.NEGATIVE_INFINITY, true);
            if (point != null) {
                beginLanding(point, indoorLandingApproach(point));
                landingNearShelterFor = owner;
                return;
            }
        }
        landingNearShelterFor = null;
        // Reach the ledge's elevation before trying to descend. Lower ground can be directly underneath it.
        boolean aboveLedge = !ledgeEscort || phase == Phase.LANDING || dragon.getY() >= anchor.y + .5;
        if (shouldLand && nearOwner && aboveLedge) {
            Vec3 point = findLanding(anchor, ledgeEscort ? anchor.y - 1 : Double.NEGATIVE_INFINITY, false);
            Vec3 approach = point == null ? null : route(point);
            if (approach != null) {
                beginLanding(point, approach);
                return;
            }
        }
        if (phase == Phase.LANDING) change(Phase.AIR);
        if (!follow) {
            Vec3 lower = dragon.position().add(0, -3, 0);
            // A lost rider/owner can leave the dragon above our landing search.
            // Descend only inside loaded, collision-free air until ground is found.
            waypoint = !GuardEscort.hasChain(dragon) && corridor(lower) ? lower : null;
            return;
        }
        LivingEntity target = dragon.getTarget();
        double guardRadius = GuardEscort.combatMovementRadius(dragon, target);
        // Until a landing approach is available, an escort can fight from the air.
        boolean fighting = target != null && HumanoidTargetGoal.isEnemy(dragon, target)
                && GuardEscort.reachableTarget(dragon, target);
        double returnRadius = returningFromCombat ? guardRadius - 1.5 : guardRadius;
        returningFromCombat = fighting && dragon.distanceToSqr(owner) > returnRadius * returnRadius;
        if (fighting && !returningFromCombat) {
            releaseOrbit();
            waypoint = combatWaypoint(target, anchor, guardRadius);
            return;
        }
        orbitOwner = owner;
        if (ownerStillAnchor == null || anchor.distanceToSqr(ownerStillAnchor) > .35 * .35) {
            ownerStillAnchor = anchor;
            ownerStillSince = now;
        }
        Vec3 offset = EscortFlightOrbit.offset(owner, dragon.getUUID(), dragon.position().subtract(anchor),
                now, !shouldLand && !fighting && now - ownerStillSince >= 16, dragon.getRandom());
        double radius = offset.horizontalDistance();
        // Close in before searching for a local landing, or resuming escort combat.
        double approachRadius = shouldLand ? 6 : returningFromCombat ? guardRadius - 2 : radius;
        if (radius > approachRadius) offset = offset.scale(approachRadius / radius);
        double altitude = returningFromCombat ? .6 : offset.y;
        if (shouldLand) {
            altitude = nearOwner ? (ledgeEscort ? 3 : 2) : Math.max(2, dragon.getY() - anchor.y);
        }
        Vec3 destination = anchor.add(offset.x, altitude, offset.z);
        // Climb in clear air beside the platform before crossing below its lip.
        if (ledgeEscort && nearOwner && dragon.getY() < anchor.y + .5) {
            Vec3 rise = dragon.position().add(0, Math.min(2, destination.y - dragon.getY()), 0);
            if (corridor(rise)) {
                waypoint = rise;
                return;
            }
        }
        waypoint = route(destination);
        if (waypoint == null) waypoint = route(destination.add(0, 1.5, 0));
    }

    private boolean higherGround(Player owner) {
        return owner.onGround() && owner.getY() - dragon.getY() > LEDGE_RISE
                && !owner.isInWaterOrBubble() && !owner.isInLava();
    }

    private boolean shouldApproachLedgeByAir(Player owner) {
        if (!higherGround(owner)) return false;
        double radius = GuardEscort.combatMovementRadius(dragon, dragon.getTarget());
        return dragon.distanceToSqr(owner) > radius * radius;
    }

    private void tickGroundEscort(Player owner, boolean inWater) {
        if (owner == null || dragon.isOrderedToSit() || TailSweepSync.isBusy(dragon)
                || !dragon.level().hasChunkAt(owner.blockPosition())) {
            clearTakeoffWalk();
            return;
        }
        boolean flyingOwner = ownerFlying(dragon, owner);
        if ((!flyingOwner && !shouldApproachLedgeByAir(owner)) || GuardEscort.hasChain(dragon)) {
            clearTakeoffWalk();
            return;
        }
        if (!inWater && !hasFooting()) return;
        if (!flyingOwner && !needsLedgeFlight(owner)) return;

        boolean requireOpenSky = exposed(owner.blockPosition());
        if (inWater) {
            long now = dragon.level().getGameTime();
            if (now < nextWaterTakeoffCheck) return;
            nextWaterTakeoffCheck = now + LEDGE_PATH_INTERVAL;
            if (startFromFluid(false, requireOpenSky, FluidTags.WATER)) {
                clearTakeoffWalk();
                ledgeEscort = !flyingOwner;
                return;
            }
        } else if (escortTakeoffSpace(dragon.getBoundingBox(), requireOpenSky)) {
            clearTakeoffWalk();
            start(false);
            ledgeEscort = !flyingOwner && phase(dragon) == Phase.TAKEOFF;
            return;
        }
        if (walkingToTakeoffFor != owner) {
            clearTakeoffWalk();
            walkingToTakeoffFor = owner;
        }
    }

    /** Keep using the ground navigator while searching for clearance, including its door handling. */
    public boolean walkToTakeoff(LivingEntity owner) {
        if (owner != walkingToTakeoffFor) return false;
        var navigation = dragon.getNavigation();
        if (!navigation.isDone() && navigation.getPath() == takeoffPath) return true;
        long now = dragon.level().getGameTime();
        if (now < nextTakeoffSearch) return false;
        nextTakeoffSearch = now + LEDGE_PATH_INTERVAL;
        var candidates = takeoffCandidates(exposed(owner.blockPosition()));
        if (candidates.isEmpty()) return false;
        Path path = navigation.createPath(candidates, 0);
        if (path == null || !path.canReach() || !navigation.moveTo(path, 1.1)) return false;
        takeoffPath = navigation.getPath();
        return true;
    }

    private Set<BlockPos> takeoffCandidates(boolean requireOpenSky) {
        var candidates = new HashSet<BlockPos>();
        BlockPos start = dragon.blockPosition();
        // Try the nearest usable point along each direction. The pathfinder chooses a reachable one.
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            for (int distance = 2; distance <= TAKEOFF_SEARCH_RADIUS; distance += 2) {
                BlockPos column = start.offset(dx * distance, 0, dz * distance);
                if (!dragon.level().hasChunkAt(column)) break;
                BlockPos point = takeoffPoint(column, requireOpenSky);
                if (point != null) {
                    candidates.add(point);
                    // A second option in the same direction can be past a wall or in a connected yard.
                    if (distance > 4) break;
                }
            }
        }
        return candidates;
    }

    private BlockPos takeoffPoint(BlockPos column, boolean requireOpenSky) {
        var level = dragon.level();
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
        int startY = column.getY();
        if (requireOpenSky && Math.abs(top - startY) > 3) return null;
        int minimumY = requireOpenSky ? top : startY - 3;
        for (int y = Math.min(top, startY + 3); y >= minimumY; y--) {
            BlockPos feet = new BlockPos(column.getX(), y, column.getZ());
            var type = HumanoidHazards.pathType(dragon, level, feet.getX(), y, feet.getZ(),
                    WalkNodeEvaluator.getBlockPathTypeStatic(level, feet.mutable()));
            if (type != BlockPathTypes.WALKABLE) continue;
            Vec3 point = Vec3.atBottomCenterOf(feet);
            var box = dragon.getBoundingBox().move(point.subtract(dragon.position()));
            if (escortTakeoffSpace(box, requireOpenSky)) return feet;
        }
        return null;
    }

    private boolean escortTakeoffSpace(AABB feet, boolean requireOpenSky) {
        var clearance = feet.expandTowards(0, ESCORT_LIFT_CLEARANCE, 0);
        var center = feet.getCenter();
        return loaded(clearance) && (!requireOpenSky || exposed(BlockPos.containing(center.x, feet.minY, center.z)))
                && !touchesBlocks(clearance) && !dragon.level().containsAnyLiquid(clearance);
    }

    private boolean exposed(BlockPos position) {
        return dragon.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, position.getX(), position.getZ())
                <= position.getY();
    }

    private void clearTakeoffWalk() {
        if (walkingToTakeoffFor == null) return;
        var navigation = dragon.getNavigation();
        if (takeoffPath != null && navigation.getPath() == takeoffPath) navigation.stop();
        walkingToTakeoffFor = null;
        takeoffPath = null;
        nextTakeoffSearch = 0;
    }

    private boolean needsLedgeFlight(Player owner) {
        var level = dragon.level();
        long now = level.getGameTime();
        if (now < nextLedgePathCheck || !dragon.onGround() && !dragon.isInWaterOrBubble()
                || !level.hasChunkAt(owner.blockPosition())) return false;
        nextLedgePathCheck = now + LEDGE_PATH_INTERVAL;
        var path = dragon.getNavigation().createPath(owner, 0);
        // Ground navigation can retarget an open block downward. A route to the base is not a route to the ledge.
        return path == null || !path.canReach() || path.getEndNode().y < owner.getY() - .5;
    }

    private Vec3 combatWaypoint(LivingEntity target, Vec3 owner, double guardRadius) {
        var profile = BreathProfile.forDragon(dragon);
        Vec3 origin = dragon.position();
        Vec3 eye = dragon.getEyePosition();
        Vec3 toEnemy = target.getBoundingBox().getCenter().subtract(eye);
        double distance = Math.sqrt(BreathProfile.distanceToTargetSqr(dragon, target, eye));
        double near = Math.min(6, profile.range() * .8);
        Vec3 forward = new Vec3(toEnemy.x, 0, toEnemy.z).normalize();
        if (forward.lengthSqr() < .001) forward = Vec3.directionFromRotation(0, dragon.getYRot());
        Vec3 side = new Vec3(-forward.z, 0, forward.x).scale((dragon.getId() & 1) == 0 ? 2.75 : -2.75);
        double limit = guardRadius * guardRadius;

        if (distance < near || distance > profile.range()) {
            Vec3 movement = distance < near
                    ? forward.scale(-Mth.clamp(near + .8 - distance, 1, 3))
                    : toEnemy.normalize().scale(Math.min(3.5, distance - profile.range() * .85));
            Vec3 next = route(origin.add(movement));
            if (next != null && next.distanceToSqr(owner) <= limit) return next;
        } else if (profile.canHitFrom(dragon, target, eye)) {
            return null; // Brake into a hover while the current firing position still works.
        }

        Vec3 rise = new Vec3(0, 1.5, 0);
        for (Vec3 offset : new Vec3[]{side, side.reverse(), rise, side.add(rise), side.reverse().add(rise), rise.scale(2)}) {
            Vec3 next = origin.add(offset);
            if (next.distanceToSqr(owner) <= limit && loaded(bodyBox().move(offset))
                    && profile.canHitFrom(dragon, target, eye.add(offset)) && corridor(next)) return next;
        }
        return null;
    }

    private void releaseOrbit() {
        if (orbitOwner == null) return;
        EscortFlightOrbit.release(orbitOwner, dragon.getUUID());
        orbitOwner = null;
        ownerStillAnchor = null;
    }

    private void clearCatchup() {
        catchingUp = false;
        waypointBoostSpeed = 0;
        catchupBrakeTicks = 0;
        sampledOwner = null;
        sampledOwnerPosition = null;
    }

    private void start(boolean carrying) {
        if ((!carrying && !hasFooting()) || !corridor(dragon.position().add(0, 1, 0))) return;
        liftOff(carrying, dragon.position().add(0, ESCORT_LIFTOFF_HEIGHT, 0));
    }

    private boolean startFromFluid(boolean carrying, boolean requireOpenSky, TagKey<Fluid> fluidTag) {
        var level = dragon.level();
        AABB body = bodyBox();
        if (!loaded(body)) return false;
        double depth = dragon.getFluidHeight(fluidTag);
        // In lava the rider steers through the pool first, then launches from its surface.
        if (fluidTag == FluidTags.LAVA && depth > LAVA_TAKEOFF_DEPTH) return false;
        double surface = dragon.getY() + depth;
        var column = dragon.blockPosition().mutable();
        while (column.getY() < level.getMaxBuildHeight()) {
            var fluid = level.getFluidState(column);
            if (!fluid.is(fluidTag)) break;
            surface = Math.max(surface, column.getY() + fluid.getHeight(level, column));
            column.move(Direction.UP);
        }
        double rise = Math.max(0, surface - dragon.getY());
        if (fluidTag == FluidTags.LAVA && rise > LAVA_TAKEOFF_DEPTH) return false;
        if (requireOpenSky && !exposed(BlockPos.containing(dragon.getX(), Math.ceil(surface), dragon.getZ()))) return false;
        AABB exit = body.move(0, rise + ESCORT_LIFTOFF_HEIGHT, 0);
        AABB clearance = body.expandTowards(0, rise + (carrying ? ESCORT_LIFTOFF_HEIGHT : ESCORT_LIFT_CLEARANCE), 0);
        if (!loaded(clearance) || touchesBlocks(clearance) || level.containsAnyLiquid(exit)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(clearance.minX, clearance.minY, clearance.minZ),
                BlockPos.containing(clearance.maxX, clearance.maxY, clearance.maxZ))) {
            var fluid = level.getFluidState(pos);
            if (!fluid.isEmpty() && !fluid.is(fluidTag)) return false;
        }
        liftOff(carrying, dragon.position().add(0, rise + ESCORT_LIFTOFF_HEIGHT, 0));
        return true;
    }

    private void liftOff(boolean carrying, Vec3 destination) {
        clearCatchup();
        ridden = carrying;
        requestedLanding = false;
        unescortedLanding = false;
        returningFromCombat = false;
        blockedTicks = ownerGroundTicks = 0;
        nextPlan = 0;
        landing = waypoint = null;
        takeoff = destination;
        dragon.getNavigation().stop();
        dragon.setInSittingPose(false);
        dragon.setOrderedToSit(false);
        dragon.burningTarget = null;
        change(Phase.TAKEOFF);
    }

    public void travel(Vec3 input) {
        Phase phase = phase(dragon);
        boolean local = dragon.isControlledByLocalInstance();
        // On a remote piloted mount, vanilla accepts the rider's vehicle movement packets.
        if (!local) return;
        boolean manualFlight = phase != Phase.TAKEOFF && dragon.isVehicle();
        boolean swimmingLava = manualFlight && swimsInLava(dragon);
        Vec3 velocity;
        if (phase == Phase.TAKEOFF) {
            velocity = new Vec3(0, LIFT_SPEED, 0);
            if (takeoff != null && !ridden && dragon.getY() >= takeoff.y) velocity = Vec3.ZERO;
        } else if (phase == Phase.LANDING && landing != null && waypoint != null && !dragon.isVehicle()) {
            Vec3 goal = waypoint;
            velocity = towards(goal, goal.distanceToSqr(landing) < .01 ? .28 : cruiseSpeed(dragon), LAND_SPEED);
            if (goal.subtract(dragon.position()).horizontalDistanceSqr() < .04 && goal.y < dragon.getY())
                velocity = new Vec3(velocity.x, Math.min(velocity.y, -.035), velocity.z);
        } else if (manualFlight) {
            boolean jumping = dragon.getControllingPassenger() instanceof Player rider
                    && ((RiderJumpAccessor) rider).dragonmaid$riderJumping();
            Vec3 horizontal = new Vec3(input.x, 0, input.z);
            if (horizontal.lengthSqr() > 1) horizontal = horizontal.normalize();
            double speed = cruiseSpeed(dragon) * (swimmingLava ? LAVA_SWIM_SPEED_FACTOR : 1);
            horizontal = horizontal.yRot(-dragon.getYRot() * Mth.DEG_TO_RAD).scale(speed);
            double ascent = swimmingLava ? LAVA_RISE_SPEED : RIDDEN_ASCENT_SPEED;
            double descent = swimmingLava ? LAVA_DIVE_SPEED : RIDDEN_DESCENT_SPEED;
            velocity = new Vec3(horizontal.x, descend ? -descent : jumping ? ascent : 0, horizontal.z);
        } else if (waypointBoostSpeed > 0 && waypoint != null) {
            Vec3 offset = waypoint.subtract(dragon.position());
            double distance = offset.length();
            velocity = offset.scale(Math.min(.55, waypointBoostSpeed / Math.max(distance, .01)));
        } else {
            velocity = waypoint == null ? Vec3.ZERO : towards(waypoint, cruiseSpeed(dragon), LIFT_SPEED);
        }
        if (DragonForms.state(dragon).dragonmaid$hasSealSwiftness()) velocity = velocity.scale(1.2);
        Vec3 previous = dragon.getDeltaMovement();
        Vec3 step = previous.lerp(velocity, FLIGHT_RESPONSE);
        if (phase == Phase.AIR && !manualFlight && ownerGroundTicks == 0 && catchupBrakeTicks > 0) {
            double blend = 1 - catchupBrakeTicks-- / (double) CATCHUP_BRAKE_TICKS;
            double speed = step.length();
            double previousSpeed = previous.length();
            if (speed > .005 && speed < previousSpeed) {
                // Keep normal steering and ease only the loss of speed on rejoining the owner.
                double response = Mth.lerp(blend, CATCHUP_BRAKE_RESPONSE, FLIGHT_RESPONSE);
                step = step.scale(Mth.lerp(response / FLIGHT_RESPONSE, previousSpeed, speed) / speed);
            }
        }
        if (manualFlight) {
            double response = velocity.y == 0 ? RIDDEN_VERTICAL_BRAKING : RIDDEN_VERTICAL_RESPONSE;
            step = new Vec3(step.x, Mth.lerp(response, previous.y, velocity.y), step.z);
        }
        if (swimmingLava && step.y > 0) {
            // Stay at the surface until the regular takeoff hold and headroom checks pass.
            double rise = Math.max(0, dragon.getFluidHeight(FluidTags.LAVA) - LAVA_SURFACE_DEPTH);
            step = new Vec3(step.x, Math.min(step.y, rise), step.z);
        }
        if (step.lengthSqr() < .000025) step = Vec3.ZERO;
        var swept = bodyBox().expandTowards(step);
        if (!loaded(swept)) step = Vec3.ZERO;
        if (step.lengthSqr() > 0 && dragon.isVehicle() && touchesBlocks(bodyBox().move(step))) {
            // Vanilla moves the dragon's hitbox. Separately keep the rider below ceilings.
            if (step.y > 0) step = new Vec3(step.x, 0, step.z);
            if (step.horizontalDistanceSqr() > 0 && touchesBlocks(bodyBox().move(step)))
                step = new Vec3(0, step.y, 0);
        }
        // Let vanilla clip collisions and keep the normal entity/vehicle position sync.
        dragon.resetFallDistance();
        Vec3 start = dragon.position();
        dragon.setDeltaMovement(step);
        dragon.move(MoverType.SELF, step);
        Vec3 moved = dragon.position().subtract(start);
        dragon.setDeltaMovement(moved);
        if (swimmingLava) dragon.calculateEntityAnimation(false);
        if (!dragon.isVehicle() && moved.horizontalDistanceSqr() > .0004
                && !AirTridentThrow.playing(dragon) && !hasBreathFacing(dragon)) {
            float yaw = (float) Math.toDegrees(Math.atan2(-moved.x, moved.z));
            dragon.setYRot(dragon.getYRot() + Mth.clamp(Mth.wrapDegrees(yaw - dragon.getYRot()), -22, 22));
            dragon.yBodyRot = dragon.getYRot();
        }
        if (!dragon.level().isClientSide) {
            if (step.lengthSqr() > .001 && moved.lengthSqr() < .0001) {
                if (++blockedTicks >= 3) nextPlan = 0;
                if (phase == Phase.TAKEOFF && blockedTicks >= 3
                        && (hasFooting() || dragon.isInWaterOrBubble() || dragon.isInLava())) reset();
            } else blockedTicks = 0;
        }
    }

    private Vec3 towards(Vec3 point, double horizontalSpeed, double verticalSpeed) {
        Vec3 offset = point.subtract(dragon.position());
        double horizontal = Math.min(horizontalSpeed, offset.horizontalDistance() * .34);
        Vec3 flat = new Vec3(offset.x, 0, offset.z).normalize().scale(horizontal);
        return new Vec3(flat.x, Mth.clamp(offset.y * .34, -verticalSpeed, verticalSpeed), flat.z);
    }

    private Vec3 boostRoute(Vec3 goal, double speed) {
        Vec3 origin = dragon.position();
        Vec3 offset = goal.subtract(origin);
        Vec3 ahead = offset.normalize().scale(Math.min(offset.length(), speed * CATCHUP_PLAN_INTERVAL + 2));
        AABB box = bodyBox();
        // A few short sweeps bound the terrain checked even when climbing or diving diagonally.
        int segments = Mth.ceil(ahead.length() / 3);
        if (segments == 0) return null;
        Vec3 segment = ahead.scale(1.0 / segments);
        for (int index = 0; index < segments; index++) {
            AABB swept = box.expandTowards(segment);
            if (!loaded(swept) || touchesBlocks(swept) || dragon.level().containsAnyLiquid(swept)) return null;
            box = box.move(segment);
        }
        return origin.add(ahead);
    }

    private Vec3 route(Vec3 goal) {
        Vec3 origin = dragon.position();
        Vec3 offset = goal.subtract(origin);
        double length = offset.length();
        Vec3 probe = origin.add(offset.scale(length > 4 ? 4 / length : 1));
        if (corridor(probe)) return length > 4 ? probe : goal;
        Vec3 up = origin.add(0, 1.5, 0);
        Vec3 raised = probe.add(0, 1.5, 0);
        if (corridor(up)) {
            if (corridor(raised)) return raised;
            // Just outside a roof edge, the diagonal can clip the eaves even
            // though the dragon can climb first and then fly over them.
            if (goal.y > origin.y + .5) return up;
        }
        Vec3 direction = new Vec3(offset.x, 0, offset.z).normalize();
        if (direction.lengthSqr() < .01) return corridor(up) ? up : null;
        for (int angle : BYPASS_ANGLES) {
            Vec3 candidate = origin.add(direction.yRot(angle * Mth.DEG_TO_RAD).scale(2.5));
            if (corridor(candidate)) return candidate;
        }
        return null;
    }

    private boolean corridor(Vec3 end) {
        Vec3 start = dragon.position();
        int samples = Math.max(1, Mth.ceil(start.distanceTo(end) / .5));
        for (int step = 1; step <= samples; step++)
            if (!clear(start.lerp(end, step / (double) samples))) return false;
        return true;
    }

    private void beginLanding(Vec3 point, Vec3 approach) {
        landing = point;
        waypoint = approach;
        change(Phase.LANDING);
        releaseOrbit();
    }

    private Vec3 indoorLandingApproach(Vec3 point) {
        if (corridor(point)) return point;
        // Move past the roof edge at the current altitude, then descend in the clear column.
        Vec3 above = new Vec3(point.x, dragon.getY(), point.z);
        AABB descent = bodyBox().move(point.subtract(dragon.position())).expandTowards(0, above.y - point.y, 0);
        return loaded(descent) && !touchesBlocks(descent) && !dragon.level().containsAnyLiquid(descent)
                && corridor(above) ? above : null;
    }

    private Vec3 findLanding(Vec3 anchor, double minimumY, boolean indoorArrival) {
        BlockPos center = BlockPos.containing(anchor);
        var collision = CollisionContext.of(dragon);
        Vec3 best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        // A small, loaded search around the owner. Include the column under the mount for manual landing.
        int radius = indoorArrival ? INDOOR_LANDING_RADIUS : 2;
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (!indoorArrival && !ridden && anchor.distanceToSqr(dragon.position()) > 1 && x * x + z * z < 4) continue;
                BlockPos top = center.offset(x, 1, z);
                if (!dragon.level().hasChunkAt(top) || indoorArrival && !exposed(top)) continue;
                int drop = requestedLanding ? 18 : 3;
                for (int depth = 0; depth <= drop; depth++) {
                    BlockPos support = top.below(depth + 1);
                    if (dragon.level().isOutsideBuildHeight(support)) break;
                    var state = dragon.level().getBlockState(support);
                    if (!state.getFluidState().isEmpty()) break;
                    var shape = state.getCollisionShape(dragon.level(), support, collision);
                    if (shape.isEmpty()) continue;
                    double y = support.getY() + shape.max(Direction.Axis.Y);
                    if (y < minimumY || indoorArrival && y > dragon.getY()) break;
                    Vec3 point = new Vec3(support.getX() + .5, y, support.getZ() + .5);
                    BlockPos feet = BlockPos.containing(point.add(0, .01, 0));
                    var box = bodyBox().move(point.subtract(dragon.position()));
                    if (!loaded(box.inflate(1, 0, 1))) break;
                    var path = HumanoidHazards.pathType(dragon, dragon.level(), feet.getX(), feet.getY(), feet.getZ(),
                            WalkNodeEvaluator.getBlockPathTypeStatic(dragon.level(), feet.mutable()));
                    double score = point.distanceToSqr(dragon.position());
                    if (path != BlockPathTypes.DAMAGE_OTHER && path != BlockPathTypes.DAMAGE_FIRE
                            && path != BlockPathTypes.DANGER_OTHER && path != BlockPathTypes.DANGER_FIRE
                            && path != BlockPathTypes.BLOCKED
                            && score < bestScore && clear(point)
                            && dragon.level().getBlockCollisions(dragon, box.move(0, -.01, 0)).iterator().hasNext()
                            && (!indoorArrival || indoorLandingApproach(point) != null)) {
                        best = point;
                        bestScore = score;
                    }
                    break;
                }
            }
        }
        return best;
    }

    private AABB bodyBox() {
        if (!(dragon.getFirstPassenger() instanceof Player pilot)) return dragon.getBoundingBox();
        double seat = HumanoidGroundMount.seatHeight(dragon);
        AABB passenger = pilot.getBoundingBox().move(dragon.getX() - pilot.getX(),
                dragon.getY() + seat - pilot.getY(), dragon.getZ() - pilot.getZ());
        return dragon.getBoundingBox().minmax(passenger);
    }

    private boolean clear(Vec3 point) {
        Vec3 offset = point.subtract(dragon.position());
        AABB box = bodyBox().move(offset);
        // A dragon and its own passenger can occupy the same space. The seat box
        // adds terrain clearance; test other entities against the dragon body only.
        return loaded(box) && !touchesBlocks(box)
                && dragon.level().getEntityCollisions(dragon, dragon.getBoundingBox().move(offset)).isEmpty()
                && !dragon.level().containsAnyLiquid(box);
    }

    private boolean loaded(AABB box) {
        var level = dragon.level();
        return box.minY >= level.getMinBuildHeight() && box.maxY <= level.getMaxBuildHeight()
                && level.getWorldBorder().isWithinBounds(box)
                && level.hasChunksAt(Mth.floor(box.minX), Mth.floor(box.minZ), Mth.floor(box.maxX), Mth.floor(box.maxZ));
    }

    private boolean touchesBlocks(AABB box) {
        return dragon.level().getBlockCollisions(dragon, box).iterator().hasNext();
    }

    private boolean hasFooting() {
        AABB box = dragon.getBoundingBox();
        var feet = new AABB(box.minX, box.minY - .02, box.minZ, box.maxX, box.minY, box.maxZ);
        return loaded(feet) && dragon.level().getBlockCollisions(dragon, feet).iterator().hasNext();
    }

    private void change(Phase next) {
        if (phase(dragon) != next) {
            int tick = (int) dragon.level().getGameTime() & 0x7fff;
            ((Access) dragon).dragonmaid$flightData((tick << 3) | next.ordinal());
        }
    }
}
