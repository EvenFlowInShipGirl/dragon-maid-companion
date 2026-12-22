package com.example.dragonmaid.data;

import com.example.dragonmaid.combat.RestReturnGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Implemented on the original Ice and Fire dragon; no replacement entity is spawned. */
public interface DragonState {
    com.example.dragonmaid.appearance.Appearance dragonmaid$getAppearance();
    void dragonmaid$setAppearance(com.example.dragonmaid.appearance.Appearance look);
    com.example.dragonmaid.accessory.DragonAccessoryInventory dragonmaid$getAccessories();
    com.example.dragonmaid.accessory.DragonStorageInventory dragonmaid$getStorage();
    int dragonmaid$getKnowledgeLevel();
    void dragonmaid$setKnowledgeLevel(int level);
    int dragonmaid$getKnowledge();
    void dragonmaid$setKnowledge(int knowledge);
    /** Paid advancement books, keyed by the target knowledge rank. */
    net.minecraft.nbt.CompoundTag dragonmaid$getKnowledgeProgress();
    boolean dragonmaid$isHumanoid();
    void dragonmaid$setHumanoid(boolean humanoid);
    boolean dragonmaid$isIdleLooking();
    void dragonmaid$setIdleLooking(boolean looking);
    boolean dragonmaid$hasFrostyTail();
    void dragonmaid$setFrostyTail(boolean equipped);
    boolean dragonmaid$hasSealSwiftness();
    void dragonmaid$setSealSwiftness(boolean equipped);
    boolean dragonmaid$isFastClaw();
    int dragonmaid$getMeleeMotion();
    void dragonmaid$setMeleeMotion(int motion);
    void dragonmaid$setBladeMotion(int action, int started);
    int dragonmaid$getAction();
    void dragonmaid$setAction(int action);
    boolean dragonmaid$isExecuted();
    void dragonmaid$setExecuted(boolean executed);
    boolean dragonmaid$isLifeTracked();
    void dragonmaid$setLifeTracked(boolean tracked);
    LivingEntity dragonmaid$getRetaliationAttacker();
    boolean dragonmaid$isCombatInterruptedRest();
    boolean dragonmaid$isReturningToRest();
    RestReturnGoal.Spot dragonmaid$getInterruptedRestSpot();
    void dragonmaid$setCombatInterruptedRest(boolean interrupted, RestReturnGoal.Spot spot);
    int dragonmaid$getNativeBreathTicks();
    void dragonmaid$setNativeBreathTicks(int ticks);
    int dragonmaid$getRecoveryTicks();
    void dragonmaid$setRecoveryTicks(int ticks);
    void dragonmaid$wakeForOwnerDamage(long timestamp, LivingEntity attacker);
    boolean dragonmaid$ignoreOwnerHurtMemory(LivingEntity owner);
    void dragonmaid$wakeForCompanionDamage(LivingEntity attacker);
    void dragonmaid$refreshForm();
    boolean dragonmaid$canBreakBlock(BlockPos pos, BlockState state);
}
