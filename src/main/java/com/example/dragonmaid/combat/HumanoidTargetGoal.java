package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.compat.CompanionRelations;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import java.util.Comparator;
import java.util.EnumSet;

public final class HumanoidTargetGoal extends Goal {
    private static final double CLOSE_THREAT_RANGE_SQR = 4 * 4;
    private static final int RECENT_HIT_TICKS = 40;
    private static final int ASSIST_TICKS = 100;
    private final EntityDragonBase dragon;
    private final GuardTargetProgress progress = new GuardTargetProgress();
    public HumanoidTargetGoal(EntityDragonBase dragon) {
        this.dragon = dragon;
        setFlags(EnumSet.of(Flag.TARGET));
    }
    @Override public boolean canUse() { return DragonForms.isHumanoid(dragon); }
    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void stop() { dragon.setTarget(null); progress.reset(); }

    public static boolean isEnemy(EntityDragonBase dragon, LivingEntity entity) {
        // Ice and Fire keeps harvestable dragon corpses "alive" until they are removed.
        // Reject their separate death state before retaliation or hostile-type checks.
        if (entity instanceof EntityDragonBase targetDragon && targetDragon.isModelDead()) return false;
        if (entity == dragon || !entity.isAlive() || entity.level() != dragon.level()
                || CompanionRelations.isAlly(dragon, entity)) return false;
        LivingEntity owner = dragon.getOwner();
        CombatLists lists = CombatLists.of(dragon);
        CombatLists.Rule rule = lists.rule(entity);
        if (rule == CombatLists.Rule.NEVER) return false;
        if (entity instanceof Player player) {
            if (player.isCreative() || player.isSpectator() || dragon.getServer() == null
                    || !dragon.getServer().isPvpAllowed()
                    || owner instanceof Player ownerPlayer && !ownerPlayer.canHarmPlayer(player)) return false;
        }
        // A mob looking at us is not yet a hit. Counter-only rules require actual combat.
        if (rule == CombatLists.Rule.COUNTER || lists.exclusive() && rule == CombatLists.Rule.DEFAULT) {
            return DragonRetaliation.isAttacker(dragon, entity) || wasHitBy(dragon, entity)
                    || owner != null && (wasHitBy(owner, entity) || recentlyAttacked(owner, entity))
                    || CompanionDefense.revision(dragon, entity) >= 0;
        }
        boolean threatened = DragonRetaliation.isAttacker(dragon, entity) || threatens(entity, dragon) || owner != null
                && (threatens(entity, owner) || recentlyAttacked(owner, entity))
                || CompanionDefense.isThreat(dragon, entity);
        // Players and foreign companions are neutral until combat, including tamed monsters from other mods.
        if (entity instanceof Player || !CompanionRelations.protectedOwners(entity).isEmpty()) return threatened;
        return rule == CombatLists.Rule.ATTACK || entity instanceof Enemy
                || WildDragonCombat.isHostileWildDragon(dragon, entity) || threatened;
    }

    static boolean patrolCandidate(EntityDragonBase dragon, LivingEntity candidate) {
        return candidate instanceof Enemy || CombatLists.of(dragon).rule(candidate) == CombatLists.Rule.ATTACK;
    }

    private static boolean recent(LivingEntity actor, int timestamp) {
        int age = actor.tickCount - timestamp;
        return age >= 0 && age <= ASSIST_TICKS;
    }

    private static boolean recentlyAttacked(LivingEntity actor, LivingEntity target) {
        return actor.getLastHurtMob() == target && recent(actor, actor.getLastHurtMobTimestamp());
    }

    private static boolean threatens(LivingEntity attacker, LivingEntity victim) {
        return attacker instanceof Mob mob && mob.getTarget() == victim
                || wasHitBy(victim, attacker);
    }

    private static boolean wasHitBy(LivingEntity victim, LivingEntity attacker) {
        return victim.getLastHurtByMob() == attacker && recent(victim, victim.getLastHurtByMobTimestamp());
    }

    private boolean canSelect(LivingEntity candidate) {
        return candidate != null && isEnemy(dragon, candidate) && GuardEscort.reachableTarget(dragon, candidate)
                && (GuardEscort.owner(dragon) != null || WildDragonCombat.withinTargetRange(dragon, candidate))
                && dragon.hasLineOfSight(candidate) && mayRetry(candidate);
    }

    private boolean attackOpportunity(LivingEntity target) {
        return BreathProfile.forDragon(dragon).canHit(dragon, target)
                || dragon.distanceToSqr(target) <= Math.pow(HumanoidCombat.clawReach(dragon), 2)
                && dragon.hasLineOfSight(target);
    }

