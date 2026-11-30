package com.example.dragonmaid.block;

import com.example.dragonmaid.recall.RecallContent;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Client-only motion, matching the enchanting table's book yaw and vertical bob. */
public final class RecallAltarBlockEntity extends BlockEntity {
    // Keep the book's bob and ease, with a higher anchor so the entire gem clears the socket.
    private static final float GEM_HOVER_HEIGHT = 1.0F;
    private final AABB renderBounds;
    private int time;
    private float previousYaw;
    private float yaw;
    private float targetYaw;

    public RecallAltarBlockEntity(BlockPos pos, BlockState state) {
        super(RecallContent.ALTAR_ENTITY.get(), pos, state);
        renderBounds = new AABB(pos, pos.offset(1, 1, 1)).expandTowards(0, 0.25, 0);
    }

    @Override public AABB getRenderBoundingBox() { return renderBounds; }

    void animate(Level level) {
        var center = getBlockPos().getCenter();
        var player = level.getNearestPlayer(center.x, center.y, center.z, 3.0, false);
        previousYaw = yaw;
        targetYaw = player == null ? wrapRadians(targetYaw + 0.02F)
                : (float) Mth.atan2(player.getZ() - center.z, player.getX() - center.x);
        yaw = wrapRadians(yaw + wrapRadians(targetYaw - yaw) * 0.4F);
        time++;
    }

    public float gemYaw(float partialTick) {
        return previousYaw + wrapRadians(yaw - previousYaw) * partialTick;
    }

    public float gemHeight(float partialTick) {
        return GEM_HOVER_HEIGHT + Mth.sin((time + partialTick) * 0.1F) * 0.01F;
    }

    private static float wrapRadians(float angle) {
        if (angle >= Mth.PI) return angle - Mth.TWO_PI;
        if (angle < -Mth.PI) return angle + Mth.TWO_PI;
        return angle;
    }
}
