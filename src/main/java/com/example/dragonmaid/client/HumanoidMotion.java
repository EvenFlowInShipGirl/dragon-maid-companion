package com.example.dragonmaid.client;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidGroundMount;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.Pose;
import java.util.Map;
import java.util.WeakHashMap;

/** Client-only state. Values do not retain their entity keys or worlds. */
final class HumanoidMotion {
    private static final Map<EntityDragonBase, LocomotionMotion> MOTION = new WeakHashMap<>();
    private HumanoidMotion() {}

    static boolean groundMotion(EntityDragonBase dragon) {
        return dragon.onGround() && !dragon.isInWaterOrBubble() && !dragon.isInLava()
                && !dragon.isPassenger() && !DragonForms.isSeated(dragon)
                && !dragon.isSleeping() && !dragon.isModelDead() && dragon.getPose() != Pose.CROUCHING;
    }

    static void endTick(net.minecraft.world.level.Level level) {
        // Update after movement and body yaw have settled, only for entities already rendered.
        // This iterates our small state cache, not every entity in the world.
        for (var iterator = MOTION.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            var dragon = entry.getKey();
            if (dragon.isRemoved() || dragon.level() != level || !DragonForms.isHumanoid(dragon)) {
                iterator.remove();
                continue;
            }
            update(dragon, entry.getValue());
        }
    }

    static LocomotionMotion get(EntityDragonBase dragon) {
        var motion = MOTION.computeIfAbsent(dragon, ignored -> new LocomotionMotion());
        update(dragon, motion);
        return motion;
    }

    private static void update(EntityDragonBase dragon, LocomotionMotion motion) {
        boolean tailSweep = ClientTailSweepAnimations.ownsPose(dragon);
        boolean flying = HumanoidFlight.airborne(dragon);
        boolean ground = !flying && groundMotion(dragon);
        boolean canFall = !flying && !tailSweep && !dragon.isPassenger() && !HumanoidGroundMount.active(dragon)
                && !dragon.isSleeping() && !dragon.isModelDead() && !HumanoidLife.isInjured(dragon)
                && !dragon.isInWaterOrBubble() && !dragon.isInLava() && !dragon.onClimbable()
                && !dragon.isNoGravity() && !dragon.isFlying() && !dragon.isHovering();
        motion.update(dragon.tickCount, dragon.getX(), dragon.getZ(), dragon.yBodyRot,
                DragonForms.modelScale(dragon), !tailSweep && ground,
                !tailSweep && (ground || com.example.dragonmaid.data.HumanoidWater.active(dragon)));
        motion.falling().update(dragon, motion.generation(), canFall);
        if (tailSweep) motion.restartGaitAfterAction();
    }
}