    private GuardTargetProgress.ThreatState threats(LivingEntity candidate) {
        LivingEntity owner = dragon.getOwner();
        int sinceHit = dragon.tickCount - dragon.getLastHurtByMobTimestamp();
        int selfHit = candidate == dragon.getLastHurtByMob() && sinceHit >= 0 && sinceHit <= RECENT_HIT_TICKS
                ? dragon.getLastHurtByMobTimestamp() : -1;
        int ownerHit = owner != null && candidate == owner.getLastHurtByMob()
                && recent(owner, owner.getLastHurtByMobTimestamp()) ? owner.getLastHurtByMobTimestamp() : -1;
        int ownerAttack = owner != null && candidate == owner.getLastHurtMob()
                && recent(owner, owner.getLastHurtMobTimestamp()) ? owner.getLastHurtMobTimestamp() : -1;
        return new GuardTargetProgress.ThreatState(selfHit, ownerHit, ownerAttack,
                CompanionDefense.revision(dragon, candidate));
    }

    private boolean mayRetry(LivingEntity candidate) {
        if (!progress.isDeferred(candidate.getUUID(), dragon.tickCount)) return true;
        // A continuing mob target or the same recent hit must not undo deferral on every selector tick.
        return progress.maySelect(candidate.getUUID(), dragon.tickCount, attackOpportunity(candidate), threats(candidate));
    }

    private void checkGuardProgress(LivingEntity owner) {
        if (owner == null) { progress.reset(); return; }
        LivingEntity target = dragon.getTarget();
        if (target == null) { progress.forgetTarget(); return; }
        if (!mayRetry(target)) { dragon.setTarget(null); progress.forgetTarget(); return; }
        if (dragon.tickCount % GuardTargetProgress.CHECK_INTERVAL_TICKS != 0) return;
        if (progress.shouldAbandon(target.getUUID(), dragon.tickCount, dragon.position(),
                attackOpportunity(target), HumanoidFlight.autonomousInAir(dragon) || !dragon.getNavigation().isDone())) {
            progress.defer(target.getUUID(), dragon.tickCount, threats(target));
            dragon.setTarget(null);
        }
    }

    private boolean prioritizeOwnerCombat(LivingEntity owner) {
        if (owner == null || !owner.isAlive() || owner.isSpectator() || owner.level() != dragon.level()) return false;
        LivingEntity attacker = owner.getLastHurtByMob();
        if (recent(owner, owner.getLastHurtByMobTimestamp()) && canSelect(attacker)
                && !DragonForms.state(dragon).dragonmaid$ignoreOwnerHurtMemory(owner)) {
            dragon.setTarget(attacker);
            return true;
        }
        LivingEntity current = dragon.getTarget();
        if (canSelect(current) && threatens(current, owner)) return true;
        // Find an attacker targeting the owner even before its next successful hit.
        if (dragon.tickCount % 5 == 0) {
            LivingEntity threat = dragon.level().getEntitiesOfClass(LivingEntity.class,
                    owner.getBoundingBox().inflate(8), e -> threatens(e, owner) && canSelect(e)).stream()
                    .min(Comparator.comparingDouble(owner::distanceToSqr)).orElse(null);
            if (threat != null) { dragon.setTarget(threat); return true; }
        }
        LivingEntity victim = owner.getLastHurtMob();
        if (recent(owner, owner.getLastHurtMobTimestamp()) && canSelect(victim)) {
            dragon.setTarget(victim);
            return true;
        }
        return false;
    }

    private boolean isCloseThreat(LivingEntity candidate) {
        if (candidate == null || dragon.distanceToSqr(candidate) > CLOSE_THREAT_RANGE_SQR
                || !isEnemy(dragon, candidate) || !GuardEscort.reachableTarget(dragon, candidate)) return false;
        boolean attacking = candidate instanceof Mob mob && mob.getTarget() == dragon;
        int sinceHit = dragon.tickCount - dragon.getLastHurtByMobTimestamp();
        boolean justHit = candidate == dragon.getLastHurtByMob() && sinceHit >= 0 && sinceHit <= RECENT_HIT_TICKS;
        return (attacking || justHit) && dragon.hasLineOfSight(candidate) && mayRetry(candidate);
    }

    private boolean prioritizeCloseThreat() {
        // Keep fighting an existing close attacker instead of bouncing between nearby mobs.
        if (isCloseThreat(dragon.getTarget())) return true;
        // A freshly received hit can interrupt distant aiming immediately, without an entity scan.
        LivingEntity attacker = dragon.getLastHurtByMob();
        if (isCloseThreat(attacker)) {
            dragon.setTarget(attacker);
            return true;
        }
        // Catch attackers approaching from behind before their next successful hit.
        if (dragon.tickCount % 5 != 0) return false;
        LivingEntity threat = dragon.level().getEntitiesOfClass(LivingEntity.class,
                dragon.getBoundingBox().inflate(4), this::isCloseThreat).stream()
                .min(Comparator.comparingDouble(dragon::distanceToSqr)).orElse(null);
        if (threat == null) return false;
        dragon.setTarget(threat);
        return true;
    }

