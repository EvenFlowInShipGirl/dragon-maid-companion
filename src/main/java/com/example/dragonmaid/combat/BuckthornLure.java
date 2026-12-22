package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.entity.BuckthornBait;
import com.github.alexthe666.citadel.animation.AnimationHandler;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.props.EntityDataProvider;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A temporary server-side target override. The bait has the final say over consumption. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class BuckthornLure extends Goal {
    private static final int BITE_TICK = 15;
    private static final int NO_PROGRESS_TICKS = 12 * 20;
    private static final Map<EntityDragonBase, Chase> CHASES = new WeakHashMap<>();
    private static final Map<EntityDragonBase, Unreachable> UNREACHABLE = new WeakHashMap<>();
    private final EntityDragonBase dragon;

    public BuckthornLure(EntityDragonBase dragon) {
        this.dragon = dragon;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    public static void offer(EntityDragonBase dragon, BuckthornBait bait) {
        if (!eligible(dragon) || !bait.isAlive() || !inRange(dragon, bait)) return;
        Unreachable failed = UNREACHABLE.get(dragon);
        if (failed != null && failed.bait().equals(bait.getUUID()) && failed.position().equals(bait.blockPosition())) return;
        Chase existing = CHASES.get(dragon);
        if (valid(dragon, existing)) return;
        if (existing != null) end(dragon);
        LivingEntity oldTarget = dragon.getTarget();
        Chase chase = new Chase(bait, oldTarget == null ? null : oldTarget.getUUID(), dragon);
        CHASES.put(dragon, chase);
        dragon.setInSittingPose(false);
        dragon.setOrderedToSit(false);
        dragon.lookingForRoostAIFlag = false;
        dragon.burningTarget = null;
        dragon.setBreathingFire(false);
        dragon.setTackling(false);
        dragon.getNavigation().stop();
        dragon.setTarget(bait);
    }

    public static LivingEntity target(EntityDragonBase dragon, LivingEntity requested) {
        if (dragon.level().isClientSide) return requested;
        Chase chase = CHASES.get(dragon);
        if (valid(dragon, chase)) return chase.bait;
        return requested instanceof BuckthornBait ? null : requested;
    }

    public static boolean isChasing(EntityDragonBase dragon) {
        return valid(dragon, CHASES.get(dragon));
    }

    public static boolean approachOverridesAttack(EntityDragonBase dragon, LivingEntity target) {
        if (!(target instanceof BuckthornBait bait)) return false;
        double range = jawOffset(dragon) + jawTolerance(dragon) + 3;
        if (dragon.isFlying() || dragon.isHovering()) range = Math.max(range, 12);
        return dragon.distanceToSqr(bait) <= range * range;
    }

    public static void check(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return;
        Chase chase = CHASES.get(dragon);
        if (chase == null) return;
        if (!valid(dragon, chase) || dragon.getTarget() != chase.bait) {
            end(dragon);
            return;
        }
        if (dragon.tickCount % 20 != 0) return;
        long now = dragon.level().getGameTime();
        BlockPos baitPos = chase.bait.blockPosition();
        double remaining = dragon.position().distanceTo(chase.standingPoint());
        if (!baitPos.equals(chase.lastBaitBlock) || remaining <= chase.bestDistance - .65) {
            chase.lastBaitBlock = baitPos;
            chase.bestDistance = remaining;
            chase.lastProgress = now;
        } else if (now - chase.lastProgress >= NO_PROGRESS_TICKS) {
            UNREACHABLE.put(dragon, new Unreachable(chase.bait.getUUID(), baitPos));
            end(dragon);
        }
    }

    public static void releaseFollowers(BuckthornBait bait) {
        for (EntityDragonBase dragon : new ArrayList<>(CHASES.keySet())) {
            Chase chase = CHASES.get(dragon);
            if (chase != null && chase.bait == bait) end(dragon);
        }
        UNREACHABLE.values().removeIf(failed -> failed.bait().equals(bait.getUUID()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void protectBaitTarget(LivingChangeTargetEvent event) {
        if (event.getEntity().level().isClientSide || !(event.getNewTarget() instanceof BuckthornBait bait)) return;
        if (!(event.getEntity() instanceof EntityDragonBase dragon) || target(dragon, bait) != bait) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void protectBaitEffects(MobEffectEvent event) {
        // L2 Library's forced application bypasses canBeAffected but honors this result.
        if (event.getEntity() instanceof BuckthornBait && event.hasResult()) {
            event.setResult(Event.Result.DENY);
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (event.getEntity() instanceof EntityDragonBase dragon) {
            Chase chase = CHASES.remove(dragon);
            if (chase != null) chase.bait.release(dragon);
            UNREACHABLE.remove(dragon);
        } else if (event.getEntity() instanceof BuckthornBait bait) {
            releaseFollowers(bait);
        }
    }

    @SubscribeEvent
    public static void onServerStop(ServerStoppedEvent event) {
        CHASES.clear();
        UNREACHABLE.clear();
    }

    private static void end(EntityDragonBase dragon) {
        Chase chase = CHASES.remove(dragon);
        if (chase == null) return;
        chase.bait.release(dragon);
        dragon.getNavigation().stop();
        dragon.setBreathingFire(false);
        dragon.setTackling(false);
        dragon.flightManager.setFlightTarget(null);
        if (dragon.getTarget() == chase.bait && dragon.level() instanceof ServerLevel level) {
            LivingEntity previous = chase.previousTarget != null && level.getEntity(chase.previousTarget) instanceof LivingEntity living
                    && dragon.canAttack(living) && living.isAlive() ? living : null;
            dragon.setTarget(previous);
        }
    }

    private static boolean valid(EntityDragonBase dragon, Chase chase) {
        return chase != null && chase.bait.isAlive() && eligible(dragon) && inRange(dragon, chase.bait);
    }

    private static boolean inRange(EntityDragonBase dragon, BuckthornBait bait) {
        return dragon.level() == bait.level() && dragon.distanceToSqr(bait) <= BuckthornBait.RANGE * BuckthornBait.RANGE;
    }

    private static boolean eligible(EntityDragonBase dragon) {
        return WildDragonCombat.isLivingWildDragon(dragon) && !DragonForms.isHumanoid(dragon)
                && !dragon.isNoAi() && !dragon.isVehicle() && !dragon.isPassenger()
                // Ice and Fire beta 5 reports an empty chain list via isChained().
                && EntityDataProvider.getCapability(dragon).map(data -> data.chainData.getChainedTo().isEmpty()).orElse(true);
    }

    @Override public boolean canUse() { return isChasing(dragon); }
    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        Chase chase = CHASES.get(dragon);
        if (!valid(dragon, chase) || dragon.isFlying() || dragon.isHovering()) return;
        BuckthornBait bait = chase.bait;
        double distance = horizontalDistance(dragon.position(), bait.position());
        double reach = jawOffset(dragon);
        if (dragon.onGround() && distance <= reach + jawTolerance(dragon)
                && Math.abs(dragon.getY() - bait.getY()) <= 1.5 && dragon.hasLineOfSight(bait)) {
            faceBait(dragon, bait);
            boolean atJaw = canReachWithJaw(dragon, bait);
            if (atJaw) dragon.getNavigation().stop();
            if (chase.biting) {
                if (dragon.getAnimation() == EntityDragonBase.ANIMATION_EAT && atJaw) {
                    if (dragon.getAnimationTick() >= BITE_TICK) bait.eat(dragon);
                    return;
                }
                cancelBite(chase);
            } else if (atJaw && bait.claim(dragon)) {
                chase.biting = true;
                dragon.setBreathingFire(false);
                dragon.setTackling(false);
                AnimationHandler.INSTANCE.sendAnimationMessage(dragon, EntityDragonBase.ANIMATION_EAT);
                dragon.setAnimationTick(0);
            }
            if (atJaw) return;
        }
        if (chase.biting) cancelBite(chase);
        Vec3 stand = chase.standingPoint();
        if (dragon.onGround() && distance <= reach + 4 && Math.abs(dragon.getY() - stand.y) <= .5
                && dragon.getNavigation().isDone()
                && dragon.level().noCollision(dragon, dragon.getBoundingBox().expandTowards(stand.subtract(dragon.position())))) {
            // IAF's path considers the last node reached before the jaw is close enough.
            dragon.getMoveControl().setWantedPosition(stand.x, stand.y, stand.z, 1);
            return;
        }
        long now = dragon.level().getGameTime();
        if (now >= chase.nextPath) {
            chase.nextPath = now + 12;
            if (!dragon.getNavigation().moveTo(stand.x, stand.y, stand.z, 1.1)) {
                dragon.getNavigation().moveTo(bait, 1.1);
            }
        }
    }

    private void cancelBite(Chase chase) {
        chase.bait.release(dragon);
        chase.biting = false;
        if (dragon.getAnimation() == EntityDragonBase.ANIMATION_EAT) {
            AnimationHandler.INSTANCE.sendAnimationMessage(dragon, EntityDragonBase.NO_ANIMATION);
        }
    }

    public static void approachFlight(EntityDragonBase dragon) {
        Chase chase = CHASES.get(dragon);
        if (!valid(dragon, chase) || !(dragon.isFlying() || dragon.isHovering())) return;
        Vec3 stand = chase.standingPoint();
        BlockPos ground = BlockPos.containing(stand).below();
        var level = dragon.level();
        if (!level.hasChunkAt(ground) || !level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)
                || !level.noCollision(dragon, dragon.getBoundingBox().move(stand.subtract(dragon.position())))) return;
        double above = dragon.getY() - stand.y;
        if (above >= 0 && above <= 2.5 && horizontalDistance(dragon.position(), stand) <= 1.6
                && level.noCollision(dragon, dragon.getBoundingBox().expandTowards(0, -above + .01, 0))) {
            dragon.setFlying(false);
            dragon.setHovering(false);
            dragon.setTackling(false);
            Vec3 velocity = dragon.getDeltaMovement();
            dragon.setDeltaMovement(velocity.x * .2, Math.min(0, velocity.y), velocity.z * .2);
        } else {
            dragon.flightManager.setFlightTarget(stand.add(0, 1.2, 0));
        }
    }

    private static void faceBait(EntityDragonBase dragon, BuckthornBait bait) {
        float yaw = (float) (Mth.atan2(bait.getZ() - dragon.getZ(), bait.getX() - dragon.getX()) * Mth.RAD_TO_DEG) - 90;
        dragon.setYRot(yaw);
        dragon.setYBodyRot(yaw);
        dragon.setYHeadRot(yaw);
    }

    private static boolean canReachWithJaw(EntityDragonBase dragon, BuckthornBait bait) {
        return horizontalDistance(dragon.getHeadPosition(), bait.position()) <= jawTolerance(dragon);
    }

    private static double jawOffset(EntityDragonBase dragon) { return Math.max(.65, dragon.getRenderSize() * .56); }
    private static double jawTolerance(EntityDragonBase dragon) { return Math.max(1.1, .65 + dragon.getBbWidth() * .25); }
    private static double horizontalDistance(Vec3 a, Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); }

    private record Unreachable(UUID bait, BlockPos position) {}

    private static final class Chase {
        final BuckthornBait bait;
        final UUID previousTarget;
        final Vec3 approachOffset;
        BlockPos lastBaitBlock;
        double bestDistance;
        long lastProgress;
        long nextPath;
        boolean biting;

        Chase(BuckthornBait bait, UUID previousTarget, EntityDragonBase dragon) {
            this.bait = bait;
            this.previousTarget = previousTarget;
            Vec3 origin = dragon.position();
            Vec3 side = new Vec3(origin.x - bait.getX(), 0, origin.z - bait.getZ()).normalize();
            if (side.lengthSqr() < .01) side = new Vec3(0, 0, 1);
            approachOffset = side.scale(jawOffset(dragon));
            lastBaitBlock = bait.blockPosition();
            bestDistance = origin.distanceTo(standingPoint());
            lastProgress = dragon.level().getGameTime();
        }

        Vec3 standingPoint() {
            return bait.position().add(approachOffset);
        }
    }
}
