package com.example.dragonmaid.combat;

import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.animation.TailSweepState;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.CompanionBladeItem;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.*;

/** Ground-launched special attack. Entity travel retains ordinary gravity and block collision. */
public final class HumanoidArmedSweep {
    public static final int COOLDOWN = 400;
    public static final int TAKEOFF = 6;
    private static final int WATERFOWL_COOLDOWN = 600;
    private final EntityDragonBase dragon;
    private final Set<UUID> attempted = new HashSet<>();
    private TailSweepState timeline;
    private LivingEntity target;
    private long readyAt, waterfowlReadyAt, combatSince = -1, lastEnemyAt = -1, nextCheck, nextWaterfowlCheck;
    private boolean openingUsed, jumped, landed, swung, weaponUsed, fireAxeUsed;
    private LivingSealCombat.Attack sealAttack;
    private ItemStack waterfowlWeapon = ItemStack.EMPTY;
    private ItemStack waterfowlDamageWeapon = ItemStack.EMPTY;
    private WaterfowlLeap waterfowlLeap;
    private Vec3 takeoffOrigin;
    private double moved;
    private int previous = -1;
    private float yaw, damage;
    private TailSweepGeometry.Frame previousImpact;

    public HumanoidArmedSweep(EntityDragonBase dragon) { this.dragon = dragon; }
    public boolean active() { return timeline != null; }
    boolean waterfowlAttack() { return active() && timeline.waterfowl(); }
    public int cooldown() { return (int)Math.max(0, Math.min(COOLDOWN, readyAt - dragon.level().getGameTime())); }
    public void loadCooldown(int ticks) { cancel(); readyAt = dragon.level().getGameTime() + Mth.clamp(ticks, 0, COOLDOWN); }
    int waterfowlCooldown() {
        return (int)Mth.clamp(waterfowlReadyAt - dragon.level().getGameTime(), 0, WATERFOWL_COOLDOWN);
    }
    void loadWaterfowlCooldown(int ticks) {
        waterfowlReadyAt = dragon.level().getGameTime() + Mth.clamp(ticks, 0, WATERFOWL_COOLDOWN);
    }

    public void observe(LivingEntity enemy) {
        long now = dragon.level().getGameTime();
        if (HumanoidTailSweep.canAct(dragon) && enemy != null && HumanoidTargetGoal.isEnemy(dragon, enemy) && GuardEscort.reachableTarget(dragon, enemy)) {
            if (lastEnemyAt < 0 || now < lastEnemyAt || now - lastEnemyAt >= 100) { combatSince = now; openingUsed = false; }
            lastEnemyAt = now;
        }
    }