    @Override public void tick() {
        if (dragon.isModelDead() || dragon.getCommand() == 1 || dragon.isOrderedToSit() || dragon.isSleeping()
                || dragon.isNoAi() || dragon.isPassenger() || !dragon.isAlive() || HumanoidLife.isInjured(dragon)
                || DragonForms.state(dragon).dragonmaid$isReturningToRest() || EntityGorgon.isStoneMob(dragon)) {
            dragon.setTarget(null);
            progress.forgetTarget();
            return;
        }
        LivingEntity owner = GuardEscort.owner(dragon);
        if (dragon.getCommand() == 2 && owner == null) {
            dragon.setTarget(null);
            progress.reset();
            return;
        }
        LivingEntity current = dragon.getTarget();
        if (current != null && (!isEnemy(dragon, current) || owner == null
                && !DragonRetaliation.isAttacker(dragon, current) && !WildDragonCombat.withinTargetRange(dragon, current)
                || !GuardEscort.reachableTarget(dragon, current))) dragon.setTarget(null);
        checkGuardProgress(owner);
        if (prioritizeCloseThreat()) return;
        if (prioritizeOwnerCombat(dragon.getOwner())) return;
        LivingEntity companionAttacker = CompanionDefense.recentAttacker(dragon);
        if (canSelect(companionAttacker)) {
            dragon.setTarget(companionAttacker);
            return;
        }
        if (dragon.getTarget() == null) {
            LivingEntity attacker = DragonForms.state(dragon).dragonmaid$getRetaliationAttacker();
            if (DragonRetaliation.isAttacker(dragon, attacker) && isEnemy(dragon, attacker) && mayRetry(attacker)) {
                dragon.setTarget(attacker);
                return;
            }
        }
        if (dragon.tickCount % 10 != 0) return;
        // Preserve any valid current fight after the close-threat/owner/companion priorities above.
        if (dragon.getTarget() != null) return;
        // Wandering companions defend nearby pets without adopting escort movement.
        if (owner == null && dragon.getCommand() == 0 && CompanionDefense.canRespond(dragon)) {
            LivingEntity threat = dragon.level().getEntitiesOfClass(LivingEntity.class,
                    dragon.getBoundingBox().inflate(24), e -> CompanionDefense.isThreat(dragon, e) && canSelect(e))
                    .stream().min(Comparator.comparingDouble(dragon::distanceToSqr)).orElse(null);
            if (threat != null) { dragon.setTarget(threat); return; }
        }
        if (WildDragonCombat.canAcquireTargets(dragon)) {
            LivingEntity origin = owner == null ? dragon : owner;
            double range = WildDragonCombat.targetRange();
            LivingEntity wild = dragon.level().getEntitiesOfClass(EntityDragonBase.class,
                    origin.getBoundingBox().inflate(range), candidate -> WildDragonCombat.isHostileWildDragon(dragon, candidate)
                            && WildDragonCombat.distanceToSqr(dragon, origin, candidate) <= range * range && canSelect(candidate))
                    .stream().min(Comparator.comparingDouble(candidate -> WildDragonCombat.distanceToSqr(dragon, dragon, candidate)))
                    .orElse(null);
            if (wild != null) { dragon.setTarget(wild); return; }
        }
        if (owner != null) {
            // Keep a valid target through repositioning and temporary obstruction; do not reset preparation.
            if (dragon.getTarget() != null) return;
            double searchRange = DragonMaidConfig.GUARD_COMBAT_RADIUS.get()
                    + BreathProfile.forDragon(dragon).range();
            dragon.setTarget(dragon.level().getEntitiesOfClass(LivingEntity.class,
                    owner.getBoundingBox().inflate(searchRange), e -> isEnemy(dragon, e) && GuardEscort.reachableTarget(dragon, e)
                            && dragon.hasLineOfSight(e) && mayRetry(e))
                    .stream().min(Comparator.comparingDouble(dragon::distanceToSqr)).orElse(null));
        } else {
            if (dragon.getCommand() == 0 && DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() >= 1) {
                dragon.setTarget(dragon.level().getEntitiesOfClass(Mob.class,
                                dragon.getBoundingBox().inflate(24),
                                e -> patrolCandidate(dragon, e) && canSelect(e))
                        .stream().min(Comparator.comparingDouble(dragon::distanceToSqr)).orElse(null));
                if (dragon.getTarget() != null) return;
            }
        }
    }
}
