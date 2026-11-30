package com.example.dragonmaid.compat;

import com.example.dragonmaid.combat.HumanoidCombat;
import com.example.dragonmaid.combat.HumanoidTargetGoal;
import com.example.dragonmaid.combat.GuardEscort;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.block.IafBlockRegistry;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.tile.TileEntityDragonforge;
import com.github.alexthe666.iceandfire.entity.tile.TileEntityDragonforgeInput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Supplies power directly through the original forge API, never through destructive dragon breath. */
public final class HumanoidForge {
    public static final double RANGE = 8.0;
    // A following companion can work nearby, but must leave the forge to follow
    // promptly when its owner moves away rather than becoming stuck at work.
    public static final double ESCORT_WORK_DISTANCE = 8.0;
    private static final int SEARCH_RADIUS = (int) Math.ceil(RANGE);
    public static final int ACTION = 4;
    private HumanoidForge() {}

    public static boolean eligible(EntityDragonBase dragon) {
        return DragonForms.isHumanoid(dragon) && dragon.isTame() && dragon.getDragonStage() >= 3
                && !HumanoidFlight.airborne(dragon)
                && !DragonForms.state(dragon).dragonmaid$isReturningToRest()
                && dragon.isAlive() && !dragon.isModelDead() && !dragon.isSleeping() && !dragon.isNoAi()
                && !dragon.isPassenger() && !dragon.isVehicle() && commandAllowsWork(dragon)
                && (dragon.getTarget() == null || !HumanoidTargetGoal.isEnemy(dragon, dragon.getTarget()));
    }

    private static boolean commandAllowsWork(EntityDragonBase dragon) {
        int command = dragon.getCommand();
        if (command == 0 || command == 1) return true;
        if (command != 2) return false;
        LivingEntity owner = GuardEscort.owner(dragon);
        return owner != null && dragon.distanceToSqr(owner) <= ESCORT_WORK_DISTANCE * ESCORT_WORK_DISTANCE;
    }

    /** Range is measured from the humanoid mouth/eyes to the center of the forge input. */
    public static TileEntityDragonforge readyCore(EntityDragonBase dragon, BlockPos input) {
        if (input == null || !eligible(dragon) || !dragon.level().hasChunkAt(input)) return null;
        var level = dragon.level();
        if (!(level.getBlockEntity(input) instanceof TileEntityDragonforgeInput)) return null;
        var block = level.getBlockState(input).getBlock();
        int type = block == IafBlockRegistry.DRAGONFORGE_FIRE_INPUT.get() ? 0
                : block == IafBlockRegistry.DRAGONFORGE_ICE_INPUT.get() ? 1
                : block == IafBlockRegistry.DRAGONFORGE_LIGHTNING_INPUT.get() ? 2 : -1;
        if (type != dragon.dragonType.getIntFromType()) return null;
        Vec3 target = Vec3.atCenterOf(input), mouth = com.example.dragonmaid.data.HumanoidWater.breathOrigin(dragon);
        if (mouth.distanceToSqr(target) > RANGE * RANGE) return null;
        var hit = level.clip(new ClipContext(mouth, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, dragon));
        if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(input)) return null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos corePos = input.relative(side);
            if (level.hasChunkAt(corePos) && level.getBlockEntity(corePos) instanceof TileEntityDragonforge core
                    && core.fireType == type && core.assembled() && core.canSmelt()) return core;
        }
        return null;
    }

    public static boolean isWorking(EntityDragonBase dragon) {
        return DragonForms.state(dragon).dragonmaid$getAction() == ACTION && readyCore(dragon, dragon.burningTarget) != null;
    }

    public static boolean tryWork(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return false;
        var core = readyCore(dragon, dragon.burningTarget);
        if (core == null) {
            dragon.burningTarget = null;
            // Scan only once per second, then validate the selected input every tick.
            if (eligible(dragon) && dragon.tickCount % 20 == 0) {
                Vec3 eye = com.example.dragonmaid.data.HumanoidWater.breathOrigin(dragon);
                BlockPos center = BlockPos.containing(eye);
                double nearest = Double.MAX_VALUE;
                for (BlockPos pos : BlockPos.betweenClosed(center.offset(-SEARCH_RADIUS, -SEARCH_RADIUS, -SEARCH_RADIUS),
                        center.offset(SEARCH_RADIUS, SEARCH_RADIUS, SEARCH_RADIUS))) {
                    double distance = eye.distanceToSqr(Vec3.atCenterOf(pos));
                    if (distance > RANGE * RANGE || distance >= nearest) continue;
                    if (!dragon.level().hasChunkAt(pos)) continue;
                    var block = dragon.level().getBlockState(pos).getBlock();
                    if (block != IafBlockRegistry.DRAGONFORGE_FIRE_INPUT.get()
                            && block != IafBlockRegistry.DRAGONFORGE_ICE_INPUT.get()
                            && block != IafBlockRegistry.DRAGONFORGE_LIGHTNING_INPUT.get()) continue;
                    var candidate = readyCore(dragon, pos);
                    if (candidate != null) { core = candidate; dragon.burningTarget = pos.immutable(); nearest = distance; }
                }
            }
        }
        if (core == null) {
            if (DragonForms.state(dragon).dragonmaid$getAction() == ACTION) {
                HumanoidCombat.stopBreath(dragon);
                DragonForms.state(dragon).dragonmaid$setAction(0);
            }
            return false;
        }
        Vec3 target = Vec3.atCenterOf(dragon.burningTarget);
        dragon.getNavigation().stop();
        dragon.getLookControl().setLookAt(target.x, target.y, target.z, 30, 30);
        if (dragon.getCommand() == 1 && dragon.isOrderedToSit()) {
            // IAF marks an ordered sitting dragon immobile, so the normal AI step
            // never advances LookControl. Turn the seated body gradually towards the
            // input and advance its head/pitch once here; standing AI does this itself.
            double dx = target.x - dragon.getX();
            double dz = target.z - dragon.getZ();
            if (dx * dx + dz * dz > 1.0E-8) {
                float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
                float turn = Mth.clamp(Mth.wrapDegrees(yaw - dragon.getYRot()), -10.0F, 10.0F);
                dragon.setYRot(dragon.getYRot() + turn);
                dragon.yBodyRot = dragon.getYRot();
            }
            dragon.getLookControl().tick();
        }
        DragonForms.state(dragon).dragonmaid$setAction(ACTION);
        ForgeCooperation.fuelHuman(core, dragon);
        HumanoidCombat.forgeStream(dragon, target);
        return true;
    }
}
