package com.example.dragonmaid.mixin;

import com.example.dragonmaid.data.HumanoidGroundMount;

import com.example.dragonmaid.combat.DragonRetaliation;
import com.example.dragonmaid.combat.BuckthornLure;
import com.example.dragonmaid.combat.HumanoidGoal;
import com.example.dragonmaid.combat.HumanoidIdleLook;
import com.example.dragonmaid.combat.HumanoidRoar;
import com.example.dragonmaid.combat.RestReturnGoal;
import com.example.dragonmaid.combat.NativeRetaliationGoal;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.DragonAccessoryInventory;
import com.example.dragonmaid.accessory.DragonStorageInventory;
import com.example.dragonmaid.accessory.MiniatureForm;
import com.example.dragonmaid.combat.DragonArmor;
import com.example.dragonmaid.combat.DragonCombatAccessories;
import com.example.dragonmaid.combat.HumanoidCombatState;
import com.example.dragonmaid.combat.HumanoidCombat;
import com.example.dragonmaid.combat.HumanoidTargetGoal;
import com.example.dragonmaid.combat.TailSweepSync;
import com.example.dragonmaid.combat.HumanoidTailSweep;
import com.example.dragonmaid.compat.HumanoidForge;
import com.example.dragonmaid.data.CompanionAffinity;
import com.example.dragonmaid.appearance.Appearance;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.DragonState;
import com.example.dragonmaid.combat.CombatLists;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.data.LifeStateMigration;
import com.example.dragonmaid.data.InjuryRecovery;
import com.example.dragonmaid.data.HumanoidWater;
import com.example.dragonmaid.item.BuckthornDragonMealItem;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.movement.HumanoidMoveControl;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.example.dragonmaid.movement.HumanoidAmphibiousNavigation;
import com.example.dragonmaid.movement.HumanoidGroundNavigation;
import com.example.dragonmaid.movement.HumanoidHazards;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.example.dragonmaid.network.ExecutionConfirmation;
import com.example.dragonmaid.learning.Knowledge;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.IafConfig;
import com.github.alexthe666.iceandfire.pathfinding.raycoms.AdvancedPathNavigate;
import com.github.alexthe666.iceandfire.pathfinding.raycoms.PathingStuckHandler;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityDragonBase.class)
public abstract class DragonMixin extends TamableAnimal implements DragonState, CombatLists.Holder, MiniatureForm.Holder, HumanoidFlight.Access,
        com.example.dragonmaid.inventory.DragonBagPickupGoal.Holder {
    @Inject(method = "playSound", at = @At(value = "FIELD", remap = false, opcode = Opcodes.GETFIELD, ordinal = 0,
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;headPart:Lcom/github/alexthe666/iceandfire/entity/EntityDragonPart;"),
            cancellable = true)
    private void dragonmaid$humanoidVoiceAtHead(SoundEvent sound, float volume, float pitch, CallbackInfo ci) {
        if (!dragonmaid$isHumanoid()) return;
        // IAF has already classified the sound and checked silence. Human form has no dragon head part.
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        if (sound == SoundEvents.GENERIC_EAT) {
            Vec3 head = getEyePosition();
            level().playSound(null, head.x, head.y, head.z, sound, getSoundSource(), volume, pitch);
        } else {
            // The listener needs the emitter's identity to apply their own voice preference.
            float voicePitch = dragon.getDragonStage() == 3 ? pitch + .5F : pitch;
            level().playSound(null, dragon, sound, getSoundSource(), volume, voicePitch);
        }
        ci.cancel();
    }

    @Inject(method = "spawnItemCrackParticles", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$feedingAtMouth(net.minecraft.world.item.Item item, CallbackInfo ci) {
        if (!dragonmaid$isHumanoid()) return;
        if (!level().isClientSide) com.example.dragonmaid.network.FeedingEffectMessage.send((EntityDragonBase) (Object) this, item);
        // Server event is authoritative, avoiding duplicate client interaction particles.
        ci.cancel();
    }

    @Unique private static final EntityDataAccessor<Integer> DRAGONMAID_KNOWLEDGE =
            SynchedEntityData.defineId(EntityDragonBase.class, EntityDataSerializers.INT);
    // Knowledge uses 14 bits. Keep the flight phase and its start tick in the spare bits
    // so the IAF entity data slots and existing replay layout keep their original indexes.
    @Unique private static final int DRAGONMAID_KNOWLEDGE_MASK = 0x3fff;
    @Unique private static final EntityDataAccessor<Boolean> DRAGONMAID_HUMANOID =
            SynchedEntityData.defineId(EntityDragonBase.class, EntityDataSerializers.BOOLEAN);
    @Unique private static final EntityDataAccessor<Integer> DRAGONMAID_ACTION =
            SynchedEntityData.defineId(EntityDragonBase.class, EntityDataSerializers.INT);
    // Reserve a bit in the existing synchronized integer instead of inserting a
    // new entity-data slot, which would shift IAF subclass indexes in old replays.
    @Unique private static final int DRAGONMAID_IDLE_LOOK_BIT = 1 << 8;
    @Unique private static final int DRAGONMAID_FROSTY_TAIL_BIT = 1 << 9;
    @Unique private static final int DRAGONMAID_FAST_CLAW_BIT = 1 << 10;
    @Unique private static final int DRAGONMAID_SEAL_SWIFTNESS_BIT = 1 << 7;
    @Unique private static final int DRAGONMAID_ACTION_MASK = 0x7f;
    @Unique private static final int DRAGONMAID_ACTION_FLAGS = DRAGONMAID_IDLE_LOOK_BIT | DRAGONMAID_FROSTY_TAIL_BIT
            | DRAGONMAID_FAST_CLAW_BIT | DRAGONMAID_SEAL_SWIFTNESS_BIT;
    @Unique private static final EntityDataAccessor<Boolean> DRAGONMAID_EXECUTED =
            SynchedEntityData.defineId(EntityDragonBase.class, EntityDataSerializers.BOOLEAN);
    @Unique private static final EntityDataAccessor<Boolean> DRAGONMAID_LIFE_TRACKED =
            SynchedEntityData.defineId(EntityDragonBase.class, EntityDataSerializers.BOOLEAN);
    @Unique private boolean dragonmaid$lastForm;
    @Unique private boolean dragonmaid$mountJumpHeld;
    @Unique private HumanoidFlight dragonmaid$flight;
    @Unique private long dragonmaid$awakeUntil;
    @Unique private long dragonmaid$lastOwnerDamage = Long.MIN_VALUE;
    @Unique private int dragonmaid$ignoredOwnerId = -1;
    @Unique private int dragonmaid$ignoredOwnerHit;
    @Unique private CompanionAffinity.Meal dragonmaid$handFedMeal;
    @Unique private boolean dragonmaid$loading;
    @Unique private boolean dragonmaid$small, dragonmaid$miniWorn;
    @Override public boolean dragonmaid$small() { return dragonmaid$small; }
    @Override public boolean dragonmaid$miniWorn() { return dragonmaid$miniWorn; }
    @Override public boolean dragonmaid$readingSize() { return dragonmaid$loading; }
    @Override public void dragonmaid$sizeState(boolean small, boolean worn) {
        dragonmaid$small = small;
        dragonmaid$miniWorn = worn;
    }
    @Unique private LivingEntity dragonmaid$retaliationAttacker;
    @Unique private int dragonmaid$retaliationHitTick;
    @Unique private com.example.dragonmaid.inventory.DragonBagPickupGoal dragonmaid$pickupGoal;
    @Override public com.example.dragonmaid.inventory.DragonBagPickupGoal dragonmaid$pickupGoal() {
        return dragonmaid$pickupGoal;
    }
    // Native combat requires command 0, but the owner's rest order remains in force afterwards.
    @Unique private boolean dragonmaid$combatInterruptedRest;
    @Unique private RestReturnGoal dragonmaid$restReturn;
    @Unique private int dragonmaid$recoveryTicks;
    @Unique private HumanoidGoal dragonmaid$combatGoal;
    @Unique private final DragonAccessoryInventory dragonmaid$accessories =
            new DragonAccessoryInventory((EntityDragonBase) (Object) this);
    @Unique private final DragonStorageInventory dragonmaid$storage = new DragonStorageInventory();
    @Unique private int dragonmaid$knowledgeLevel;
    @Unique private CompoundTag dragonmaid$knowledgeProgress = new CompoundTag();
    @Unique private Appearance dragonmaid$appearance = Appearance.DEFAULT;
    @Unique private final CombatLists dragonmaid$rules = new CombatLists();
    @Override public CombatLists dragonmaid$combatLists() { return dragonmaid$rules; }
    @Override public Appearance dragonmaid$getAppearance() { return dragonmaid$appearance; }
    @Override public void dragonmaid$setAppearance(Appearance look) { dragonmaid$appearance = look; }

    protected DragonMixin(EntityType<? extends TamableAnimal> type, Level level) { super(type, level); }
    @Shadow(remap = false) protected abstract void switchNavigator(int type);
    @Shadow(remap = false) protected int fireTicks;
    @Shadow(remap = false) protected abstract boolean isBreakable(BlockPos pos, BlockState state, float hardness, EntityDragonBase entity);

    @Inject(method = "rideTick", at = @At("TAIL"))
    private void dragonmaid$followVehicleSeat(CallbackInfo ci) {
        // IAF's rideTick uses its shoulder positioner, which only handles players.
        // Give other vehicles the same passenger callback as vanilla, including
        // any seat offsets implemented by a modded vehicle.
        Entity vehicle = getVehicle();
        if (dragonmaid$isHumanoid() && vehicle != null && !(vehicle instanceof Player)
                && isPassenger()) vehicle.positionRider(this);
    }

    @Override public boolean dragonmaid$canBreakBlock(BlockPos pos, BlockState state) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        if (MiniatureForm.isSmall(dragon)) return false;
        // Reuse beta 5's exact hardness, dragon-proof tag and per-block entity-destruction checks.
        float hardness = IafConfig.dragonGriefing == 1 || dragon.getDragonStage() <= 3 ? 2F : 5F;
        return isBreakable(pos, state, hardness, dragon);
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$guardDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        // IAF clears sleep before the vanilla client-side hurt rejection. Only the server can decide whether to wake up.
        if (level().isClientSide && dragonmaid$isHumanoid() && dragon.isSleeping()
                || DragonAccessories.blocksOwnerDamage(dragon, source)) cir.setReturnValue(false);
    }

    @Redirect(method = "hurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/TamableAnimal;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean dragonmaid$settleOwnerHit(TamableAnimal ignored, DamageSource source, float amount) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        if (level().isClientSide || !(source.getEntity() instanceof Player owner)
                || source.getDirectEntity() != owner || !dragon.isTame() || !dragon.isOwnedBy(owner)) {
            return super.hurt(source, amount);
        }
        float health = getHealth();
        float maxHealth = getMaxHealth();
        boolean injured = HumanoidLife.isInjured(dragon);
        boolean inCombat = dragon.getTarget() != null && HumanoidTargetGoal.isEnemy(dragon, dragon.getTarget());
        boolean accepted = super.hurt(source, amount);
        if (accepted) CompanionAffinity.ownerHit(dragon, owner.getUUID(), health - getHealth(), maxHealth, inCombat,
                !injured && HumanoidLife.isInjured(dragon));
        return accepted;
    }

    @Inject(method = "remove", at = @At("HEAD"))
    private void dragonmaid$dropAccessoriesOnRemoval(RemovalReason reason, CallbackInfo ci) {
        // Horn capture and chunk unloading must retain the inventory in the entity's NBT.
        if (reason == RemovalReason.KILLED) {
            EntityDragonBase dragon = (EntityDragonBase) (Object) this;
            if (dragon.isTame()) CompanionAffinity.archive(dragon);
            DragonAccessories.dropAll(dragon);
        }
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void dragonmaid$wakeOnDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        if (level().isClientSide || !dragon.isTame() || !cir.getReturnValue() || amount <= 0
                || !DragonRetaliation.canRespond(dragon)) return;
        if (source.getEntity() instanceof LivingEntity attacker && HumanoidTargetGoal.isEnemy(dragon, attacker)) {
            if (!DragonRetaliation.inRange(dragon, attacker)) return;
            dragonmaid$retaliationAttacker = attacker;
            dragonmaid$retaliationHitTick = tickCount;
            dragonmaid$wakeForCombat(attacker);
        } else if (DragonForms.unlocked(dragon)) {
            dragonmaid$wakeForCombat(null);
        }
    }

    @Override public void dragonmaid$wakeForOwnerDamage(long timestamp, LivingEntity attacker) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        if (level().isClientSide || !DragonForms.unlocked(dragon) || dragon.isModelDead()
                || !dragon.isAlive() || timestamp == dragonmaid$lastOwnerDamage) return;
        dragonmaid$lastOwnerDamage = timestamp;
        if (CompanionAffinity.sleepsThroughOwnerDamage(dragon)) {
            dragonmaid$ignoreOwnerHurtMemory(dragon.getOwner());
            return;
        }
        dragonmaid$wakeForCombat(attacker);
    }

    @Override public boolean dragonmaid$ignoreOwnerHurtMemory(LivingEntity owner) {
        if (owner == null || owner.getLastHurtByMob() == null || level().isClientSide) return false;
        int hit = owner.getLastHurtByMobTimestamp();
        if (CompanionAffinity.sleepsThroughOwnerDamage((EntityDragonBase) (Object) this)) {
            dragonmaid$ignoredOwnerId = owner.getId();
            dragonmaid$ignoredOwnerHit = hit;
            return true;
        }
        return dragonmaid$ignoredOwnerId == owner.getId() && dragonmaid$ignoredOwnerHit == hit;
    }

    @Override public void dragonmaid$wakeForCompanionDamage(LivingEntity attacker) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        if (!com.example.dragonmaid.combat.CompanionDefense.canRespond(dragon)) return;
        dragonmaid$wakeForCombat(attacker);
    }

    @Unique private void dragonmaid$wakeForCombat(LivingEntity attacker) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        dragonmaid$awakeUntil = level().getGameTime() + 100;
        dragon.setInSittingPose(false); // Ice and Fire uses this method for sleeping, not the command pose.
        dragon.sleepProgress = 0;
        dragon.prevAnimationProgresses[1] = 0;
        dragon.lookingForRoostAIFlag = false;
        boolean canTarget = attacker != null && HumanoidTargetGoal.isEnemy(dragon, attacker)
                && (!dragonmaid$isHumanoid() || com.example.dragonmaid.combat.GuardEscort.reachableTarget(dragon, attacker));
        // A paid rescue still has a single sweep to finish after e.g. fall damage with no attacker.
        if (canTarget || com.example.dragonmaid.combat.BondRescueGoal.sweeping(dragon)) {
            // A deliberate rest command otherwise clears the new retaliation target every tick.
            if (dragon.getCommand() == 1) {
                var spot = RestReturnGoal.Spot.at(dragon);
                dragon.setCommand(0);
                dragonmaid$setCombatInterruptedRest(true, spot);
            } else if (dragonmaid$isReturningToRest()) {
                dragonmaid$restReturn.interrupt(dragonmaid$restReturn.spot());
            }
            if (canTarget) dragon.setTarget(attacker);
        }
    }

    @Inject(method = "setInSittingPose", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$stayAwakeInCombat(boolean sleeping, CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        if (sleeping && HumanoidGroundMount.active(dragon)) { ci.cancel(); return; }
        if (sleeping && !level().isClientSide && dragonmaid$isReturningToRest()) { ci.cancel(); return; }
        if (sleeping && !level().isClientSide && BuckthornLure.isChasing(dragon)) { ci.cancel(); return; }
        if (sleeping && !level().isClientSide
                && (DragonForms.unlocked(dragon) || dragon.isTame() && level().getGameTime() < dragonmaid$awakeUntil)
                && !dragon.isModelDead()
                && (level().getGameTime() < dragonmaid$awakeUntil || dragon.getTarget() != null
                && HumanoidTargetGoal.isEnemy(dragon, dragon.getTarget()))) ci.cancel();
    }

    @Inject(method = "setBreathingFire", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$resetNativeBreathTimer(boolean breathing, CallbackInfo ci) {
        if (breathing && HumanoidLife.isInjured((EntityDragonBase)(Object)this)) { ci.cancel(); return; }
        if (!breathing && !level().isClientSide) com.example.dragonmaid.combat.LivingSealCombat.endBreath((EntityDragonBase)(Object)this);
        if (!breathing && dragonmaid$isHumanoid()) fireTicks = 0;
    }

    @Inject(method = "roar", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$skipHumanRoarWhileUnavailable(CallbackInfo ci) {
        if (dragonmaid$isHumanoid() && (level().isClientSide || !isAlive() || isSleeping() || isSilent()
                || HumanoidRoar.isRoaring((EntityDragonBase) (Object) this))) ci.cancel();
    }

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void dragonmaid$define(CallbackInfo ci) {
        entityData.define(DRAGONMAID_KNOWLEDGE, 0);
        entityData.define(DRAGONMAID_HUMANOID, false);
        entityData.define(DRAGONMAID_ACTION, 0);
        entityData.define(DRAGONMAID_EXECUTED, false);
        entityData.define(DRAGONMAID_LIFE_TRACKED, false);
    }

    @Override public int dragonmaid$getKnowledge() { return entityData.get(DRAGONMAID_KNOWLEDGE) & DRAGONMAID_KNOWLEDGE_MASK; }
    @Override public int dragonmaid$flightData() { return entityData.get(DRAGONMAID_KNOWLEDGE) >>> 14; }
    @Override public void dragonmaid$flightData(int flight) {
        entityData.set(DRAGONMAID_KNOWLEDGE, (flight << 14) | dragonmaid$getKnowledge());
    }
    @Override public HumanoidFlight dragonmaid$flightControl() {
        if (dragonmaid$flight == null) dragonmaid$flight = new HumanoidFlight((EntityDragonBase) (Object) this);
        return dragonmaid$flight;
    }
    @Override public CompoundTag dragonmaid$getKnowledgeProgress() { return dragonmaid$knowledgeProgress; }
    @Override public int dragonmaid$getKnowledgeLevel() {
        return Knowledge.normalizeLevel(dragonmaid$getKnowledge(), dragonmaid$knowledgeLevel);
    }
    @Override public void dragonmaid$setKnowledgeLevel(int value) {
        dragonmaid$knowledgeLevel = Knowledge.normalizeLevel(dragonmaid$getKnowledge(), value);
        if (this instanceof com.example.dragonmaid.combat.KnowledgeSupport.FireRiderAccess fire)
            fire.dragonmaid$setFireRiderProtection(dragonmaid$knowledgeLevel >= 3);
        if (!dragonmaid$loading && dragonmaid$accessories != null)
            dragonmaid$accessories.invalidateEffects();
        if (com.example.dragonmaid.BuildFeatures.RECALL && !dragonmaid$loading) com.example.dragonmaid.recall.RecallTracking.changed((EntityDragonBase)(Object)this);
    }
    @Override public void dragonmaid$setKnowledge(int value) {
        entityData.set(DRAGONMAID_KNOWLEDGE, (dragonmaid$flightData() << 14) | Knowledge.clamp(value));
        dragonmaid$knowledgeLevel = Knowledge.normalizeLevel(dragonmaid$getKnowledge(), dragonmaid$knowledgeLevel);
        if (!dragonmaid$loading && dragonmaid$accessories != null)
            DragonAccessories.refresh((EntityDragonBase) (Object) this);
        if (com.example.dragonmaid.BuildFeatures.RECALL && !dragonmaid$loading) com.example.dragonmaid.recall.RecallTracking.changed((EntityDragonBase)(Object)this);
    }
    @Override public boolean dragonmaid$isHumanoid() { return entityData.get(DRAGONMAID_HUMANOID); }
    @Override public boolean dragonmaid$isIdleLooking() {
        return (entityData.get(DRAGONMAID_ACTION) & DRAGONMAID_IDLE_LOOK_BIT) != 0;
    }
    @Override public void dragonmaid$setIdleLooking(boolean looking) {
        int action = entityData.get(DRAGONMAID_ACTION);
        entityData.set(DRAGONMAID_ACTION, looking ? action | DRAGONMAID_IDLE_LOOK_BIT
                : action & ~DRAGONMAID_IDLE_LOOK_BIT);
    }
    @Override public void dragonmaid$setHumanoid(boolean value) {
        if (dragonmaid$isHumanoid() == value) return;
        if (!value && !level().isClientSide && isVehicle()) {
            ejectPassengers();
            ((EntityDragonBase) (Object) this).setControlState((byte) 0);
        }
        entityData.set(DRAGONMAID_HUMANOID, value);
        if (!dragonmaid$loading) com.example.dragonmaid.data.HumanoidHealth.refresh((EntityDragonBase)(Object)this);
        dragonmaid$refreshForm();
        if (com.example.dragonmaid.BuildFeatures.RECALL && !dragonmaid$loading) com.example.dragonmaid.recall.RecallTracking.changed((EntityDragonBase)(Object)this);
    }
    @Override public boolean dragonmaid$hasFrostyTail() { return (entityData.get(DRAGONMAID_ACTION) & DRAGONMAID_FROSTY_TAIL_BIT) != 0; }
    @Override public boolean dragonmaid$hasSealSwiftness() {
        return (entityData.get(DRAGONMAID_ACTION) & DRAGONMAID_SEAL_SWIFTNESS_BIT) != 0;
    }

    @Override public void dragonmaid$setSealSwiftness(boolean equipped) {
        int state = entityData.get(DRAGONMAID_ACTION);
        entityData.set(DRAGONMAID_ACTION, equipped ? state | DRAGONMAID_SEAL_SWIFTNESS_BIT : state & ~DRAGONMAID_SEAL_SWIFTNESS_BIT);
    }

    @Inject(method = "getFlightSpeedModifier", at = @At("RETURN"), cancellable = true, remap = false)
    private void dragonmaid$sealFlightSpeed(CallbackInfoReturnable<Double> cir) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        if (dragonmaid$hasSealSwiftness() && !dragonmaid$isHumanoid() && (dragon.isFlying() || dragon.isHovering())) {
            cir.setReturnValue(cir.getReturnValueD() * 1.2);
        }
    }
    @Override public void dragonmaid$setFrostyTail(boolean equipped) {
        int state = entityData.get(DRAGONMAID_ACTION);
        entityData.set(DRAGONMAID_ACTION, equipped ? state | DRAGONMAID_FROSTY_TAIL_BIT : state & ~DRAGONMAID_FROSTY_TAIL_BIT);
    }
    // Action IDs fit in bits 0–6. Bits 7–10 are flags and the upper 21 bits carry
    // the melee phase. Keeping the layout preserves existing replay metadata indices.
    @Override public int dragonmaid$getAction() { return entityData.get(DRAGONMAID_ACTION) & DRAGONMAID_ACTION_MASK; }
    @Override public int dragonmaid$getMeleeMotion() { return entityData.get(DRAGONMAID_ACTION) >>> 11; }
    @Override public void dragonmaid$setMeleeMotion(int motion) {
        if (dragonmaid$tailOwnsAction()) return;
        int old = entityData.get(DRAGONMAID_ACTION);
        entityData.set(DRAGONMAID_ACTION, (old & DRAGONMAID_ACTION_FLAGS) | 1 | (motion << 11));
    }
    @Override public void dragonmaid$setBladeMotion(int action, int started) {
        if (dragonmaid$tailOwnsAction()) return;
        int flags = entityData.get(DRAGONMAID_ACTION) & DRAGONMAID_ACTION_FLAGS & ~DRAGONMAID_FAST_CLAW_BIT;
        entityData.set(DRAGONMAID_ACTION, flags | (action & DRAGONMAID_ACTION_MASK) | (started << 11));
    }

    @Override public boolean dragonmaid$isFastClaw() { return (entityData.get(DRAGONMAID_ACTION) & DRAGONMAID_FAST_CLAW_BIT) != 0; }
    @Unique private boolean dragonmaid$tailOwnsAction() {
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        return !level().isClientSide && TailSweepSync.isBusy(dragon) && HumanoidTailSweep.canAct(dragon);
    }
    @Override public void dragonmaid$setAction(int value) {
        if (value != HumanoidTailSweep.ACTION && dragonmaid$tailOwnsAction()) return;
        int flags = entityData.get(DRAGONMAID_ACTION) & DRAGONMAID_ACTION_FLAGS;
        if (!level().isClientSide) {
            if (value == 1 && com.example.dragonmaid.combat.DragonCombatAccessories.wild((EntityDragonBase)(Object)this))
                flags |= DRAGONMAID_FAST_CLAW_BIT;
            else flags &= ~DRAGONMAID_FAST_CLAW_BIT;
        }
        int motion = value == 1 ? dragonmaid$getMeleeMotion() << 11 : 0;
        entityData.set(DRAGONMAID_ACTION, motion | flags | (value & DRAGONMAID_ACTION_MASK));
    }
    @Override public boolean dragonmaid$isExecuted() { return entityData.get(DRAGONMAID_EXECUTED); }
    @Override public void dragonmaid$setExecuted(boolean value) {
        boolean newlyExecuted = value && !dragonmaid$isExecuted();
        if (com.example.dragonmaid.BuildFeatures.RECALL && newlyExecuted && !dragonmaid$loading)
            com.example.dragonmaid.recall.RecallTracking.executed((EntityDragonBase)(Object)this);
        entityData.set(DRAGONMAID_EXECUTED, value);
        if (newlyExecuted && !dragonmaid$loading) CompanionAffinity.archive((EntityDragonBase) (Object) this);
        if (newlyExecuted && !dragonmaid$loading)
            com.example.dragonmaid.item.GemBindingDeaths.markDead((EntityDragonBase)(Object)this);
        if (newlyExecuted && !dragonmaid$loading) DragonAccessories.dropAll((EntityDragonBase) (Object) this);
    }
    @Override public DragonAccessoryInventory dragonmaid$getAccessories() { return dragonmaid$accessories; }
    @Override public DragonStorageInventory dragonmaid$getStorage() { return dragonmaid$storage; }
    @Override public boolean dragonmaid$isLifeTracked() { return entityData.get(DRAGONMAID_LIFE_TRACKED); }
    @Override public void dragonmaid$setLifeTracked(boolean value) { entityData.set(DRAGONMAID_LIFE_TRACKED, value); }
    @Override public LivingEntity dragonmaid$getRetaliationAttacker() {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        var attacker = dragonmaid$retaliationAttacker;
        return attacker != null && (dragon.getTarget() == attacker || tickCount - dragonmaid$retaliationHitTick <= 200)
                ? attacker : null;
    }
    @Override public boolean dragonmaid$isCombatInterruptedRest() { return dragonmaid$combatInterruptedRest; }
    @Override public boolean dragonmaid$isReturningToRest() {
        return dragonmaid$restReturn != null && dragonmaid$restReturn.returning();
    }
    @Override public RestReturnGoal.Spot dragonmaid$getInterruptedRestSpot() {
        return dragonmaid$restReturn == null ? null : dragonmaid$restReturn.spot();
    }
    @Override public void dragonmaid$setCombatInterruptedRest(boolean interrupted, RestReturnGoal.Spot spot) {
        dragonmaid$combatInterruptedRest = interrupted;
        if (dragonmaid$restReturn != null) dragonmaid$restReturn.interrupt(interrupted ? spot : null);
    }
    @Override public int dragonmaid$getNativeBreathTicks() { return fireTicks; }
    @Override public void dragonmaid$setNativeBreathTicks(int ticks) { fireTicks = ticks; }
    @Override public int dragonmaid$getRecoveryTicks() { return dragonmaid$recoveryTicks; }
    @Override public void dragonmaid$setRecoveryTicks(int ticks) { dragonmaid$recoveryTicks = Math.max(0, ticks) % InjuryRecovery.DAY_TICKS; }

    @org.spongepowered.asm.mixin.injection.ModifyVariable(method = "setTarget", at = @At("HEAD"), argsOnly = true)
    private LivingEntity dragonmaid$restWithoutTarget(LivingEntity target) {
        if (CombatLists.rejects((EntityDragonBase)(Object)this, target)) return null;
        // Preserve the native flight-manager notification, including when clearing its target.
        return dragonmaid$isReturningToRest()
                || HumanoidLife.isInjured((EntityDragonBase)(Object)this) || dragonmaid$miniEscort != null && dragonmaid$miniEscort.rejects(target)
                ? null : BuckthornLure.target((EntityDragonBase)(Object)this, target);
    }

    @Override public Component getDisplayName() {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        Component name = super.getDisplayName();
        if (!dragonmaid$isLifeTracked() || !dragon.isModelDead()) return name;
        return name.copy().append(Component.translatable(dragonmaid$isExecuted()
                ? "label.dragonmaid.fully_dead" : "label.dragonmaid.injured"));
    }

    @Override public void dragonmaid$refreshForm() {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        LivingEntity interruptedTarget = !level().isClientSide && dragonmaid$combatInterruptedRest
                ? dragon.getTarget() : null;
        if (!level().isClientSide) TailSweepSync.cancel(dragon);
        if (!level().isClientSide && dragonmaid$flight != null) dragonmaid$flight.reset();
        dragonmaid$lastForm = dragonmaid$isHumanoid();
        dragon.removeParts();
        dragon.setFlying(false);
        dragon.setHovering(false);
        dragon.setTackling(false);
        dragon.setBreathingFire(false);
        HumanoidCombat.stopBreath(dragon);
        dragon.burningTarget = null;
        dragon.setTarget(null);
        dragonmaid$setAction(0);
        navigation.stop();
        if (!level().isClientSide) {
            switchNavigator(0);
        }
        refreshDimensions();
        if (!dragonmaid$isHumanoid()) dragon.resetParts(MiniatureForm.visualSize(dragon) / 3F);
        MiniatureForm.refreshMovement(dragon);
        if (!dragonmaid$loading) com.example.dragonmaid.combat.HumanoidKnockback.refresh(dragon);
        if (interruptedTarget != null && HumanoidTargetGoal.isEnemy(dragon, interruptedTarget))
            dragon.setTarget(interruptedTarget);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void dragonmaid$save(CompoundTag tag, CallbackInfo ci) {
        CompoundTag state = new CompoundTag();
        state.putInt("Version", LifeStateMigration.SAVE_VERSION);
        dragonmaid$appearance.save(state);
        dragonmaid$rules.save(state);
        state.putInt("Knowledge", dragonmaid$getKnowledge());
        state.putInt("KnowledgeLevel", dragonmaid$getKnowledgeLevel());
        if (!dragonmaid$knowledgeProgress.isEmpty()) state.put("KnowledgeProgress", dragonmaid$knowledgeProgress.copy());
        state.putBoolean("Humanoid", dragonmaid$isHumanoid());
        state.putBoolean("Executed", dragonmaid$isExecuted());
        state.putBoolean("LifeTracked", dragonmaid$isLifeTracked());
        state.putBoolean("CombatInterruptedRest", dragonmaid$combatInterruptedRest);
        var restSpot = dragonmaid$getInterruptedRestSpot();
        if (dragonmaid$combatInterruptedRest && restSpot != null) state.put("InterruptedRestSpot", restSpot.save());
        state.putInt("RecoveryTicks", dragonmaid$recoveryTicks);
        state.put("Accessories", dragonmaid$accessories.save());
        if (dragonmaid$small) state.putBoolean("MiniatureSize", true);
        if (dragonmaid$miniWorn) state.putBoolean("MiniatureWorn", true);
        state.put("Storage", dragonmaid$storage.save());
        state.putString("PickupMode", dragonmaid$storage.pickupMode().name());
        if (dragonmaid$combatGoal != null) state.put(HumanoidCombatState.KEY, dragonmaid$combatGoal.saveCombatState());
        // Mob saves virtual isNoAi(), which Ice and Fire also reports during reversible injury.
        // Persist only the actual native bit so recovering does not permanently disable physics/AI.
        tag.putBoolean("NoAI", ((EntityDragonBase)(Object)this).isAiDisabled());
        tag.put("DragonMaid", state);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("HEAD"))
    private void dragonmaid$beginLoad(CompoundTag tag, CallbackInfo ci) {
        dragonmaid$loading = true;
        CompoundTag state = tag.getCompound("DragonMaid");
        dragonmaid$knowledgeProgress = state.getCompound("KnowledgeProgress").copy();
        dragonmaid$appearance = Appearance.load(state);
        dragonmaid$rules.load(state);
        dragonmaid$sizeState(state.getBoolean("MiniatureSize"), state.getBoolean("MiniatureWorn"));
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void dragonmaid$load(CompoundTag tag, CallbackInfo ci) {
        CompoundTag state = tag.getCompound("DragonMaid");
        dragonmaid$accessories.load(state.getList("Accessories", net.minecraft.nbt.Tag.TAG_COMPOUND));
        dragonmaid$storage.load(state.getList("Storage", net.minecraft.nbt.Tag.TAG_COMPOUND));
        dragonmaid$storage.loadPickupMode(state.getString("PickupMode"));
        dragonmaid$setKnowledge(state.getInt("Knowledge"));
        dragonmaid$setKnowledgeLevel(state.contains("KnowledgeLevel", net.minecraft.nbt.Tag.TAG_ANY_NUMERIC)
                ? state.getInt("KnowledgeLevel") : Knowledge.level(state.getInt("Knowledge")));
        dragonmaid$setHumanoid(state.getBoolean("Humanoid"));
        dragonmaid$setExecuted(state.getBoolean("Executed"));
        // Preserve known alpha.13 human injuries; never enroll unmarked, pre-mod corpses on load.
        boolean tracked = LifeStateMigration.trackedOnLoad(state, ((EntityDragonBase)(Object)this).getDeathStage());
        dragonmaid$setLifeTracked(tracked);
        // Targets are not persisted by the native dragon; an interrupted order is resumed on the next tick.
        dragonmaid$setCombatInterruptedRest(state.getBoolean("CombatInterruptedRest")
                && ((EntityDragonBase)(Object)this).getCommand() == 0,
                RestReturnGoal.Spot.load(state.getCompound("InterruptedRestSpot")));
        dragonmaid$setRecoveryTicks(state.getInt("RecoveryTicks"));
        if (dragonmaid$combatGoal != null) dragonmaid$combatGoal.loadCombatState(state);
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        if (LifeStateMigration.restoreLegacyInjuryAi(tag, dragon.isTame(), dragon.getOwnerUUID() != null,
                dragon.getDeathStage())) setNoAi(false);
        dragonmaid$loading = false;
        com.example.dragonmaid.data.HumanoidHealth.refresh(dragon);
        com.example.dragonmaid.combat.HumanoidKnockback.refresh(dragon);
        dragonmaid$accessories.invalidateEffects();
    }

    @Inject(method = "setModelDead", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$trackNewInjury(boolean dead, CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        if (!dead && !dragonmaid$loading && HumanoidLife.isInjured(dragon)
                && !InjuryRecovery.fullyHealed(getHealth(), getMaxHealth())) { ci.cancel(); return; }
        if (!level().isClientSide && !dragonmaid$loading && dead && !dragon.isModelDead() && dragon.isTame()) {
            dragonmaid$setLifeTracked(true);
            dragonmaid$setExecuted(false);
            dragonmaid$retaliationAttacker = null;
            dragonmaid$setCombatInterruptedRest(false, null);
            dragonmaid$recoveryTicks = 0;
        } else if (!level().isClientSide && !dragonmaid$loading && !dead && !dragon.isRemoved()
                && dragon.getDeathStage() == 0 && HumanoidLife.isInjured(dragon)) {
            dragon.setCommand(1);
            dragonmaid$awakeUntil = level().getGameTime() + 100;
            dragon.setInSittingPose(false);
            dragon.sleepProgress = 0;
            dragon.prevAnimationProgresses[1] = 0;
            if (dragonmaid$isHumanoid()) dragon.modelDeadProgress = 0;
            // Native dragon models reverse modelDeadProgress in updateDragonCommon.
            this.dead = false;
            deathTime = 0;
            dragonmaid$recoveryTicks = 0;
            dragon.hurtTime = 0;
            dragon.lookingForRoostAIFlag = false;
            dragon.setFlying(false);
            dragon.setHovering(false);
            dragon.setTackling(false);
            dragon.setTarget(null);
            dragon.setLastHurtByMob(null);
            dragon.setBreathingFire(false);
            HumanoidCombat.stopBreath(dragon);
            dragon.burningTarget = null;
            dragonmaid$setAction(0);
            navigation.stop();
            setDeltaMovement(0, getDeltaMovement().y, 0);
        }
    }

    @Inject(method = "setCommand", remap = false, at = @At("HEAD"))
    private void dragonmaid$replaceInterruptedRest(int command, CallbackInfo ci) {
        if (!dragonmaid$loading && command == 1) dragonmaid$retaliationAttacker = null;
        // External commands always supersede a pending combat interruption. The internal
        // transition to 0 marks the interruption after setCommand returns.
        if (!dragonmaid$loading && dragonmaid$combatInterruptedRest)
            dragonmaid$setCombatInterruptedRest(false, null);
    }

    @Inject(method = "setAgeInTicks", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$freezeAgeTicks(int age, CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        if (!dragonmaid$loading && HumanoidLife.isInjured(dragon) && age > dragon.getAgeInTicks()) ci.cancel();
    }

    @Inject(method = "setAgeInDays", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$freezeAgeDays(int days, CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        if (!dragonmaid$loading && HumanoidLife.isInjured(dragon) && days > dragon.getAgeInDays()) ci.cancel();
    }

    @Inject(method = "calculateArmorModifier", remap = false, at = @At("RETURN"), cancellable = true)
    private void dragonmaid$specialtyArmorBonus(CallbackInfoReturnable<Double> cir) {
        double bonus = DragonArmor.specialtyBonus((EntityDragonBase) (Object) this);
        if (bonus > 0) cir.setReturnValue(cir.getReturnValueD() + bonus);
    }

    @Inject(method = "updateAttributes", remap = false, at = @At("TAIL"))
    private void dragonmaid$accessoryArmorAfterNativeArmor(CallbackInfo ci) {
        if (!dragonmaid$loading) com.example.dragonmaid.data.CompanionGrowth.refresh((EntityDragonBase)(Object)this);
        if (!dragonmaid$loading) com.example.dragonmaid.data.HumanoidHealth.refresh((EntityDragonBase)(Object)this);
        if (!dragonmaid$loading) com.example.dragonmaid.combat.HumanoidKnockback.refresh((EntityDragonBase)(Object)this);
        if (!dragonmaid$loading && dragonmaid$accessories != null) {
            DragonAccessories.refresh((EntityDragonBase) (Object) this);
            MiniatureForm.refreshMovement((EntityDragonBase)(Object)this);
        }
    }

    @Inject(method = "setAgeInDays", remap = false, at = @At("RETURN"))
    private void dragonmaid$accessoryArmorAfterGrowth(int days, CallbackInfo ci) {
        if (!dragonmaid$loading) com.example.dragonmaid.combat.HumanoidKnockback.refresh((EntityDragonBase)(Object)this);
        if (!dragonmaid$loading && dragonmaid$accessories != null)
            DragonAccessories.refresh((EntityDragonBase) (Object) this);
    }

    @Unique private com.example.dragonmaid.combat.MiniatureEscortGoal dragonmaid$miniEscort;

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void dragonmaid$goals(CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        dragonmaid$restReturn = new RestReturnGoal(dragon);
        goalSelector.addGoal(-11, dragonmaid$restReturn);
        goalSelector.addGoal(-11, new com.example.dragonmaid.combat.ReunionGoal(dragon));
        goalSelector.addGoal(-12, new com.example.dragonmaid.combat.BondRescueGoal(dragon));
        dragonmaid$combatGoal = new HumanoidGoal(dragon);
        goalSelector.addGoal(-10, dragonmaid$combatGoal);
        dragonmaid$miniEscort = new com.example.dragonmaid.combat.MiniatureEscortGoal(dragon);
        goalSelector.addGoal(-9, dragonmaid$miniEscort);
        goalSelector.addGoal(-8, new BuckthornLure(dragon));
        dragonmaid$pickupGoal = new com.example.dragonmaid.inventory.DragonBagPickupGoal(dragon);
        goalSelector.addGoal(9, dragonmaid$pickupGoal);
        targetSelector.addGoal(-10, new HumanoidTargetGoal(dragon));
        targetSelector.removeAllGoals(goal -> goal.getClass() == HurtByTargetGoal.class);
        // Native owner-assist priorities 1/2 still take precedence in dragon form.
        targetSelector.addGoal(3, new NativeRetaliationGoal(dragon));
        targetSelector.addGoal(4, new com.example.dragonmaid.combat.NativeCompanionTargetGoal(dragon));
        targetSelector.addGoal(4, new com.example.dragonmaid.combat.WildDragonTargetGoal(dragon));
        targetSelector.addGoal(4, new com.example.dragonmaid.combat.NativeHostileTargetGoal(dragon));
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void dragonmaid$syncForm(CallbackInfo ci) {
        if (dragonmaid$lastForm != dragonmaid$isHumanoid()) dragonmaid$refreshForm();
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        BuckthornLure.check(dragon);
        if (!level().isClientSide && dragonmaid$retaliationAttacker != null
                && (dragonmaid$getRetaliationAttacker() == null || !DragonRetaliation.inRange(dragon, dragonmaid$retaliationAttacker))) {
            if (dragon.getTarget() == dragonmaid$retaliationAttacker) dragon.setTarget(null);
            dragonmaid$retaliationAttacker = null;
        }
        if (!isVehicle()) dragonmaid$mountJumpHeld = false;
        if (!level().isClientSide && dragonmaid$isHumanoid() && isVehicle()
                && !HumanoidGroundMount.canRemainMounted(dragon, getFirstPassenger())) ejectPassengers();
        if (!level().isClientSide && dragonmaid$isHumanoid()
                && (dragonmaid$flight != null || dragon.getDragonStage() >= 4 && (isVehicle() || dragon.getCommand() == 2)))
            dragonmaid$flightControl().tick();
        if (!level().isClientSide && dragonmaid$small != dragonmaid$miniWorn)
            MiniatureForm.retry(dragon);
        if (!level().isClientSide && dragonmaid$miniEscort != null) dragonmaid$miniEscort.checkTarget();
        // IAF can suspend goal ticks while seated, injured or AI-disabled. The entity
        // still ticks, so clear a stale glance even when its owning goal cannot run.
        // This only checks current state; it never searches for nearby players.
        if (!level().isClientSide && dragonmaid$isIdleLooking() && !HumanoidIdleLook.eligible(dragon))
            dragonmaid$setIdleLooking(false);
        if (!level().isClientSide && dragonmaid$combatInterruptedRest && !dragonmaid$isReturningToRest()
                && !com.example.dragonmaid.combat.BondRescueGoal.sweeping(dragon)
                && !dragon.isRemoved()
                && !dragon.isNoAi() && !dragon.isPassenger() && dragon.getControllingPassenger() == null
                && !com.github.alexthe666.iceandfire.entity.EntityGorgon.isStoneMob(dragon)) {
            LivingEntity target = dragon.getTarget();
            if (dragon.getCommand() != 0) {
                dragonmaid$setCombatInterruptedRest(false, null);
            } else if (target == null || !HumanoidTargetGoal.isEnemy(dragon, target)) {
                // Native dragons temporarily clear the target while shaking prey in their mouths.
                // Keep fighting until that living enemy is actually released or defeated.
                boolean holdingEnemy = dragon.getPassengers().stream().anyMatch(passenger ->
                        passenger instanceof LivingEntity living && HumanoidTargetGoal.isEnemy(dragon, living));
                if (!holdingEnemy) {
                    // Native selectors may briefly drop an alert target before they run again.
                    // Keep a reachable fresh companion attacker rather than sitting down first.
                    LivingEntity alert = dragonmaid$isHumanoid() ? null
                            : com.example.dragonmaid.combat.CompanionDefense.recentAttacker(dragon);
                    boolean validAlert = com.example.dragonmaid.combat.CompanionDefense.canAssist(dragon, alert);
                    // IAF clears its target for the entire shake animation, including after release.
                    boolean finishingShake = validAlert && dragon.getAnimation() == EntityDragonBase.ANIMATION_SHAKEPREY;
                    if (!finishingShake && validAlert
                            && com.example.dragonmaid.combat.WildDragonCombat.canAcquireTargets(dragon)
                            && dragon.canMove() && dragon.hasLineOfSight(alert)) {
                        dragon.setTarget(alert);
                    } else if (!finishingShake) {
                        // Let the ordinary sleep schedule resume after the dragon returns.
                        dragonmaid$awakeUntil = 0;
                        dragon.setTarget(null);
                        dragon.burningTarget = null;
                        dragon.setTackling(false);
                        dragon.setBreathingFire(false);
                        HumanoidCombat.stopBreath(dragon);
                        if (!dragonmaid$restReturn.begin()) {
                            dragon.getNavigation().stop();
                            dragon.setCommand(1);
                        }
                    }
                }
            }
        }
        if (DragonForms.unlocked(dragon) && dragon.hurtTime > 0 && !dragon.isSleeping() && !dragon.isModelDead()) {
            dragon.sleepProgress = 0;
            dragon.prevAnimationProgresses[1] = 0;
        }
    }

    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/IafDragonFlightManager;update()V",
            shift = At.Shift.AFTER, remap = false))
    private void dragonmaid$landNearBait(CallbackInfo ci) {
        BuckthornLure.approachFlight((EntityDragonBase)(Object)this);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void dragonmaid$clearStoppedBreath(CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        DragonAccessories.serverTick(dragon);
        // Disabled AI can bypass the goal's stop/tick callbacks; never resume an old strike on waking.
        if (!level().isClientSide && TailSweepSync.isBusy(dragon) && !HumanoidTailSweep.canAct(dragon)) {
            TailSweepSync.cancel(dragon);
            if (dragonmaid$getAction() == HumanoidTailSweep.ACTION) dragonmaid$setAction(0);
        }
        // A corpse or disabled AI may no longer tick its goal. Do not leave a permanent beam.
        if (!level().isClientSide && dragonmaid$isHumanoid() && !dragon.isVehicle() && !HumanoidForge.isWorking(dragon)
                && !HumanoidFlight.airborne(dragon)
                && (!dragon.isAlive() || dragon.isModelDead() || dragon.isNoAi() || dragon.isSleeping()
                || dragon.getCommand() == 1 || dragon.isPassenger() || dragon.getTarget() == null
                || !HumanoidTargetGoal.isEnemy(dragon, dragon.getTarget()))) {
            HumanoidCombat.stopBreath(dragon);
            // A killing claw can remove its target immediately. Let the active
            // claw pose finish instead of erasing it in the same server tick.
            int action = dragonmaid$getAction();
            boolean finishingAttack = (action == 1 || action == com.example.dragonmaid.combat.BladeMotion.KATANA_RELEASE)
                    && dragon.isAlive() && !dragon.isModelDead()
                    && !dragon.isNoAi() && !dragon.isSleeping() && dragon.getCommand() != 1 && !dragon.isPassenger();
            if (!TailSweepSync.isBusy(dragon) && !finishingAttack) dragonmaid$setAction(0);
        }
        if (!level().isClientSide && dragonmaid$isHumanoid() && dragonmaid$combatGoal != null) {
            dragonmaid$combatGoal.tickMountedCombat();
            dragonmaid$combatGoal.tickImmobileLook();
        }
    }

    @Inject(method = "updateBurnTarget", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$safeForge(CallbackInfo ci) {
        if (dragonmaid$isHumanoid() || HumanoidLife.isInjured((EntityDragonBase)(Object)this)) ci.cancel();
    }

    @Inject(method = "getDimensions", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$dimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
        if (dragonmaid$isHumanoid()) cir.setReturnValue(DragonForms.humanoidDimensions((EntityDragonBase) (Object) this, pose));
    }

    @Inject(method = "getScale", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$scale(CallbackInfoReturnable<Float> cir) {
        if (dragonmaid$isHumanoid()) cir.setReturnValue(1F);
        else if (dragonmaid$small) cir.setReturnValue(Math.min(MiniatureForm.visualSize((EntityDragonBase)(Object)this) * .35F, 7F));
    }

    // IAF's multipart refresh has its own lastScale cache. Compare and construct parts
    // in display units, without changing getRenderSize() for damage, AI or other mods.
    @Redirect(method = "refreshDimensions", at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;getRenderSize()F", remap = false))
    private float dragonmaid$multipartSize(EntityDragonBase dragon) { return MiniatureForm.visualSize(dragon); }

    @Redirect(method = {"getHeadPosition", "getRideHeightBase", "getRideHorizontalBase", "getRiderPosition",
            "updatePreyInMouth", "bob", "spawnGroundEffects"}, remap = false, at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;getRenderSize()F"))
    private float dragonmaid$attachmentSize(EntityDragonBase dragon) { return MiniatureForm.visualSize(dragon); }

    @Inject(method = "getStepHeight", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$step(CallbackInfoReturnable<Float> cir) {
        if (!dragonmaid$isHumanoid()) return;
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        // Vanilla can try to step during the same collision that lands a falling entity.
        // Wait for support before stepping so both sides resolve the landing first.
        cir.setReturnValue(!HumanoidGroundMount.active(dragon) ? 0.6F
                : onGround() && !HumanoidFlight.airborne(dragon) && getDeltaMovement().y <= 0 ? 1.0F : 0.0F);
    }

    @Inject(method = "resetParts", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$parts(float scale, CallbackInfo ci) {
        if (dragonmaid$isHumanoid()) ci.cancel();
    }

    @Inject(method = "updateParts", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$noHumanoidParts(CallbackInfo ci) {
        if (dragonmaid$isHumanoid()) ci.cancel();
    }

    @Inject(method = {"breakBlocks", "breakBlock"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$noSmallGrief(CallbackInfo ci) {
        if (dragonmaid$isHumanoid() || dragonmaid$isReturningToRest()
                || MiniatureForm.isSmall((EntityDragonBase)(Object)this)) ci.cancel();
    }

    @Inject(method = "isBlockExplicitlyPassable", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$smallCannotPathThroughBreakableBlocks(BlockState state, BlockPos pos,
            BlockPos entityPos, CallbackInfoReturnable<Boolean> cir) {
        if (MiniatureForm.isSmall((EntityDragonBase)(Object)this)) cir.setReturnValue(false);
    }

    @Inject(method = {"setFlying", "setHovering"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$noFlight(boolean value, CallbackInfo ci) {
        if (value && dragonmaid$isHumanoid()) ci.cancel();
    }

    @Inject(method = "isAllowedToTriggerFlight", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$grounded(CallbackInfoReturnable<Boolean> cir) {
        if (dragonmaid$isHumanoid()) cir.setReturnValue(false);
    }

    @Inject(method = "canAddPassenger", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$humanoidRider(Entity passenger, CallbackInfoReturnable<Boolean> cir) {
        if (dragonmaid$isHumanoid())
            cir.setReturnValue(!isVehicle() && HumanoidGroundMount.eligible((EntityDragonBase) (Object) this, passenger));
    }

    @Inject(method = "updateRider", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$groundRiderControls(CallbackInfo ci) {
        if (dragonmaid$isHumanoid() && isVehicle()) ci.cancel();
    }

    @ModifyArg(method = "updateRider", remap = false, index = 2, at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/util/DragonUtils;riderLookingAtEntity(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;D)Lnet/minecraft/world/entity/LivingEntity;"))
    private double dragonmaid$mountedNativeBiteReach(double reach) {
        return dragonmaid$isHumanoid() ? reach : DragonCombatAccessories.clawRadius((EntityDragonBase) (Object) this, reach);
    }

    @Inject(method = "positionRider", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$groundRiderSeat(Entity passenger, Entity.MoveFunction move, CallbackInfo ci) {
        if (!dragonmaid$isHumanoid()) return;
        if (hasPassenger(passenger))
            move.accept(passenger, getX(), getY() + HumanoidGroundMount.seatHeight((EntityDragonBase) (Object) this), getZ());
        ci.cancel();
    }

    @Inject(method = "getDismountLocationForPassenger", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$groundDismount(LivingEntity passenger, CallbackInfoReturnable<Vec3> cir) {
        if (dragonmaid$isHumanoid())
            cir.setReturnValue(HumanoidGroundMount.dismount((EntityDragonBase) (Object) this, passenger));
    }

    @Override protected Vec3 getRiddenInput(Player rider, Vec3 input) {
        return dragonmaid$isHumanoid() ? new Vec3(rider.xxa, 0, rider.zza) : super.getRiddenInput(rider, input);
    }

    @Override protected float getRiddenSpeed(Player rider) {
        return dragonmaid$isHumanoid()
                ? (float) getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)
                : super.getRiddenSpeed(rider);
    }

    @Override protected float getFlyingSpeed() {
        if (!HumanoidGroundMount.active((EntityDragonBase) (Object) this)) return super.getFlyingSpeed();
        // Keep ordinary ground pace with vanilla air drag (0.91). On a normal
        // block, ground acceleration is getSpeed() and drag is 0.6 * 0.91.
        return getSpeed() * ((1.0F - 0.91F) / (1.0F - 0.6F * 0.91F));
    }

    @Override protected void tickRidden(Player rider, Vec3 input) {
        super.tickRidden(rider, input);
        if (!dragonmaid$isHumanoid()) return;
        float yaw = rider.getYRot();
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
        int action = dragonmaid$getAction();
        setXRot(action == 2 || action == 3 || action == com.example.dragonmaid.combat.AirTridentThrow.ACTION
                || rider.level().isClientSide && com.example.dragonmaid.movement.HumanoidFlight.of((EntityDragonBase) (Object) this).wantsBreath()
                ? rider.getXRot() : 0);
        boolean jumping = ((RiderJumpAccessor) rider).dragonmaid$riderJumping();
        if (jumping && !HumanoidFlight.airborne((EntityDragonBase) (Object) this)
                && !dragonmaid$mountJumpHeld && isControlledByLocalInstance()
                && onGround() && !isInWaterOrBubble() && !isInLava()) jumpFromGround();
        dragonmaid$mountJumpHeld = jumping;
    }

    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$companionInteract(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        var mirror = player.getItemInHand(hand);
        if (mirror.is(ModItems.DRAGON_MIRROR.get())) {
            cir.setReturnValue(mirror.interactLivingEntity(player, dragon, hand));
            return;
        }
        if (hand == InteractionHand.MAIN_HAND && mirror.isEmpty() && player.getOffhandItem().is(ModItems.DRAGON_MIRROR.get())) {
            cir.setReturnValue(InteractionResult.PASS);
            return;
        }
        if (com.example.dragonmaid.menu.DragonPanelInteraction.deferToPlayer(dragon, player, hand)) {
            cir.setReturnValue(InteractionResult.PASS);
            return;
        }
        if (HumanoidLife.isInjured(dragon) && hand == InteractionHand.MAIN_HAND
                && player.getMainHandItem().isEmpty() && !player.getOffhandItem().isEmpty()) {
            cir.setReturnValue(InteractionResult.PASS);
            return; // Let the offhand reach its own interaction, without entering corpse harvesting.
        }
        if (dragonmaid$injuryInteraction(player, hand)) {
            cir.setReturnValue(InteractionResult.sidedSuccess(level().isClientSide));
            return;
        }
        var held = player.getItemInHand(hand);
        if (dragonmaid$isHumanoid() && held.is(net.minecraft.world.item.Items.SADDLE)
                && !player.isShiftKeyDown() && HumanoidGroundMount.eligible(dragon, player)) {
            if (!isVehicle() && !player.isPassenger()) {
                if (level().isClientSide) {
                    cir.setReturnValue(InteractionResult.SUCCESS);
                } else if (HumanoidGroundMount.mount(dragon, player)) {
                    if (dragonmaid$combatGoal != null) dragonmaid$combatGoal.stop();
                    refreshDimensions();
                    cir.setReturnValue(InteractionResult.CONSUME);
                }
            }
            return;
        }
        if (held.is(com.example.dragonmaid.item.ModItems.REINFORCED_DRAGON_HORN.get())) {
            cir.setReturnValue(held.interactLivingEntity(player, dragon, hand));
        }
    }

    @Inject(method = "mobInteract", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/entity/player/Player;isShiftKeyDown()Z"), cancellable = true)
    private void dragonmaid$skipNativeEmptyHandMount(Player player, InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir) {
        // IAF broadcasts its mount packet even when Forge cancels startRiding. Stop at
        // its empty-stack branch, including when a depleted main-hand stack masked the other hand.
        if (dragonmaid$isHumanoid() && !player.isShiftKeyDown()) cir.setReturnValue(InteractionResult.PASS);
    }

    @Redirect(method = "mobInteract", at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;isOwnedBy(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean dragonmaid$openNativeMealBranch(EntityDragonBase dragon, LivingEntity owner, Player player, InteractionHand hand) {
        if (BuckthornDragonMealItem.isBeingUsed(player, hand)) return BuckthornDragonMealItem.canFeed(player, dragon);
        return dragon.isOwnedBy(owner);
    }

    @Redirect(method = "mobInteract", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;tame(Lnet/minecraft/world/entity/player/Player;)V"))
    private void dragonmaid$keepBaitFedDragonWild(EntityDragonBase dragon, Player owner, Player player, InteractionHand hand) {
        if (!BuckthornDragonMealItem.isBeingUsed(player, hand)) dragon.tame(owner);
    }

    @Redirect(method = "mobInteract", slice = @Slice(
            from = @At(value = "FIELD", remap = false, target = "Lcom/github/alexthe666/iceandfire/item/IafItemRegistry;DRAGON_MEAL:Lnet/minecraftforge/registries/RegistryObject;"),
            to = @At(value = "INVOKE", remap = false, target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;growDragon(I)V")),
            at = @At(value = "INVOKE", remap = false, target = "Lnet/minecraftforge/registries/RegistryObject;get()Ljava/lang/Object;"))
    private Object dragonmaid$recognizeBaitAsNativeMeal(net.minecraftforge.registries.RegistryObject<?> regularMeal,
            Player player, InteractionHand hand) {
        return BuckthornDragonMealItem.isBeingUsed(player, hand) ? ModItems.BUCKTHORN_DRAGON_MEAL.get() : regularMeal.get();
    }

    // Only the native meat/fish branch, after IAF has accepted this bite.
    @Inject(method = "mobInteract", slice = @Slice(
            from = @At(value = "INVOKE", remap = false, target = "Lcom/github/alexthe666/iceandfire/api/FoodUtils;getFoodPoints(Lnet/minecraft/world/item/ItemStack;ZZ)I"),
            to = @At(value = "FIELD", remap = false, target = "Lcom/github/alexthe666/iceandfire/item/IafItemRegistry;DRAGON_MEAL:Lnet/minecraftforge/registries/RegistryObject;")),
            at = @At(value = "INVOKE", remap = false, target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;setHunger(I)V"))
    private void dragonmaid$startMeat(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        var dragon = (EntityDragonBase) (Object) this;
        dragonmaid$handFedMeal = !level().isClientSide && dragon.isOwnedBy(player)
                && !HumanoidLife.isInjured(dragon)
                ? CompanionAffinity.Meal.meat(dragon) : null;
    }

    @Redirect(method = "mobInteract", at = @At(value = "INVOKE", remap = false,
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;growDragon(I)V"))
    private void dragonmaid$growFromBait(EntityDragonBase dragon, int days, Player player, InteractionHand hand) {
        dragonmaid$handFedMeal = null;
        if (BuckthornDragonMealItem.isBeingUsed(player, hand)) {
            BuckthornDragonMealItem.grow(dragon, player);
        } else if (!level().isClientSide && dragon.isOwnedBy(player)
                && !HumanoidLife.isInjured(dragon) && player.getItemInHand(hand).is(IafItemRegistry.DRAGON_MEAL.get())) {
            dragonmaid$handFedMeal = CompanionAffinity.Meal.grow(dragon, days);
        } else {
            dragon.growDragon(days);
        }
    }

    // Both accepted bites apply food bonuses after recovery, even when Creative skips stack consumption.
    @Inject(method = "mobInteract", slice = @Slice(
            from = @At(value = "INVOKE", remap = false, target = "Lcom/github/alexthe666/iceandfire/api/FoodUtils;getFoodPoints(Lnet/minecraft/world/item/ItemStack;ZZ)I"),
            to = @At(value = "FIELD", remap = false, target = "Lcom/github/alexthe666/iceandfire/item/IafItemRegistry;SICKLY_DRAGON_MEAL:Lnet/minecraftforge/registries/RegistryObject;")),
            at = @At(value = "INVOKE", remap = false, shift = At.Shift.AFTER,
                    target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;eatFoodBonus(Lnet/minecraft/world/item/ItemStack;)V"), require = 2)
    private void dragonmaid$settleHandFedMeal(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        CompanionAffinity.Meal meal = dragonmaid$handFedMeal;
        dragonmaid$handFedMeal = null;
        if (meal != null) meal.finish((EntityDragonBase) (Object) this);
    }

    // Native command staff cycles the temporarily suspended rest order, not the combat-only 0.
    @Redirect(method = "mobInteract", at = @At(value = "INVOKE", remap = false, ordinal = 0,
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;getCommand()I"))
    private int dragonmaid$logicalCommandForStaff(EntityDragonBase dragon) {
        return dragonmaid$combatInterruptedRest ? 1 : dragon.getCommand();
    }

    @Inject(method = "interactAt", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$protectInjured(Player player, Vec3 hit, InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir) {
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        if (HumanoidLife.isInjured(dragon)) {
            // Route one interaction through mobInteract, never through native corpse harvesting.
            cir.setReturnValue(dragon.mobInteract(player, hand));
        }
    }

    @Redirect(method = "mobInteract", at = @At(value = "INVOKE", remap = false,
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;getSummoningCrystal()Lnet/minecraft/world/item/Item;"))
    private net.minecraft.world.item.Item dragonmaid$universalCrystal(EntityDragonBase dragon, Player player,
            InteractionHand hand) {
        var stack = player.getMainHandItem().isEmpty() ? player.getItemInHand(hand) : player.getMainHandItem();
        // Preserve the native owner check, one-dragon limit, NBT and binding effects.
        if (!player.isSpectator() && stack.is(com.example.dragonmaid.item.ModItems.TRINITY_DRAGON_GEM.get())) {
            if (dragon.level() instanceof net.minecraft.server.level.ServerLevel level)
                com.example.dragonmaid.item.TrinityDragonGemItem.clearDeadBinding(stack, level);
            return stack.getItem();
        }
        return dragon.getSummoningCrystal();
    }

    @Redirect(method = "mobInteract", at = @At(value = "INVOKE", remap = false,
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;isModelDead()Z"))
    private boolean dragonmaid$allowInjuryFeeding(EntityDragonBase dragon, Player player, InteractionHand hand) {
        return dragon.isModelDead() && !(HumanoidLife.isInjured(dragon) && InjuryRecovery.nativeInteraction(dragon, player, hand));
    }

    @Redirect(method = "mobInteract", at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;isFood(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean dragonmaid$noInjuredBreeding(EntityDragonBase dragon, net.minecraft.world.item.ItemStack stack) {
        return !HumanoidLife.isInjured(dragon) && dragon.isFood(stack);
    }

    @Inject(method = "mobInteract", at = @At("RETURN"))
    private void dragonmaid$finishFeeding(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        InjuryRecovery.finish((EntityDragonBase)(Object)this);
    }

    @Redirect(method = "mobInteract", at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;heal(F)V"))
    private void dragonmaid$mealHealingFloor(EntityDragonBase dragon, float amount, Player player, InteractionHand hand) {
        if (BuckthornDragonMealItem.isBeingUsed(player, hand)) {
            dragon.heal(dragon.getMaxHealth() * .75F);
            return;
        }
        var stack = player.getMainHandItem().isEmpty() ? player.getItemInHand(hand) : player.getMainHandItem();
        dragon.heal(stack.is(IafItemRegistry.DRAGON_MEAL.get()) ? InjuryRecovery.mealHealing(amount) : amount);
    }

    @Unique private boolean dragonmaid$injuryInteraction(Player player, InteractionHand hand) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        if (!HumanoidLife.isInjured(dragon)) return false;
        var stack = player.getMainHandItem().isEmpty() ? player.getItemInHand(hand) : player.getMainHandItem();
        if (stack.is(IafItemRegistry.SICKLY_DRAGON_MEAL.get())) {
            if (!level().isClientSide && dragon.isOwnedBy(player) && !player.isSpectator())
                player.displayClientMessage(Component.translatable("message.dragonmaid.injury_no_sickly_meal"), true);
            return true; // No item consumption, healing, hunger or permanent aging change.
        }
        if (InjuryRecovery.nativeInteraction(dragon, player, hand)) return false;
        if (dragon.isOwnedBy(player) && !player.isSpectator() && player.isShiftKeyDown()
                && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
            if (hand == InteractionHand.MAIN_HAND) dragon.openInventory(player);
            return true;
        }
        if (!level().isClientSide && hand == InteractionHand.MAIN_HAND && !player.isSpectator()) {
            if (!dragon.isOwnedBy(player)) {
                player.displayClientMessage(Component.translatable("message.dragonmaid.execution_owner_only"), true);
            } else if (player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
                player.displayClientMessage(Component.translatable("message.dragonmaid.injury_alive"), true);
            } else if (player.mayBuild() && player.getMainHandItem().is(HumanoidLife.EXECUTION_TOOLS)
                    && player instanceof ServerPlayer serverPlayer) {
                if (dragon.getHealth() > 0.0F)
                    player.displayClientMessage(Component.translatable("message.dragonmaid.execution_requires_zero_health"), true);
                else ExecutionConfirmation.request(serverPlayer, dragon);
            } else if (player.getItemInHand(hand).getItem() instanceof com.github.alexthe666.iceandfire.item.ItemDragonHorn) {
                player.displayClientMessage(Component.translatable("message.dragonmaid.injury_no_horn"), true);
            } else {
                player.displayClientMessage(Component.translatable("message.dragonmaid.requires_execution"), true);
            }
        }
        // Consume this click. The execution click itself must never advance native harvesting.
        return true;
    }

    @Inject(method = "createNavigator(Lnet/minecraft/world/level/Level;Lcom/github/alexthe666/iceandfire/pathfinding/raycoms/AdvancedPathNavigate$MovementType;Lcom/github/alexthe666/iceandfire/pathfinding/raycoms/PathingStuckHandler;FF)Lnet/minecraft/world/entity/ai/navigation/PathNavigation;",
            remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$navigation(Level world, AdvancedPathNavigate.MovementType type,
            PathingStuckHandler handler, float width, float height, CallbackInfoReturnable<PathNavigation> cir) {
        if (dragonmaid$isHumanoid()) {
            if (HumanoidWater.canDive((EntityDragonBase)(Object)this)) {
                navigation = new HumanoidAmphibiousNavigation(this, world);
                cir.setReturnValue(navigation);
                return;
            }
            GroundPathNavigation nav = new HumanoidGroundNavigation(this, world);
            nav.setCanFloat(true);
            navigation = nav;
            cir.setReturnValue(nav);
        }
    }

    @Inject(method = "switchNavigator", remap = false, at = @At("TAIL"))
    private void dragonmaid$humanMoveControl(int type, CallbackInfo ci) {
        if (dragonmaid$isHumanoid()) moveControl = new HumanoidMoveControl((EntityDragonBase)(Object)this);
    }

    @Override public float getPathfindingMalus(BlockPathTypes type) {
        float original = super.getPathfindingMalus(type);
        return dragonmaid$isHumanoid() ? HumanoidHazards.malus(this, type, original) : original;
    }

    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$walk(Vec3 movement, CallbackInfo ci) {
        if (dragonmaid$isHumanoid()) {
            EntityDragonBase dragon = (EntityDragonBase) (Object) this;
            if (HumanoidFlight.airborne(dragon)) {
                dragonmaid$flightControl().travel(movement);
            } else if (HumanoidGroundMount.active(dragon)) {
                boolean leavingGround = isControlledByLocalInstance() && onGround()
                        && !isInWaterOrBubble() && !isInLava() && !shouldDiscardFriction();
                var ground = leavingGround ? getBlockPosBelowThatAffectsMyMovement() : null;
                super.travel(movement);
                if (ground != null && !onGround() && !isInWaterOrBubble() && !isInLava()) {
                    // The takeoff tick used ground drag. Carry its collision-adjusted momentum
                    // into the air without applying the block's friction to that tick as well.
                    float friction = level().getBlockState(ground).getFriction(level(), ground, this);
                    if (friction > 0) setDeltaMovement(getDeltaMovement().multiply(1.0 / friction, 1, 1.0 / friction));
                }
            } else if (!HumanoidWater.travel(dragon, movement)) {
                super.travel(dragon.canMove() ? movement : Vec3.ZERO);
            }
            ci.cancel();
        }
    }

    @Inject(method = "isInWater", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$water(CallbackInfoReturnable<Boolean> cir) {
        if (dragonmaid$isHumanoid()) cir.setReturnValue(super.isInWater());
    }

    @Inject(method = "getHeadPosition", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$head(CallbackInfoReturnable<Vec3> cir) {
        if (dragonmaid$isHumanoid()) cir.setReturnValue(getEyePosition());
    }
}
