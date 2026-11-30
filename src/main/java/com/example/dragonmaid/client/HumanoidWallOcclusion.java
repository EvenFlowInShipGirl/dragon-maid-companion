package com.example.dragonmaid.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

/** Cull a stationary model only when a continuous plane of opaque cubes covers its padded bounds. */
public final class HumanoidWallOcclusion {
    private static final boolean SHADERS = ModList.get().isLoaded("oculus") || ModList.get().isLoaded("iris");
    private static boolean shadowApiAvailable = SHADERS;

    private HumanoidWallOcclusion() {}

    public static boolean hidden(AABB bounds, double x, double y, double z) {
        var minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        var camera = minecraft.gameRenderer.getMainCamera();
        var eye = camera.getPosition();
        if (level == null || !camera.isInitialized() || camera.getEntity() == null
                || eye.distanceToSqr(x, y, z) > 1e-6 || bounds.contains(eye) || inShadowPass()) return false;
        var center = bounds.getCenter();
        double distance = eye.distanceToSqr(center);
        if (distance < 36 || distance > 48 * 48) return false;
        var hit = level.clip(new ClipContext(eye, center, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, camera.getEntity()));
        if (hit.getType() != HitResult.Type.BLOCK || hit.isInside()) return false;

        // At the middle of this block slice, every ray into the bounds must cross a full cube.
        var pos = hit.getBlockPos();
        Axis axis = hit.getDirection().getAxis();
        Axis u = axis == Axis.X ? Axis.Y : Axis.X;
        Axis v = axis == Axis.Z ? Axis.Y : Axis.Z;
        int slice = pos.get(axis);
        double plane = slice + .5;
        double eyeA = eye.get(axis), eyeU = eye.get(u), eyeV = eye.get(v);
        double minA = bounds.min(axis), maxA = bounds.max(axis);
        if (!(eyeA < plane && plane < minA || eyeA > plane && plane > maxA)) return false;
        double t0 = (plane - eyeA) / (minA - eyeA);
        double t1 = (plane - eyeA) / (maxA - eyeA);
        double tMin = Math.min(t0, t1), tMax = Math.max(t0, t1);
        int minU = lower(eyeU, bounds.min(u), tMin, tMax);
        int maxU = upper(eyeU, bounds.max(u), tMin, tMax);
        int minV = lower(eyeV, bounds.min(v), tMin, tMax);
        int maxV = upper(eyeV, bounds.max(v), tMin, tMax);
        if ((maxU - minU + 1L) * (maxV - minV + 1L) > 64) return false;
        var block = new BlockPos.MutableBlockPos();
        for (int col = minU; col <= maxU; col++) {
            for (int row = minV; row <= maxV; row++) {
                block.set(axis == Axis.X ? slice : col, axis == Axis.Y ? slice : axis == Axis.X ? col : row,
                        axis == Axis.Z ? slice : row);
                if (!level.hasChunkAt(block)) return false;
                var state = level.getBlockState(block);
                if (state.getRenderShape() != RenderShape.MODEL || state.hasBlockEntity()
                        || state.getLightBlock(level, block) != level.getMaxLightLevel()
                        || !state.isSolidRender(level, block) || !state.isCollisionShapeFullBlock(level, block)) return false;
            }
        }
        return true;
    }

    private static int lower(double eye, double edge, double tMin, double tMax) {
        return Mth.floor(eye + (edge - eye) * (edge < eye ? tMax : tMin) - 1e-4);
    }

    private static int upper(double eye, double edge, double tMin, double tMax) {
        return Mth.floor(eye + (edge - eye) * (edge < eye ? tMin : tMax) + 1e-4);
    }

    private static boolean inShadowPass() {
        if (!SHADERS) return false;
        if (shadowApiAvailable) {
            try {
                return net.irisshaders.iris.api.v0.IrisApi.getInstance().isRenderingShadowPass();
            } catch (LinkageError | RuntimeException unavailable) {
                shadowApiAvailable = false;
            }
        }
        return true;
    }
}
