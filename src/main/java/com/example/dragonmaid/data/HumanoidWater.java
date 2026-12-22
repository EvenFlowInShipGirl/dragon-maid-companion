package com.example.dragonmaid.data;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.example.dragonmaid.movement.HumanoidMoveControl;
import com.example.dragonmaid.movement.WaterMotion;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Uses the existing movement step, cached fluid depth and bounded navigation queries. */
public final class HumanoidWater {
    private HumanoidWater() {}
    public static boolean active(EntityDragonBase dragon) {
        return dragon.isInWater() && !dragon.isPassenger() && !dragon.isSleeping() && !dragon.isModelDead();
    }
    public static boolean submerged(EntityDragonBase dragon) {
        return active(dragon) && dragon.isEyeInFluid(FluidTags.WATER);
    }

    public static boolean canDive(EntityDragonBase dragon) { return dragon instanceof EntityIceDragon; }

    /** Match the renderer's horizontal swimming pose without requiring client-only bones.
     * Standing on the bottom and surface floating keep the usual eye position. */
    public static Vec3 breathOrigin(EntityDragonBase dragon) {
        if (!DragonForms.isHumanoid(dragon) || !canDive(dragon) || !submerged(dragon) || dragon.onGround())
            return dragon.getEyePosition();
        double scale = DragonForms.modelScale(dragon);
        double bodyYaw = Math.toRadians(dragon.yBodyRot);
        double headYaw = Math.toRadians(dragon.getYHeadRot());
        double pitch = Math.toRadians(Math.max(-90, Math.min(90, dragon.getXRot())));
        Vec3 anchor = dragon.position().add(0, .30 * scale, 0);
        Vec3 body = new Vec3(-Math.sin(bodyYaw), 0, Math.cos(bodyYaw));
        Vec3 face = new Vec3(-Math.sin(headYaw), 0, Math.cos(headYaw));
        Vec3 candidate = anchor.add(body.scale(1.15 * scale * Math.cos(pitch)))
                .add(face.scale(.25 * scale * Math.cos(pitch))).add(0, -1.15 * scale * Math.sin(pitch), 0);
        var hit = dragon.level().clip(new ClipContext(anchor, candidate, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, dragon));
        // Never move the origin to the far side of a wall or into the obstructing block.
        if (hit.getType() == HitResult.Type.BLOCK) {
            Vec3 delta = hit.getLocation().subtract(anchor);
            return delta.lengthSqr() < .0001 ? anchor : hit.getLocation().subtract(delta.normalize().scale(.01));
        }
        return candidate;
    }

    /** Called by both the base dragon and the ice dragon's overriding travel method. */
    public static boolean travel(EntityDragonBase dragon, Vec3 movement) {
        HumanoidMoveControl control = dragon.getMoveControl() instanceof HumanoidMoveControl human ? human : null;
        boolean inWater = active(dragon);
        if (!inWater && (control == null || control.remainingShoreExit() == null)) return false;
        if (dragon.isControlledByLocalInstance()) {
            boolean steering = control != null && control.steering();
            double error = WaterMotion.surfaceError(dragon.getFluidHeight(FluidTags.WATER), dragon.getEyeHeight());
            boolean shore = false;
            boolean surface = true;
            if (steering) {
                Vec3 exit = inWater ? nearbyExit(dragon, control) : control.remainingShoreExit();
                BlockPos feet = BlockPos.containing(control.getWantedX(), control.getWantedY(), control.getWantedZ());
                BlockPos eyes = BlockPos.containing(control.getWantedX(), control.getWantedY() + dragon.getEyeHeight(), control.getWantedZ());
                if (exit != null) {
                    // Preserve lift for the short gap between leaving the fluid and reaching its bank.
                    if (inWater) control.rememberShoreExit(exit);
                    shore = true;
                    surface = false;
                    error = exit.y + 0.1 - dragon.getY();
                } else if (dragon.level().hasChunkAt(feet)) {
                    if (canDive(dragon) && dragon.level().getFluidState(eyes).is(FluidTags.WATER)) {
                        error = control.getWantedY() - dragon.getY();
                        surface = false;
                    } else {
                        error = WaterMotion.surfaceError(dragon.getFluidHeight(FluidTags.WATER), dragon.getEyeHeight());
                    }
                }
            }
            if (surface) error += WaterMotion.surfaceBob(dragon.tickCount, dragon.getId());
            if (steering) dragon.moveRelative(dragon.getSpeed() * 0.2F, new Vec3(movement.x, 0, movement.z));
            Vec3 velocity = dragon.getDeltaMovement();
            dragon.setDeltaMovement(velocity.x, WaterMotion.verticalSpeed(velocity.y, error, shore), velocity.z);
            dragon.move(MoverType.SELF, dragon.getDeltaMovement());
            dragon.setDeltaMovement(dragon.getDeltaMovement().multiply(0.8, 1, 0.8));
            dragon.fallDistance = 0;
        }
        dragon.calculateEntityAnimation(false);
        return true;
    }

    /** Inspect only the existing route, including the dry node just beyond a water node. */
    private static Vec3 nearbyExit(EntityDragonBase dragon, HumanoidMoveControl control) {
        Vec3 wanted = new Vec3(control.getWantedX(), control.getWantedY(), control.getWantedZ());
        if (safeExit(dragon, wanted)) return wanted;
        var path = dragon.getNavigation().getPath();
        if (path == null) return null;
        int end = Math.min(path.getNodeCount(), path.getNextNodeIndex() + 4);
        for (int i = path.getNextNodeIndex(); i < end; i++) {
            Vec3 candidate = path.getEntityPosAtNode(dragon, i);
            if (safeExit(dragon, candidate)) return candidate;
        }
        return null;
    }

    private static boolean safeExit(EntityDragonBase dragon, Vec3 destination) {
        double dx = destination.x - dragon.getX(), dz = destination.z - dragon.getZ();
        double waterline = dragon.getY() + dragon.getFluidHeight(FluidTags.WATER);
        if (dx * dx + dz * dz > 3.5 * 3.5 || destination.y <= dragon.getY()
                || destination.y > waterline + 1.25) return false;
        BlockPos feet = BlockPos.containing(destination);
        if (!dragon.level().hasChunkAt(feet) || dragon.level().getFluidState(feet).is(FluidTags.WATER)
                || dragon.level().getBlockState(feet.below()).getCollisionShape(dragon.level(), feet.below()).isEmpty())
            return false;
        return dragon.level().noCollision(dragon, dragon.getBoundingBox()
                .move(destination.subtract(dragon.position())).deflate(0.001));
    }

    /** Replaces the existing occasional wander choice, not a per-tick water search. */
    public static Vec3 wander(EntityDragonBase dragon) {
        if (!canDive(dragon) || !active(dragon)) return null;
        for (int attempt = 0; attempt < 10; attempt++) {
            BlockPos feet = dragon.blockPosition().offset(dragon.getRandom().nextInt(13) - 6,
                    dragon.getRandom().nextInt(7) - 3, dragon.getRandom().nextInt(13) - 6);
            Vec3 destination = Vec3.atBottomCenterOf(feet);
            BlockPos head = BlockPos.containing(destination.add(0, dragon.getBbHeight(), 0));
            if (!dragon.level().hasChunkAt(feet) || !dragon.level().getFluidState(feet).is(FluidTags.WATER)
                    || !dragon.level().getFluidState(head).is(FluidTags.WATER)) continue;
            if (dragon.level().noCollision(dragon, dragon.getBoundingBox().move(destination.subtract(dragon.position()))))
                return destination;
        }
        return null;
    }
}
