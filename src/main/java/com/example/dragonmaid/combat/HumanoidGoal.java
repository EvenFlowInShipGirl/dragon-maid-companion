package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.animation.BreathState;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidWater;
import com.example.dragonmaid.compat.HumanoidForge;
import com.example.dragonmaid.entity.DragonTridentFlight;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import java.util.EnumSet;

/** Owns the humanoid movement flags, leaving the original goals available in dragon form. */
public final class HumanoidGoal extends Goal {
    public static final int MOUNTED_DIRECT_STRIKE_ACTION = 15;
    private static final int MOUNTED_DIRECT_STRIKE_POSE_TICKS = 6;
    private static final double MELEE_PURSUIT_RANGE = 4.0;
    private final EntityDragonBase dragon;
    private final GuardEscort escort;
    private final HumanoidHome home;
    private final HumanoidTailSweep tailSweep;
    private final HumanoidArmedSweep armedSweep;
    private final HumanoidWingThrust wingThrust;
    private final HumanoidIdleLook idleLook;
    private final DragonKatanaOpener katana;
    private int meleeCooldown;
    private int tailSweepCooldown;
    private int breathCooldown;
    private int breathTicks;
    private int windupTicks;
    private int burstElapsed;
    private LivingSealCombat.Attack sealBreath;
    private int chargeCooldown;
    private HumanoidMeleeTiming melee;
    private LivingEntity meleeTarget;
    private int lightningReserve = -1;
    private int lightningUseRemainder;
    private int lightningRecoveryRemainder;
    private int lightningTicks;
    private int lightningAimTicks;
    private boolean lightningExhausted;
    private LivingEntity previousTarget;
    private boolean defendingThisTick;
    private boolean flightCombat;
    private boolean mountedCombat;
    private int mountedDirectStrikePoseTicks;
    private long airThrowStarted = -1;
    private LivingEntity airThrowTarget;
    private ItemStack preparedTrident = ItemStack.EMPTY;
    private double preparedAimHeight;

