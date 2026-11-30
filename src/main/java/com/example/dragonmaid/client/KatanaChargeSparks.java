package com.example.dragonmaid.client;

import com.example.dragonmaid.combat.KatanaCharge;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.client.event.RenderHandEvent;

/** Camera-space cues above the scabbard at the start of each stage and at full charge. */
final class KatanaChargeSparks {
    private static final float DURATION = 9;
    // The lightmapped sprite shader keeps the cue color independent of entity face shading.
    private static final RenderType SPARK = RenderType.text(
            new ResourceLocation("minecraft", "textures/particle/glitter_7.png"));

    private KatanaChargeSparks() {}

    static void render(RenderHandEvent event, HumanoidArm mainArm, float chargeAge, int stageTicks) {
        if (chargeAge < 0) return;
        int fullTicks = KatanaCharge.fullTicks(stageTicks);
        boolean full = chargeAge >= fullTicks;
        int stage = KatanaCharge.stage((long) chargeAge, stageTicks);
        float age = chargeAge - (full ? fullTicks : stage * stageTicks);
        if (age < 0 || age >= DURATION) return;
        int color = KatanaCharge.stageColor(stage);
        float side = mainArm == HumanoidArm.LEFT ? 1 : -1;
        var matrix = event.getPoseStack().last();
        var vertices = event.getMultiBufferSource().getBuffer(SPARK);
        float coreDuration = full ? 6 : 4;
        if (age < coreDuration) {
            int alpha = Math.round(255 * (1 - Math.max(0, age - 1) / (coreDuration - 1)));
            spark(vertices, matrix, side * .28F, -.17F, (full ? .075F : .045F) + .008F * age, color, alpha);
        }
        float time = age / DURATION;
        float spread = .035F + .16F * time;
        int alpha = Math.round(245 * (1 - time));
        int count = full ? 8 : 5;
        for (int i = 0; i < count; i++) {
            float angle = i * Mth.TWO_PI / count + .17F;
            float x = side * (.28F + Mth.cos(angle) * spread);
            float y = -.17F + Mth.sin(angle) * spread * .68F + .045F * time;
            spark(vertices, matrix, x, y, (.018F + .006F * (i % 2)) * (1 - .5F * time), color, alpha);
        }
    }

    private static void spark(VertexConsumer vertices, PoseStack.Pose matrix, float x, float y, float size,
                              int color, int alpha) {
        vertex(vertices, matrix, x - size, y - size, 0, 1, color, alpha);
        vertex(vertices, matrix, x + size, y - size, 1, 1, color, alpha);
        vertex(vertices, matrix, x + size, y + size, 1, 0, color, alpha);
        vertex(vertices, matrix, x - size, y + size, 0, 0, color, alpha);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose matrix, float x, float y, int u, int v,
                               int color, int alpha) {
        vertices.vertex(matrix.pose(), x, y, -1.1F).color(color >> 16, color >> 8 & 255, color & 255, alpha).uv(u, v)
                .uv2(LightTexture.FULL_BRIGHT).endVertex();
    }
}