    public boolean tryStart(LivingEntity enemy) {
        long now = dragon.level().getGameTime();
        ItemStack weapon = DragonHands.availableMainHand(dragon);
        if (active() || now < readyAt || now < nextCheck || !(dragon.level() instanceof ServerLevel level)
                || !HumanoidTailSweep.canAct(dragon) || !canUseArmedSweep(weapon) || !dragon.onGround()
                || HumanoidRoar.isRoaring(dragon)
                || enemy == null || !HumanoidTargetGoal.isEnemy(dragon, enemy) || !GuardEscort.reachableTarget(dragon, enemy)
                || !dragon.hasLineOfSight(enemy) || dragon.distanceTo(enemy) > ArmedTailGeometry.reach(dragon) + 1.5) return false;
        nextCheck = now + 10;
        boolean opening = !openingUsed && combatSince >= 0 && now - combatSince <= 60;
        if (!opening) {
            int enemies = 0;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, dragon.getBoundingBox().inflate(6),
                    e -> HumanoidTargetGoal.isEnemy(dragon, e))) {
                if (dragon.distanceToSqr(e) <= 36 && GuardEscort.reachableTarget(dragon, e) && dragon.hasLineOfSight(e) && ++enemies == 3) break;
            }
            if (enemies < 3) return false;
        }
        Vec3 toward = horizontal(enemy.position().subtract(dragon.position()));
        Vec3 move = toward.normalize().scale(Math.min(2.4, Math.max(0, toward.length() - 1.8)));
        if (!ArmedTailGeometry.available(dragon) || !safeCorridor(move)) return false;
        readyAt = now + COOLDOWN;
        openingUsed = true;
        begin(enemy, 5);
        return true;
    }

    private boolean canUseArmedSweep(ItemStack weapon) {
        return !weapon.isEmpty() && (!(dragon instanceof EntityLightningDragon) || !SpecialWeapons.isKatana(weapon))
                && (dragon.getDragonStage() >= 4 || SpecialWeapons.wingGuard(dragon));
    }

    boolean canApproachWaterfowl(LivingEntity enemy) {
        long now = dragon.level().getGameTime();
        if (enemy == null || enemy != dragon.getTarget() || active() || now < waterfowlReadyAt || now < nextWaterfowlCheck
                || dragon.getDragonStage() < 4 || !dragon.onGround()
                || !HumanoidTailSweep.canAct(dragon) || dragon.isLeashed() || dragon.isVehicle() || HumanoidRoar.isRoaring(dragon)
                || !SpecialWeapons.wingGuard(dragon) || !SpecialWeapons.isKatana(DragonHands.availableMainHand(dragon))) return false;
        Vec3 toward = enemy.position().subtract(dragon.position());
        double distance = toward.horizontalDistance();
        return distance <= WaterfowlLeap.MAX_DISTANCE && Math.abs(toward.y) <= 1.0
                && HumanoidTargetGoal.isEnemy(dragon, enemy) && GuardEscort.reachableTarget(dragon, enemy)
                && dragon.hasLineOfSight(enemy) && !GuardEscort.hasChain(dragon) && ArmedTailGeometry.available(dragon, true);
    }

    boolean tryWaterfowl(LivingEntity enemy) {
        if (!canApproachWaterfowl(enemy)) return false;
        Vec3 toward = horizontal(enemy.position().subtract(dragon.position()));
        if (toward.lengthSqr() > WaterfowlLeap.STANDOFF * WaterfowlLeap.STANDOFF) {
            Vec3 heading = toward.normalize();
            if (dragon.getNavigation().isDone() || dragon.getDeltaMovement().dot(heading) <= .01) return false;
            var node = dragon.getNavigation().getPath().getNextNodePos();
            if (Vec3.atBottomCenterOf(node).subtract(dragon.position()).dot(heading) <= 0) return false;
        }
        long now = dragon.level().getGameTime();
        nextWaterfowlCheck = now + 10;
        WaterfowlLeap leap = WaterfowlLeap.toward(dragon, enemy);
        if (leap == null || !leap.clear(dragon)) return false;
        waterfowlLeap = leap;
        waterfowlWeapon = DragonHands.availableMainHand(dragon);
        waterfowlDamageWeapon = waterfowlWeapon.copy();
        waterfowlReadyAt = now + WATERFOWL_COOLDOWN;
        begin(enemy, TailSweepState.waterfowlLeapMotion(leap.flightTicks()));
        return true;
    }

    private void begin(LivingEntity enemy, int motion) {
        yaw = face(dragon, enemy);
        timeline = TailSweepSync.begin(dragon, yaw, motion);
        target = enemy;
        takeoffOrigin = dragon.position();
        jumped = landed = swung = weaponUsed = fireAxeUsed = false;
        moved = 0;
        previous = -1;
        previousImpact = null;
        damage = (float)dragon.getAttributeValue(Attributes.ATTACK_DAMAGE) * (timeline.waterfowl() ? 2.5F : 2F);
        attempted.clear();
        HumanoidCombat.stopBreath(dragon);
        dragon.setDeltaMovement(0, dragon.getDeltaMovement().y, 0);
        hold(dragon, yaw);
    }

    public boolean tick() {
        if (!active()) return false;
        long age = dragon.level().getGameTime() - timeline.startedAt();
        ItemStack weapon = DragonHands.availableMainHand(dragon);
        if (!HumanoidTailSweep.canAct(dragon) || !TailSweepSync.isBusy(dragon) || age < previous
                || timeline.waterfowl() && (dragon.getDragonStage() < 4 || !SpecialWeapons.wingGuard(dragon)
                    || dragon.isLeashed() || dragon.isVehicle() || !weaponUsed && weapon != waterfowlWeapon
                    || !jumped && (dragon.getTarget() != target || !validTarget()))
                || !timeline.waterfowl() && !weaponUsed && !canUseArmedSweep(weapon)) { cancel(); return false; }
        int elapsed = (int)age;
        boolean waterfowl = timeline.waterfowl();
        int takeoff = waterfowl ? timeline.waterfowlTakeoffTick() : TAKEOFF;
        if (elapsed == previous) return true;
        // An unloaded/skipped attack never launches late or replays missed damage.
        if (elapsed >= takeoff && !jumped && elapsed <= takeoff + 1) {
            if (dragon.onGround() && (waterfowl ? waterfowlLeap.clear(dragon) : safeCorridor(Vec3.ZERO, 1.6, 1))) {
                jumped = true;
                takeoffOrigin = dragon.position();
                dragon.setOnGround(false);
                dragon.setDeltaMovement(waterfowl ? waterfowlLeap.velocity() : new Vec3(0, .36, 0));
                dragon.hasImpulse = true;
            } else { cancel(); return false; }
        }
        if (jumped) {
            if (elapsed > takeoff + 1 && dragon.onGround()) landed = true;
            if (waterfowl) {
                if (dragon.getTarget() == target && target.isAlive()) yaw = face(dragon, target);
                dragon.resetFallDistance();
            } else if (!landed && elapsed < timeline.hitEnd()) {
                if (validTarget()) yaw = face(dragon, target);
                steer(elapsed);
            } else dragon.setDeltaMovement(0, dragon.getDeltaMovement().y, 0);
        }
        hold(dragon, yaw);
        if (!swung && (!waterfowl || landed) && elapsed >= timeline.swingTick() && elapsed <= timeline.hitEnd()) {
            sealAttack = LivingSealCombat.beginAttack(dragon);
            dragon.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.6F, .7F);
            swung = true;
        }
        if (jumped && (!waterfowl || landed) && elapsed >= timeline.hitStart() && elapsed <= timeline.hitEnd()
                && dragon.level() instanceof ServerLevel level) {
            var frames = ArmedTailGeometry.frames(dragon, yaw, timeline.waterfowl());
            int from = timeline.hitFrameAt(elapsed - 1), to = timeline.hitFrameAt(elapsed);
            List<TailSweepGeometry.Frame> interval = new ArrayList<>();
            interval.add(previousImpact == null ? frames.get(from) : previousImpact);
            if (timeline.waterfowl() && previousImpact != null && from == to) interval.add(frames.get(to));
            for (int i = from + 1; i <= to; i++) interval.add(frames.get(i));
            previousImpact = frames.get(to);
            HumanoidTailSweep.wind(level, interval, 0, interval.size() - 1);
            FrostyTailParticles.humanoid(level, dragon, interval, 0, interval.size() - 1);
            hit(level, interval, 0, interval.size() - 1);
        }
        previous = elapsed;
        return true;
    }

    private boolean validTarget() {
        return target != null && target.level() == dragon.level() && dragon.hasLineOfSight(target)
                && HumanoidTargetGoal.isEnemy(dragon, target) && GuardEscort.reachableTarget(dragon, target);
    }

    private void steer(int elapsed) {
        Vec3 velocity = dragon.getDeltaMovement();
        // A small, bounded wing lift lengthens the real arc to the authored landing
        // compression (~tick 22), without a no-gravity flag or position teleport.
        double lift = elapsed > TAKEOFF && elapsed < 23 && dragon.getY() - takeoffOrigin.y < 1.55 ? .035 : 0;
        Vec3 toward = validTarget() ? horizontal(target.position().subtract(dragon.position())) : Vec3.ZERO;
        double step = Math.min(.16, Math.min(Math.max(0, 2.4 - moved), Math.max(0, toward.length() - 1.8)));
        Vec3 delta = toward.normalize().scale(step);
        // Each proposed step must remain above supported ground and within the takeoff envelope.
        boolean safe = step > 0 && horizontal(dragon.position().add(delta).subtract(takeoffOrigin)).lengthSqr() <= 2.4 * 2.4
                && supported(dragon, dragon.position().add(delta), takeoffOrigin.y)
                && DragonForms.containedInLoadedWorld(dragon, dragon.getBoundingBox().expandTowards(delta))
                && dragon.level().noCollision(dragon, dragon.getBoundingBox().expandTowards(delta));
        if (safe) moved += step;
        else delta = Vec3.ZERO;
        dragon.setDeltaMovement(delta.x, velocity.y + lift, delta.z);
        dragon.hasImpulse = true;
    }

    private boolean safeCorridor(Vec3 move) {
        return safeCorridor(move, 1.6, 4);
    }

    private boolean safeCorridor(Vec3 move, double height, int steps) {
        for (int i = 0; i <= steps; i++) {
            Vec3 delta = move.scale((double)i / steps), point = dragon.position().add(delta);
            AABB box = dragon.getBoundingBox().move(delta).expandTowards(0, height, 0).deflate(.01);
            if (!clear(dragon, box) || !supported(dragon, point, dragon.getY())) return false;
        }
        return true;
    }

    static boolean clear(EntityDragonBase dragon, AABB box) {
        return DragonForms.containedInLoadedWorld(dragon, box) && dragon.level().noCollision(dragon, box);
    }

    static boolean supported(EntityDragonBase dragon, Vec3 point, double groundY) {
        BlockPos below = BlockPos.containing(point.x, groundY - .1, point.z);
        if (!dragon.level().hasChunkAt(below)) return false;
        var state = dragon.level().getBlockState(below);
        return state.getFluidState().isEmpty() && state.isFaceSturdy(dragon.level(), below, net.minecraft.core.Direction.UP)
                && !state.is(net.minecraft.tags.BlockTags.FIRE) && !state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK);
    }

    static float face(EntityDragonBase dragon, LivingEntity e) {
        Vec3 delta = e.position().subtract(dragon.position());
        return delta.horizontalDistanceSqr() < 1E-6 ? dragon.getYRot() : (float)Math.toDegrees(Mth.atan2(delta.z, delta.x)) - 90;
    }
    private static Vec3 horizontal(Vec3 v) { return new Vec3(v.x, 0, v.z); }

    static void hold(EntityDragonBase dragon, float yaw) {
        dragon.getNavigation().stop(); dragon.setSpeed(0); dragon.xxa = dragon.zza = 0; dragon.setJumping(false);
        dragon.setYRot(yaw); dragon.yBodyRot = yaw; dragon.yHeadRot = yaw;
        dragon.getLookControl().setLookAt(dragon.getX() - Mth.sin(yaw * Mth.DEG_TO_RAD), dragon.getEyeY(),
                dragon.getZ() + Mth.cos(yaw * Mth.DEG_TO_RAD), 30, 30);
        DragonForms.state(dragon).dragonmaid$setAction(HumanoidTailSweep.ACTION);
    }

    private void hit(ServerLevel level, List<TailSweepGeometry.Frame> frames, int from, int to) {
        var weapon = DragonHands.availableMainHand(dragon);
        boolean waterfowl = timeline.waterfowl();
        var damageWeapon = waterfowl ? waterfowlDamageWeapon : weapon;
        boolean fireAxe = weaponUsed ? fireAxeUsed : SpecialWeapons.fireAxe(dragon, damageWeapon);
        LivingEntity weaponTarget = null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
                HumanoidTailSweep.bounds(frames.subList(from, to + 1)), e -> HumanoidTargetGoal.isEnemy(dragon, e))) {
            if (attempted.contains(e.getUUID()) || !GuardEscort.reachableTarget(dragon, e) || !dragon.hasLineOfSight(e)) continue;
            Vec3 point = HumanoidTailSweep.contact(level, dragon, e, frames, from, to);
            if (point == null) continue;
            attempted.add(e.getUUID());
            float hitDamage = damage;
            if (waterfowl) {
                float enchantment = EnchantmentHelper.getDamageBonus(damageWeapon, e.getMobType());
                if (Float.isFinite(enchantment)) hitDamage += enchantment;
                hitDamage *= KatanaCharge.lightArmorMultiplier(e.getArmorValue());
            }
            hitDamage += CompanionBladeItem.undeadBonus(damageWeapon, e);
            if (fireAxe) hitDamage *= SpecialWeapons.fireAxeDamageMultiplier(e.getMaxHealth());
            float amount = hitDamage;
            if (!LivingSealCombat.hit(dragon, sealAttack, () -> DragonCombatAccessories.humanoidTail(
                    dragon, e, level.damageSources().mobAttack(dragon), amount, e == target, true,
                    waterfowl ? TailSweepKnockback.WATERFOWL : TailSweepKnockback.ARMED))) continue;
            if (!weaponUsed && (weaponTarget == null || e == target)) weaponTarget = e;
            level.sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 10, .15, .15, .15, .15);
            level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.NEUTRAL, 1.1F, .75F);
        }
        if (weaponTarget != null) {
            // Use the locked target if it was hit on this frame, even if the sweep found a bystander first.
            weaponUsed = true;
            fireAxeUsed = fireAxe; // Later frames keep the same bonus if this hit breaks the axe.
            HumanoidCombat.applyWeaponHit(dragon, weapon, weaponTarget);
        }
    }

    public void cancel() {
        if (!active()) return;
        TailSweepSync.cancel(dragon);
        timeline = null; target = null; previousImpact = null; attempted.clear();
        sealAttack = null;
        waterfowlWeapon = ItemStack.EMPTY;
        waterfowlDamageWeapon = ItemStack.EMPTY;
        waterfowlLeap = null;
        if (DragonForms.state(dragon).dragonmaid$getAction() == HumanoidTailSweep.ACTION)
            DragonForms.state(dragon).dragonmaid$setAction(0);
    }
}