    public HumanoidGoal(EntityDragonBase dragon) {
        this.dragon = dragon;
        this.escort = new GuardEscort(dragon);
        this.home = new HumanoidHome(dragon);
        this.tailSweep = new HumanoidTailSweep(dragon);
        this.armedSweep = new HumanoidArmedSweep(dragon);
        this.wingThrust = new HumanoidWingThrust(dragon);
        this.idleLook = new HumanoidIdleLook(dragon);
        this.katana = new DragonKatanaOpener(dragon);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    public CompoundTag saveCombatState() {
        // Cancel a saved burst into its normal recovery without interrupting the live entity's attack.
        int recovery = windupTicks > 0 || breathTicks > 0
                ? Math.max(breathCooldown, recoveryTicks()) : breathCooldown;
        int reserve = lightningReserve < 0 ? HumanoidCombatState.lightningCapacity(dragon.getDragonStage()) : lightningReserve;
        CompoundTag saved = new HumanoidCombatState(meleeCooldown, recovery, chargeCooldown, reserve, lightningExhausted, lightningUseRemainder, tailSweepCooldown)
                .save(dragon.getDragonStage());
        saved.putInt("ArmedTailCooldown", armedSweep.cooldown());
        saved.putInt("WaterfowlCooldown", armedSweep.waterfowlCooldown());
        return saved;
    }

    public void loadCombatState(CompoundTag dragonMaid) {
        HumanoidCombatState state = HumanoidCombatState.read(dragonMaid, dragon.getDragonStage());
        meleeCooldown = state.meleeCooldown();
        tailSweepCooldown = state.tailSweepCooldown();
        breathCooldown = state.breathCooldown();
        chargeCooldown = state.chargeCooldown();
        lightningReserve = state.lightningReserve();
        lightningExhausted = state.lightningExhausted();
        lightningUseRemainder = state.lightningUseRemainder();
        // Targets, prepared shots and animation phases belong to the old world instance.
        windupTicks = breathTicks = burstElapsed = lightningTicks = lightningAimTicks = 0;
        mountedDirectStrikePoseTicks = 0;
        melee = null;
        meleeTarget = null;
        clearPreparedThrow();
        previousTarget = null;
        tailSweep.cancel();
        katana.cancel();
        katana.leave();
        armedSweep.loadCooldown(dragonMaid.getCompound(HumanoidCombatState.KEY).getInt("ArmedTailCooldown"));
        armedSweep.loadWaterfowlCooldown(dragonMaid.getCompound(HumanoidCombatState.KEY).getInt("WaterfowlCooldown"));
        wingThrust.cancel();
        wingThrust.refresh();
        escort.reset();
        dragon.setTarget(null);
        dragon.burningTarget = null;
        HumanoidCombat.stopBreath(dragon);
        DragonForms.state(dragon).dragonmaid$setAction(0);
    }
    @Override public boolean canUse() { return DragonForms.isHumanoid(dragon) && !dragon.isVehicle(); }
    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    /** IAF marks resting dragons immobile, which skips Mob.serverAiStep entirely. */
    public void tickImmobileLook() {
        if (!dragon.isImmobile()) return; // Normal AI already advanced the controls.
        if (!HumanoidIdleLook.seatedGlance(dragon)) { idleLook.reset(); return; }
        idleLook.tick();
        dragon.getLookControl().tick();
        HumanoidIdleLook.limitSeatedHead(dragon);
    }

    @Override public void stop() {
        if (!mountedCombat || !dragon.isVehicle()) stop(true);
    }

    private void stop(boolean resetIdleLook) {
        DragonShield.of(dragon).lower(dragon);
        if (resetIdleLook) idleLook.reset();
        tailSweep.cancel();
        katana.cancel();
        katana.leave();
        armedSweep.cancel();
        wingThrust.cancel();
        wingThrust.observeCombat();
        home.reset();
        dragon.getNavigation().stop();
        HumanoidCombat.stopBreath(dragon);
        DragonForms.state(dragon).dragonmaid$setAction(0);
        dragon.burningTarget = null;
        cancelBurst();
        escort.reset();
        lightningAimTicks = 0;
        melee = null;
        meleeTarget = null;
        mountedDirectStrikePoseTicks = 0;
        clearPreparedThrow();
        previousTarget = null;
        BreathAnimationSync.flush(dragon);
    }

    private void cancelBurst() {
        BreathAnimationSync.phase(dragon, BreathState.CANCEL);
        if (windupTicks > 0 || breathTicks > 0) breathCooldown = recoveryTicks();
        windupTicks = 0;
        breathTicks = 0;
        burstElapsed = 0;
        sealBreath = null;
    }

    private void recoverLightning() {
        if (!(dragon instanceof EntityLightningDragon)) return;
        int capacity = BreathProfile.forStage(dragon.getDragonStage()).stage() * 20;
        int bonus = BoneSealCombat.recoverySpeed(dragon);
        int extraTenths = bonus == 0 ? 0 : bonus + lightningRecoveryRemainder;
        lightningRecoveryRemainder = extraTenths % 10;
        int remaining = Math.min(capacity * 10, lightningReserve * 10 - lightningUseRemainder + 10 + extraTenths / 10);
        lightningReserve = (remaining + 9) / 10;
        lightningUseRemainder = lightningReserve * 10 - remaining;
        if (remaining == capacity * 10) {
            lightningExhausted = false;
            lightningRecoveryRemainder = 0;
        }
    }

    private int recoveryTicks() {
        return BoneSealCombat.recoveryTicks(dragon,
                DragonAccessories.breathRecoveryTicks(dragon, DragonMaidConfig.BREATH_RECOVERY.get()));
    }

    private boolean consumeLightning() {
        int cost = DragonAccessories.enhancesBreath(dragon) ? 9 : 10;
        int remaining = Math.max(0, lightningReserve * 10 - lightningUseRemainder - cost);
        lightningReserve = (remaining + 9) / 10;
        lightningUseRemainder = lightningReserve * 10 - remaining;
        return remaining == 0;
    }

    private void moveWhileGuarding(LivingEntity owner, LivingEntity target, BreathProfile profile, double reach) {
        if (owner != null) escort.move(owner, target, profile, true, reach);
        else if (dragon.distanceToSqr(target) <= reach * reach) dragon.getNavigation().stop();
        else if (dragon.getNavigation().isDone() || dragon.tickCount % 10 == 0)
            dragon.getNavigation().moveTo(target, 1.0);
    }

    private void launchCharge(LivingEntity target) {
        if (dragon.getDragonStage() >= 5 && chargeCooldown == 0 && SafeDragonCharges.launch(dragon, target) != null) {
            chargeCooldown = DragonMaidConfig.CHARGE_COOLDOWN.get();
        }
    }

    private void launchRiderCharge(Vec3 aim) {
        if (chargeCooldown == 0 && SafeDragonCharges.launch(dragon, aim) != null)
            chargeCooldown = DragonMaidConfig.CHARGE_COOLDOWN.get();
    }

    @Override public void tick() {
        if (dragon.isVehicle()) return;
        wingThrust.observeCombat();
        leaveMountedCombat();
        BreathAnimationSync.beginTick(dragon);
        defendingThisTick = false;
        try {
            HumanoidMeleeTiming previous = melee;
            tickCombat();
            finishUnchainedStrike(previous);
        } finally {
            if (!defendingThisTick) DragonShield.of(dragon).lower(dragon);
            // Combine a wave, a successful charge and a final-shot END in one snapshot.
            BreathAnimationSync.flush(dragon);
        }
    }

    private void beginStrike(LivingEntity target) {
        katana.consumeOpening();
        var selectedMode = DragonMaidConfig.HUMANOID_MELEE_MODE.get();
        if (selectedMode != HumanoidMeleeMode.ANIMATED) {
            melee = null;
            meleeTarget = null;
            DragonForms.state(dragon).dragonmaid$setAction(0);
            meleeCooldown = DragonCombatAccessories.wild(dragon) ? 20 : HumanoidCombatState.MAX_MELEE_COOLDOWN;
            double reach = HumanoidCombat.clawReach(dragon);
            HumanoidCombat.claw(dragon, reach, target, DragonCombatAccessories.clawRadius(dragon, reach));
            return;
        }
        long now = dragon.level().getGameTime();
        var weapon = DragonHands.availableMainHand(dragon);
        meleeTarget = target;
        melee = HumanoidMeleeTiming.begin(melee, !weapon.isEmpty(), SpecialWeapons.fireAxe(dragon, weapon),
                SpecialWeapons.trained(dragon) && SpecialWeapons.isIceTrident(dragon, weapon),
                DragonCombatAccessories.wild(dragon), now);
        meleeCooldown = melee.duration();
        DragonForms.state(dragon).dragonmaid$setMeleeMotion(melee.encode());
    }

    private void finishUnchainedStrike(HumanoidMeleeTiming previous) {
        if (previous == null || previous != melee || previous.exiting()) return;
        long now = dragon.level().getGameTime();
        if (now - previous.start() < previous.duration()) return;
        meleeTarget = null;
        int action = DragonForms.state(dragon).dragonmaid$getAction();
        if (action == 0 || action == 1) {
            melee = previous.exit(now);
            DragonForms.state(dragon).dragonmaid$setMeleeMotion(melee.encode());
        } else {
            melee = null; // tail, forge, roar or breath has already taken the pose
        }
    }

    private boolean tickCommittedStrike() { return tickCommittedStrike(null); }

    private boolean tickCommittedStrike(Player pilot) {
        if (melee == null) return false;
        var state = DragonForms.state(dragon);
        long age = dragon.level().getGameTime() - melee.start();
        if (DragonMaidConfig.HUMANOID_MELEE_MODE.get() != HumanoidMeleeMode.ANIMATED
                || state.dragonmaid$getAction() != 1 || dragon.isModelDead() || pilot == null && dragon.getCommand() == 1
                || dragon.isSleeping() || dragon.isPassenger() || dragon.isNoAi()
                || age < 0 || age > melee.duration() || age == melee.duration() && melee.exiting()) {
            melee = null;
            meleeTarget = null;
            clearPreparedThrow();
            if (state.dragonmaid$getAction() == 1) state.dragonmaid$setAction(0);
            return false;
        }
        if (age == melee.duration()) {
            if (melee.throwingTrident()) {
                melee = null;
                meleeTarget = null;
                clearPreparedThrow();
            }
            return false; // let normal combat selection choose the next attack
        }
        LivingEntity owner = GuardEscort.owner(dragon);
        LivingEntity target = melee.exiting() ? dragon.getTarget() : meleeTarget;
        if (pilot == null && target != null && target.isAlive()) {
            dragon.getLookControl().setLookAt(target, 30, 30);
        }
        if (melee.throwingTrident()) {
            dragon.getNavigation().stop();
            idleLook.reset();
            var profile = BreathProfile.forDragon(dragon);
            boolean canAim = target != null && (dragon.getCommand() != 2 || owner != null)
                    && HumanoidTargetGoal.isEnemy(dragon, target) && GuardEscort.reachableTarget(dragon, target);
            if (age <= melee.hitTick() && !tickTargetedThrow(canAim ? target : null, profile, age == melee.hitTick())) {
                melee = null;
                meleeTarget = null;
                clearPreparedThrow();
                state.dragonmaid$setAction(0);
                return false;
            }
            if (!canAim || tickBreath(target, profile, true) != 2) {
                HumanoidCombat.stopBreath(dragon);
                recoverLightning();
            }
            return true;
        }
        double baseReach = HumanoidCombat.clawReach(dragon);
        if (!melee.exiting() && age == melee.hitTick()
                && (!melee.axe() || SpecialWeapons.fireAxe(dragon, DragonHands.availableMainHand(dragon)))
                && (!melee.trident() || SpecialWeapons.isIceTrident(dragon, DragonHands.availableMainHand(dragon)))
                && (pilot == null ? dragon.getCommand() != 2 || owner != null : HumanoidFlight.groundedForMelee(dragon))) {
            HumanoidCombat.claw(dragon, baseReach, meleeTarget,
                    HumanoidCombat.PRIMARY_SAFETY_REACH + SpecialWeapons.longswordExtraReach(dragon));
        }
        if (pilot != null) {
            tickRiderBreath(pilot, !melee.exiting(), true);
            return true;
        }
        idleLook.reset();
        boolean canPursue = target != null && (dragon.getCommand() != 2 || owner != null)
                && HumanoidTargetGoal.isEnemy(dragon, target) && GuardEscort.reachableTarget(dragon, target);
        var profile = BreathProfile.forDragon(dragon);
        if (canPursue) {
            double reach = DragonCombatAccessories.clawRadius(dragon, baseReach);
            if (owner != null) {
                escort.move(owner, target, profile, true, reach);
            } else if (dragon.distanceToSqr(target) <= reach * reach && dragon.hasLineOfSight(target)) {
                dragon.getNavigation().stop();
            } else if (dragon.tickCount % (dragon.getNavigation().isDone() ? 5 : 10) == 0) {
                dragon.getNavigation().moveTo(target, 1.1);
            }
        } else dragon.getNavigation().stop();
        boolean canBreathe = canPursue && !melee.exiting();
        int breathAction = canBreathe ? tickBreath(target, profile, true) : 0;
        if (!canBreathe) cancelBurst();
        if (breathAction != 2) { HumanoidCombat.stopBreath(dragon); recoverLightning(); }
        return true;
    }

    private boolean breathReady() {
        return dragon instanceof EntityLightningDragon ? !lightningExhausted && lightningReserve > 0
                : windupTicks > 0 || breathTicks > 0 || breathCooldown == 0;
    }

    private boolean lightningTargetTooClose(LivingEntity target) {
        double reach = DragonCombatAccessories.clawRadius(dragon, HumanoidCombat.clawReach(dragon));
        return dragon.distanceToSqr(target) <= reach * reach;
    }

    /** Advance the same resource/cooldown clock without taking ownership of a committed melee pose. */
    private int tickBreath(LivingEntity target, BreathProfile profile, boolean meleeOverlay) {
        return tickBreath(target, profile, meleeOverlay, null);
    }

    private int tickBreath(LivingEntity target, BreathProfile profile, boolean meleeOverlay, Vec3 riderAim) {
        if (dragon instanceof EntityLightningDragon) {
            if (meleeOverlay || riderAim == null && lightningTargetTooClose(target)) {
                cancelBurst();
                lightningAimTicks = 0;
                return 0;
            }
        }
        // Most melee ticks fall inside breath recovery: do not cast aim/cover rays then.
        if (!breathReady()) { lightningAimTicks = 0; return 0; }
        boolean usedBreath = false, charging = false;
        boolean visible = target != null && dragon.hasLineOfSight(target);
        boolean inBreathRange = target != null && profile.inRange(dragon, target);
        boolean clearShot = riderAim != null || profile.canHit(dragon, target);
        Vec3 aim = riderAim != null ? riderAim : target.getBoundingBox().getCenter();
        // Preparation survives repositioning; fire/ice emission requires a real shot, not a timeout.
        if (dragon instanceof EntityLightningDragon) {
            int maxAim = DragonMaidConfig.BREATH_WINDUP.get();
            BreathAnimationSync.begin(dragon, maxAim, true, meleeOverlay);
            lightningAimTicks = Math.min(maxAim, lightningAimTicks + 1);
            BreathAnimationSync.preparationRemaining(dragon, maxAim - lightningAimTicks);
            if (clearShot || GuardEscort.owner(dragon) != null && lightningAimTicks >= maxAim) {
                if (dragon.getDragonStage() >= 5 && visible && inBreathRange && chargeCooldown > 0)
                    BreathAnimationSync.forecast(dragon, chargeCooldown);
                // Once firing, moving out of range does not add another aim delay.
                lightningAimTicks = maxAim;
                if (BreathAnimationSync.activate(dragon)) wingThrust.refresh();
                boolean emit = lightningTicks++ % 10 == 0;
                HumanoidCombat.breath(dragon, aim, emit);
                if (emit && meleeOverlay) BreathAnimationSync.shot(dragon, BreathState.WAVE);
                if (visible && inBreathRange) launchCharge(target);
                else if (riderAim != null && emit) launchRiderCharge(riderAim);
                usedBreath = true;
                if (consumeLightning()) {
                    lightningExhausted = true;
                    BreathAnimationSync.phase(dragon, BreathState.END);
                }
            } else charging = true;
        } else {
            if (breathTicks == 0 && windupTicks == 0 && breathCooldown == 0) {
                windupTicks = DragonMaidConfig.BREATH_WINDUP.get();
                burstElapsed = 0;
                sealBreath = null;
                BreathAnimationSync.begin(dragon, windupTicks, false, meleeOverlay);
            }
            if (clearShot) {
                int until = windupTicks > 0 ? windupTicks
                        : (BreathProfile.EMIT_INTERVAL - burstElapsed % BreathProfile.EMIT_INTERVAL) % BreathProfile.EMIT_INTERVAL;
                BreathAnimationSync.forecast(dragon, until);
            }
            if (windupTicks > 0) {
                charging = true;
                windupTicks--;
                BreathAnimationSync.preparationRemaining(dragon, windupTicks);
                if (windupTicks == 0) {
                    breathTicks = profile.duration();
                    BreathAnimationSync.phase(dragon, BreathState.READY);
                }
            } else if (breathTicks > 0 && clearShot) {
                boolean emit = burstElapsed % BreathProfile.EMIT_INTERVAL == 0;
                if (burstElapsed == 0) sealBreath = LivingSealCombat.beginAttack(dragon);
                HumanoidCombat.breath(dragon, aim, emit, sealBreath);
                if (emit && visible && inBreathRange) launchCharge(target);
                else if (riderAim != null && emit) launchRiderCharge(riderAim);
                burstElapsed++;
                usedBreath = true;
                if (--breathTicks == 0) {
                    sealBreath = null;
                    breathCooldown = recoveryTicks();
                    BreathAnimationSync.phase(dragon, BreathState.END);
                }
            } else charging = true; // Hold the prepared/remaining burst until the target can be reached.
        }
        return usedBreath ? 2 : charging ? 3 : 0;
    }

    private void advanceCooldowns() {
        if (lightningReserve < 0) lightningReserve = BreathProfile.forStage(dragon.getDragonStage()).stage() * 20;
        if (meleeCooldown > 0) meleeCooldown--;
        if (tailSweepCooldown > 0) tailSweepCooldown--;
        if (breathCooldown > 0) breathCooldown--;
        if (chargeCooldown > 0) chargeCooldown--;
    }

    private void tickCombat() {
        advanceCooldowns();
        var flight = HumanoidFlight.phase(dragon);
        if (flight != HumanoidFlight.Phase.GROUND) {
            if (!flightCombat) {
                stop();
                flightCombat = true;
            }
            tickAutonomousFlightCombat(flight);
            if (flight == HumanoidFlight.Phase.TOUCHDOWN) {
                LivingEntity owner = GuardEscort.owner(dragon);
                if (owner == null || dragon.isOrderedToSit()) dragon.getNavigation().stop();
                else if (dragon.onGround() && !dragon.isInWaterOrBubble())
                    escort.followDuringTouchdown(owner, HumanoidFlight.of(dragon).landedNearShelter(owner));
            }
            return;
        }
        if (flightCombat) {
            clearPreparedThrow();
            flightCombat = false;
        }
        // An active full-body attack owns this tick before forge work, escort teleports,
        // look control, roar, breath, or ordinary melee can turn/move the dragon.
        armedSweep.observe(dragon.getTarget());
        katana.observe(dragon.getTarget());
        if (armedSweep.tick() || wingThrust.tick() || tailSweep.tick()) {
            if (armedSweep.waterfowlAttack()) katana.consumeOpening();
            cancelBurst();
            lightningAimTicks = 0;
            idleLook.reset();
            home.reset();
            HumanoidCombat.stopBreath(dragon);
            recoverLightning();
            return;
        }
        if (katana.tick()) {
            HumanoidCombat.stopBreath(dragon);
            recoverLightning();
            return;
        }
        if (tickCommittedStrike()) return;
        boolean working = HumanoidForge.isWorking(dragon);
        if (working) home.reset();
        if (HumanoidForge.tryWork(dragon)) {
            if (!working) wingThrust.refresh();
            idleLook.reset();
            cancelBurst();
            escort.reset();
            lightningAimTicks = 0;
            recoverLightning();
            return;
        }
        if (dragon.isModelDead() || dragon.isSleeping() || dragon.isPassenger()) {
            stop();
            recoverLightning();
            return;
        }
        if (dragon.getCommand() == 1) {
            // Keep a vanilla-duration glance alive across rest ticks. All movement
            // and combat still stop; sleeping and lightning retain their old rules.
            stop(false);
            idleLook.tick();
            recoverLightning();
            return;
        }
        if (!dragon.isUsingItem() && DragonForms.state(dragon).dragonmaid$getAction() == BladeMotion.LONG_RIPOSTE
                && BladeMotion.age(dragon) < BladeMotion.RIPOSTE_TICKS) return;
        LivingEntity owner = GuardEscort.owner(dragon);
        if (owner != null) escort.tryTeleport(owner);
        else escort.reset();
        LivingEntity target = dragon.getTarget();
        // Even a target rejected by our guard rules resets the native post-combat sleep wait.
        if (target != null) home.reset();
        if (target != null && (dragon.getCommand() == 2 && owner == null || !HumanoidTargetGoal.isEnemy(dragon, target)
                || !GuardEscort.reachableTarget(dragon, target))) {
            dragon.setTarget(null);
            target = null;
        }
        if (target != null || dragon.getCommand() != 0) home.reset();
        if (owner != null && dragon.getDragonStage() >= 4 && HumanoidFlight.of(dragon).walkToTakeoff(owner)) {
            idleLook.reset();
            if (windupTicks > 0 || breathTicks > 0 || lightningAimTicks > 0) cancelBurst();
            lightningAimTicks = 0;
            HumanoidCombat.stopBreath(dragon);
            recoverLightning();
            DragonForms.state(dragon).dragonmaid$setAction(0);
            return;
        }
        if (target != previousTarget) {
            // Re-aim immediately; preserve preparation, remaining burst shots and lightning reserve.
            escort.targetChanged();
            if (target == null) DragonShield.of(dragon).forgetRangedPressure();
            previousTarget = target;
        }
        boolean usedBreath = false;
        boolean charging = false;
        BreathProfile profile = BreathProfile.forDragon(dragon);
        double baseReach = HumanoidCombat.clawReach(dragon);
        double reach = DragonCombatAccessories.clawRadius(dragon, baseReach);
        boolean pursueMelee = false;
        if (target != null) {
            dragon.getLookControl().setLookAt(target, 30, 30);
            double distance = dragon.distanceTo(target);
            boolean visible = dragon.hasLineOfSight(target);
            DragonShield shield = DragonShield.of(dragon);
            double tailReach = HumanoidTailSweep.reach(dragon);
            if (melee == null && !HumanoidRoar.isRoaring(dragon)
                    && shield.defendWhileApproaching(dragon, distance, Math.max(reach, tailReach))) {
                defendingThisTick = true;
                idleLook.reset();
                cancelBurst();
                lightningAimTicks = 0;
                HumanoidCombat.stopBreath(dragon);
                recoverLightning();
                moveWhileGuarding(owner, target, profile, reach);
                return;
            }
            if (meleeCooldown == 0) {
                boolean canAdvance = owner == null || escort.canAdvanceForAttack(owner);
                if ((canAdvance && armedSweep.tryWaterfowl(target)) || wingThrust.tryStart(target, visible, distance)) {
                    beginExclusiveStrike();
                    return;
                }
                if (canAdvance && armedSweep.canApproachWaterfowl(target)) {
                    if (owner != null) escort.move(owner, target, profile, true, reach);
                    else if (dragon.getNavigation().isDone() || dragon.tickCount % 10 == 0)
                        dragon.getNavigation().moveTo(target, 1.1);
                    // Give the pursuit a chance to build movement before choosing a stationary attack.
                    if (!dragon.getNavigation().isDone()) {
                        cancelBurst();
                        lightningAimTicks = 0;
                        HumanoidCombat.stopBreath(dragon);
                        recoverLightning();
                        idleLook.reset();
                        DragonForms.state(dragon).dragonmaid$setAction(0);
                        return;
                    }
                }
            }
            if (meleeCooldown == 0 && katana.tryStart(target, visible, distance)) {
                idleLook.reset();
                cancelBurst();
                lightningAimTicks = 0;
                HumanoidCombat.stopBreath(dragon);
                recoverLightning();
                return;
            }
            // A special may start only between complete attacks, before shield/roar/breath
            // selection. Its independent cooldown is not the ordinary tail cooldown.
            if (meleeCooldown == 0 && armedSweep.tryStart(target)) {
                beginExclusiveStrike();
                return;
            }
            if (windupTicks == 0 && breathTicks == 0 && lightningAimTicks == 0 && !HumanoidRoar.isRoaring(dragon)
                    && shield.canDefend(dragon, target, visible, distance)) {
                if (melee != null && !melee.exiting()) {
                    // The strike just ended. Play its authored exit before the left arm takes over.
                    melee = melee.exit(dragon.level().getGameTime());
                    meleeTarget = null;
                    DragonForms.state(dragon).dragonmaid$setMeleeMotion(melee.encode());
                    return;
                }
                if (shield.raise(dragon)) {
                    defendingThisTick = true;
                    idleLook.reset();
                    HumanoidCombat.stopBreath(dragon);
                    if (shield.longswordRaised(dragon)) moveWhileGuarding(owner, target, profile, reach);
                    else {
                        dragon.getNavigation().stop();
                        DragonForms.state(dragon).dragonmaid$setAction(0);
                    }
                    recoverLightning();
                    return;
                }
            }
            // A wild pendant makes close targets worth closing on instead of repeatedly
            // preparing ranged attacks; attack hitboxes themselves remain unchanged.
            boolean rekindleHydra = KnowledgeSupport.needsHydraFire(dragon, target);
            boolean wildMelee = !rekindleHydra && DragonCombatAccessories.wild(dragon) && visible && distance <= 6.0;
            double meleeApproach = Math.max(MELEE_PURSUIT_RANGE, reach);
            // Save the roar for ranged openings, including the recovery between breath rounds.
            if (visible && distance > Math.max(meleeApproach, tailReach) && !wildMelee && !rekindleHydra
                    && melee == null && meleeCooldown == 0 && !HumanoidRoar.isRoaring(dragon)
                    && windupTicks == 0 && breathTicks == 0 && lightningAimTicks == 0 && !dragon.isBreathingFire()) {
                HumanoidRoar.tryRoar(dragon);
            }
            if (HumanoidRoar.isRoaring(dragon)) {
                idleLook.reset();
                if (owner != null) escort.move(owner, target, profile, false, reach);
                else dragon.getNavigation().stop();
                HumanoidCombat.stopBreath(dragon);
                recoverLightning();
                DragonForms.state(dragon).dragonmaid$setAction(5);
                return;
            }
            // In reach, keep the ordinary strike/chain and layer only a short mouth/torso recoil.
            // A tail is still exclusive and is selected before starting any new breath round.
            boolean closeMelee = visible && distance <= reach;
            boolean frostyTailReady = NativeTailReach.enhanced(dragon) && tailSweepCooldown == 0
                    && distance <= tailReach;
            if (meleeCooldown == 0 && visible
                    && (distance <= meleeApproach || wildMelee || frostyTailReady)) {
                if (distance <= tailReach && tailSweepCooldown == 0 && tailSweep.tryStart(target)) {
                    katana.consumeOpening();
                    idleLook.reset();
                    tailSweepCooldown = DragonCombatAccessories.wild(dragon) ? 96 : HumanoidTailSweep.COOLDOWN_TICKS;
                    meleeCooldown = DragonCombatAccessories.wild(dragon) ? 20 : HumanoidCombatState.MAX_MELEE_COOLDOWN;
                    melee = null;
                    meleeTarget = null;
                    cancelBurst();
                    lightningAimTicks = 0;
                    recoverLightning();
                    return;
                }
                if (closeMelee) {
                    beginStrike(target);
                    int breathAction = tickBreath(target, profile, true);
                    if (breathAction != 2) { HumanoidCombat.stopBreath(dragon); recoverLightning(); }
                    if (melee == null) DragonForms.state(dragon).dragonmaid$setAction(0);
                    return;
                }
            }
            boolean clearShot = profile.canHit(dragon, target);
            if (melee == null && meleeCooldown == 0 && dragon.onGround() && !dragon.isInWaterOrBubble()
                    && distance >= Math.max(6, reach + 1) && visible && profile.inRange(dragon, target)
                    && DragonMaidConfig.HUMANOID_MELEE_MODE.get() == HumanoidMeleeMode.ANIMATED
                    && SpecialWeapons.throwableIceTrident(dragon, DragonHands.availableMainHand(dragon))) {
                var shot = DragonTridentFlight.prepareTargetShot(dragon, target);
                if (shot != null) {
                    melee = HumanoidMeleeTiming.tridentThrow(dragon.level().getGameTime());
                    meleeTarget = target;
                    prepareTrident(DragonHands.availableMainHand(dragon), target, shot);
                    meleeCooldown = melee.duration();
                    DragonForms.state(dragon).dragonmaid$setMeleeMotion(melee.encode());
                    tickCommittedStrike();
                    return;
                }
            }
            if (wildMelee) {
                cancelBurst();
                lightningAimTicks = 0;
            }
            int breathAction = wildMelee ? 0 : tickBreath(target, profile, false);
            usedBreath = breathAction == 2;
            charging = breathAction == 3;
            // The accessory can extend pursuit for a ready tail sweep without extending claw reach.
            pursueMelee = !usedBreath && !charging
                    && (wildMelee || distance <= meleeApproach || frostyTailReady);
            // Escort owns all navigation in guard mode; no direct target path may bypass its boundary.
            if (owner == null) {
                if (usedBreath || charging && clearShot || visible && (pursueMelee ? distance <= reach : clearShot)) {
                    dragon.getNavigation().stop();
                } else if (dragon.getNavigation().isDone() || dragon.tickCount % 10 == 0) {
                    dragon.getNavigation().moveTo(target, 1.1);
                }
            }
        } else {
            cancelBurst();
            lightningAimTicks = 0;
            if (dragon.getCommand() == 0 && home.move()) {
                idleLook.reset();
                HumanoidCombat.stopBreath(dragon);
                recoverLightning();
                DragonForms.state(dragon).dragonmaid$setAction(0);
                return;
            }
            if (dragon.getCommand() == 0 && dragon.getNavigation().isDone() && dragon.tickCount % 80 == 0) {
                Vec3 position = HumanoidWater.wander(dragon);
                if (position == null) position = DefaultRandomPos.getPos(dragon, 8, 4);
                position = home.limitWander(position);
                if (position != null) dragon.getNavigation().moveTo(position.x, position.y, position.z, 0.8);
            } else if (owner == null && dragon.getCommand() == 2) dragon.getNavigation().stop();
        }
        if (owner != null) escort.move(owner, target, profile, pursueMelee, reach);
        if (!usedBreath) { HumanoidCombat.stopBreath(dragon); recoverLightning(); }
        DragonForms.state(dragon).dragonmaid$setAction(usedBreath ? 2 : charging ? 3 : melee != null ? 1 : 0);
        // This goal owns LOOK even outside combat; let idle humanoids notice nearby players
        // without replacing attack/forge aiming or scanning while the dragon is busy.
        idleLook.tick();
    }

    private void clearPreparedThrow() {
        if (AirTridentThrow.playing(dragon)) DragonForms.state(dragon).dragonmaid$setAction(0);
        airThrowStarted = -1;
        airThrowTarget = null;
        preparedTrident = ItemStack.EMPTY;
    }

    private boolean holdsPreparedTrident() {
        return DragonHands.availableMainHand(dragon) == preparedTrident
                && SpecialWeapons.throwableIceTrident(dragon, preparedTrident);
    }

    private void prepareTrident(ItemStack weapon, LivingEntity target, DragonTridentFlight.Shot shot) {
        preparedTrident = weapon;
        if (shot != null) {
            var box = target.getBoundingBox();
            preparedAimHeight = (shot.aim().y - box.minY) / box.getYsize();
        }
    }

    private boolean tickTargetedThrow(LivingEntity target, BreathProfile profile, boolean release) {
        if (target == null || !holdsPreparedTrident() || !profile.inRange(dragon, target)) return false;
        var box = target.getBoundingBox();
        Vec3 center = box.getCenter();
        Vec3 aim = new Vec3(center.x, box.minY + box.getYsize() * preparedAimHeight, center.z);
        faceTridentTarget(aim);
        if (!release) return true;

        var shot = DragonTridentFlight.targetShot(dragon, target);
        return shot != null && DragonTridentFlight.launchAt(dragon, shot) != null;
    }

    private void faceTridentTarget(Vec3 aim) {
        Vec3 toward = aim.subtract(dragon.position());
        if (toward.horizontalDistanceSqr() > 1.0E-4) {
            float desired = (float)(Mth.atan2(toward.z, toward.x) * Mth.RAD_TO_DEG) - 90;
            float yaw = Mth.approachDegrees(dragon.yBodyRot, desired, 20);
            dragon.setYRot(yaw);
            dragon.setYBodyRot(yaw);
        }
        aimTrident(aim);
    }

    private void aimTrident(Vec3 center) {
        dragon.getLookControl().setLookAt(center.x, center.y, center.z, 30, 90);
        Vec3 sight = center.subtract(dragon.getEyePosition());
        float pitch = (float) (-Math.atan2(sight.y, sight.horizontalDistance()) * Mth.RAD_TO_DEG);
        dragon.setXRot(Mth.approachDegrees(dragon.getXRot(), pitch, 30));
    }

    private boolean tickAirThrow(HumanoidFlight.Phase flight, Player pilot) {
        boolean canThrow = pilot == null
                ? flight == HumanoidFlight.Phase.AIR && dragon.getDragonStage() >= 4
                        && dragon.getCommand() != 1 && !dragon.isOrderedToSit()
                : !HumanoidFlight.groundedForMelee(dragon) && !dragon.isInWaterOrBubble() && !dragon.isInLava();
        if (!canThrow && (pilot == null || airThrowStarted < 0 || dragon.isInWaterOrBubble() || dragon.isInLava())) {
            if (airThrowStarted >= 0) clearPreparedThrow();
            return false;
        }
        long now = dragon.level().getGameTime();
        var profile = BreathProfile.forDragon(dragon);
        if (airThrowStarted >= 0) {
            long age = now - airThrowStarted;
            if (age < 0 || age >= AirTridentThrow.DURATION) {
                clearPreparedThrow();
                return false;
            }
            if (age <= AirTridentThrow.RELEASE_TICK) {
                boolean release = age == AirTridentThrow.RELEASE_TICK;
                if (pilot == null) {
                    if (!validThrowTarget(airThrowTarget) || !tickTargetedThrow(airThrowTarget, profile, release)) {
                        clearPreparedThrow();
                        return false;
                    }
                } else if (!holdsPreparedTrident()) {
                    clearPreparedThrow();
                    return false;
                } else if (release) {
                    Vec3 start = pilot.getEyePosition();
                    Vec3 aim = riderAim(pilot, start, profile.range());
                    LivingEntity target = aimedRiderTarget(start, aim, profile.range(), profile, true);
                    aimTrident(aim);
                    var shot = target == null ? null : DragonTridentFlight.targetShot(dragon, target);
                    if ((shot == null ? DragonTridentFlight.launchAt(dragon, aim)
                            : DragonTridentFlight.launchAt(dragon, shot)) == null) {
                        clearPreparedThrow();
                        return false;
                    }
                } else {
                    dragon.setXRot(pilot.getXRot());
                }
            }
            return true;
        }
        LivingEntity target = pilot == null ? dragon.getTarget() : null;
        ItemStack weapon = DragonHands.availableMainHand(dragon);
        if (meleeCooldown > 0 || windupTicks > 0 || breathTicks > 0
                || !SpecialWeapons.throwableIceTrident(dragon, weapon)
                || (pilot == null ? !validThrowTarget(target) || !profile.inRange(dragon, target) || dragon.distanceToSqr(target) < 36
                        : !HumanoidFlight.of(dragon).wantsStrike())) return false;
        var shot = pilot == null ? DragonTridentFlight.prepareTargetShot(dragon, target) : null;
        if (pilot == null && shot == null) return false;
        airThrowStarted = now;
        airThrowTarget = target;
        prepareTrident(weapon, target, shot);
        meleeCooldown = AirTridentThrow.DURATION;
        idleLook.reset();
        HumanoidCombat.stopBreath(dragon);
        if (shot != null) faceTridentTarget(shot.aim());
        else dragon.setXRot(pilot.getXRot());
        AirTridentThrow.begin(dragon, now);
        return true;
    }

    private boolean validThrowTarget(LivingEntity target) {
        return target != null && HumanoidTargetGoal.isEnemy(dragon, target)
                && GuardEscort.reachableTarget(dragon, target);
    }

    private void leaveMountedCombat() {
        if (mountedCombat) {
            stop(true);
            HumanoidFlight.of(dragon).clearRiderInput();
            mountedCombat = false;
        }
    }

    public void tickMountedCombat() {
        if (!(dragon.getControllingPassenger() instanceof Player pilot) || !HumanoidFlight.validRider(dragon, pilot)) {
            leaveMountedCombat();
            return;
        }
        if (!mountedCombat) {
            stop(true);
            mountedCombat = true;
        }
        advanceCooldowns();
        if (mountedDirectStrikePoseTicks > 0) mountedDirectStrikePoseTicks--;
        BreathAnimationSync.beginTick(dragon);
        try {
            var previous = melee;
            var input = HumanoidFlight.of(dragon);
            boolean grounded = (melee != null || input.wantsStrike() || airThrowStarted >= 0)
                    && HumanoidFlight.groundedForMelee(dragon);
            if (melee != null && !grounded) {
                melee = null;
                meleeTarget = null;
                DragonForms.state(dragon).dragonmaid$setAction(0);
            }
            if (tickCommittedStrike(pilot)) return;
            var shield = DragonShield.of(dragon);
            if ((airThrowStarted >= 0 || !shield.riderGuarding() && input.wantsStrike() && !grounded)
                    && dragon instanceof EntityIceDragon && tickAirThrow(HumanoidFlight.phase(dragon), pilot)) {
                recoverLightning();
                return;
            }
            int action = DragonForms.state(dragon).dragonmaid$getAction();
            if (shield.riderGuarding() || input.wantsGuard() && action != BladeMotion.LONG_RIPOSTE
                    && melee == null && mountedDirectStrikePoseTicks == 0
                    && !dragon.isNoAi() && !TailSweepSync.isBusy(dragon) && HumanoidFlight.emptyHands(pilot)
                    && shield.raiseForRider(dragon)) {
                stopRiderBreath(0);
                return;
            }
            // Keep the authored sword follow-through on screen even if the rider releases immediately.
            if (action == BladeMotion.LONG_RIPOSTE) {
                if (BladeMotion.age(dragon) >= BladeMotion.RIPOSTE_TICKS) BladeMotion.begin(dragon, BladeMotion.LONG_EXIT);
                return;
            }
            if (action == BladeMotion.LONG_EXIT && BladeMotion.frame(dragon, 0) != null) return;
            if (input.wantsStrike() && meleeCooldown == 0 && grounded) {
                double reach = DragonCombatAccessories.clawRadius(dragon, HumanoidCombat.clawReach(dragon));
                beginStrike(aimedRiderTarget(pilot, reach));
                if (melee == null) mountedDirectStrikePoseTicks = MOUNTED_DIRECT_STRIKE_POSE_TICKS;
                tickRiderBreath(pilot, true, melee != null);
            } else {
                tickRiderBreath(pilot, true, false);
            }
            finishUnchainedStrike(previous);
        } finally {
            BreathAnimationSync.flush(dragon);
        }
    }

    private void tickRiderBreath(Player pilot, boolean allowed, boolean meleeOverlay) {
        int action = 0;
        if (allowed && HumanoidFlight.of(dragon).wantsBreath() && breathReady()
                && !(meleeOverlay && dragon instanceof EntityLightningDragon)) {
            var profile = BreathProfile.forDragon(dragon);
            Vec3 start = pilot.getEyePosition();
            Vec3 end = riderAim(pilot, start, profile.range());
            LivingEntity target = aimedRiderTarget(start, end, profile.range(), profile, false);
            Vec3 aim = target == null ? end : target.getBoundingBox().getCenter();
            dragon.setXRot(pilot.getXRot());
            action = tickBreath(target, profile, meleeOverlay, aim);
        }
        stopRiderBreath(action);
        if (!meleeOverlay) {
            if (action == 0 && mountedDirectStrikePoseTicks > 0) action = MOUNTED_DIRECT_STRIKE_ACTION;
            DragonForms.state(dragon).dragonmaid$setAction(action);
        }
    }

    private void stopRiderBreath(int action) {
        if (action == 0) {
            if (windupTicks > 0 || breathTicks > 0 || lightningAimTicks > 0) cancelBurst();
            lightningAimTicks = 0;
        }
        if (action != 2) {
            HumanoidCombat.stopBreath(dragon);
            recoverLightning();
        }
    }

    private void tickAutonomousFlightCombat(HumanoidFlight.Phase phase) {
        var flight = HumanoidFlight.of(dragon);
        LivingEntity target = dragon.getTarget();
        if (phase != HumanoidFlight.Phase.AIR || !flight.allowsCombat()
                || target != null && (!HumanoidTargetGoal.isEnemy(dragon, target) || !GuardEscort.reachableTarget(dragon, target))) {
            if (airThrowStarted >= 0) clearPreparedThrow();
            tickFlightBreath(phase, null);
            idleLook.reset();
            return;
        }
        if (dragon instanceof EntityIceDragon && tickAirThrow(phase, null)) return;
        int action = tickFlightBreath(phase, target);
        if (target == null) idleLook.tick();
        else {
            idleLook.reset();
            if (action == 0) flight.glance(target.getBoundingBox().getCenter(), true);
        }
    }

    private Vec3 riderAim(Player pilot, Vec3 start, double range) {
        Vec3 aim = start.add(pilot.getLookAngle().scale(range));
        return dragon.level().clip(new ClipContext(start, aim, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, pilot)).getLocation();
    }

    private LivingEntity aimedRiderTarget(Player pilot, double reach) {
        Vec3 start = pilot.getEyePosition();
        return aimedRiderTarget(start, riderAim(pilot, start, reach), reach, null, false);
    }

    private LivingEntity aimedRiderTarget(Vec3 start, Vec3 end, double reach, BreathProfile profile, boolean trident) {
        LivingEntity best = null;
        double nearest = start.distanceToSqr(end);
        for (LivingEntity candidate : dragon.level().getEntitiesOfClass(LivingEntity.class,
                new AABB(start, end).inflate(1), entity -> HumanoidTargetGoal.isEnemy(dragon, entity))) {
            var hit = candidate.getBoundingBox().inflate(.35).clip(start, end);
            if (hit.isEmpty()) continue;
            double distance = hit.get().distanceToSqr(start);
            if (distance < nearest && (profile == null ? dragon.distanceToSqr(candidate) <= reach * reach
                    && dragon.hasLineOfSight(candidate)
                    : trident ? profile.inRange(dragon, candidate) : profile.canHit(dragon, candidate))) {
                best = candidate;
                nearest = distance;
            }
        }
        return best;
    }

    private int tickFlightBreath(HumanoidFlight.Phase flight, LivingEntity target) {
        int action = 0;
        if (flight == HumanoidFlight.Phase.AIR && target != null) {
            var profile = BreathProfile.forDragon(dragon);
            if (breathReady() && (!(dragon instanceof EntityLightningDragon) || !lightningTargetTooClose(target))
                    && profile.canHit(dragon, target)) {
                // Hold the round while turning. Damage and the beam resume when the target
                // comes inside the actual head arc, without spending another breath charge.
                action = HumanoidFlight.aimBreath(dragon, target.getBoundingBox().getCenter())
                        ? tickBreath(target, profile, false) : 3;
            }
        }
        if (action == 0) {
            if (windupTicks > 0 || breathTicks > 0 || lightningAimTicks > 0) cancelBurst();
            lightningAimTicks = 0;
        }
        if (action != 2) {
            HumanoidCombat.stopBreath(dragon);
            recoverLightning();
        }
        DragonForms.state(dragon).dragonmaid$setAction(action);
        return action;
    }

    private void beginExclusiveStrike() {
        katana.consumeOpening();
        idleLook.reset();
        home.reset();
        melee = null;
        meleeTarget = null;
        meleeCooldown = HumanoidCombatState.MAX_MELEE_COOLDOWN;
        cancelBurst();
        lightningAimTicks = 0;
        HumanoidCombat.stopBreath(dragon);
        recoverLightning();
    }
}
