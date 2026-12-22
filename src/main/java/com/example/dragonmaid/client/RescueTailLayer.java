package com.example.dragonmaid.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtils;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** The apparition is attached to the animated tail root, never to a GUI preview or the world origin. */
final class RescueTailLayer {
    private record Segment(float[] delta, float[] fade, float[] vertices, float[][] rotation) {}
    private record Mesh(float[][] scale, Segment[] parts) {}
    private enum Assets {
        // Keep the original ice texture paths compatible with existing resource packs.
        ICE(""), FIRE("fire/"), LIGHTNING("lightning/");

        final Mesh mesh;
        final RenderType[] layers = new RenderType[3];

        Assets(String folder) {
            String path = "textures/entity/" + folder + "rescue_tail";
            mesh = load(path);
            for (int i = 0; i < layers.length; i++)
                layers[i] = RenderType.entityTranslucent(new ResourceLocation("dragonmaid", path + "_" + i + ".png"));
        }
        private static Mesh load(String path) {
            try (var reader = new InputStreamReader(RescueTailLayer.class.getResourceAsStream(
                    "/assets/dragonmaid/" + path + ".json"), StandardCharsets.UTF_8)) {
                return new Gson().fromJson(reader, Mesh.class);
            } catch (Exception ex) {
                com.mojang.logging.LogUtils.getLogger().error("Unable to load rescue tail {}", path, ex);
                return null;
            }
        }
    }

    private final PoseStack anchor = new PoseStack();
    private final Quaternionf rotation = new Quaternionf();
    private Assets assets;
    private float time;
    void clear() { assets = null; }

    void capture(PoseStack pose, GeoBone bone, EntityDragonBase dragon, float partial) {
        if (dragon == null || dragon.isInvisible()) return;
        var frame = ClientTailSweepAnimations.frame(dragon, partial);
        if (frame == null || !frame.motion().rescue() || frame.weight() < 1
                || frame.tick() < 10 || frame.tick() >= 29) return;
        assets = dragon instanceof EntityFireDragon ? Assets.FIRE
                : dragon instanceof EntityLightningDragon ? Assets.LIGHTNING : Assets.ICE;
        time = (float)frame.tick();
        anchor.last().pose().set(pose.last().pose());
        anchor.last().normal().set(pose.last().normal());
        RenderUtils.prepMatrixForBone(anchor, bone);
        RenderUtils.translateToPivotPoint(anchor, bone);
        // The authored silhouette cancels the real tail's stretch before scaling up.
        anchor.scale(1 / bone.getScaleX(), 1 / bone.getScaleY(), 1 / bone.getScaleZ());
    }

    private float sample(float[][] track, int axis) {
        int i = 1;
        while (i < track.length && track[i][0] < time) i++;
        if (i == track.length) return track[i - 1][axis];
        float[] a = track[i - 1], b = track[i];
        float t = Math.max(0, (time - a[0]) / (b[0] - a[0]));
        return a[axis] + (b[axis] - a[axis]) * t;
    }

    void draw(MultiBufferSource buffers, float alpha) {
        if (assets == null || assets.mesh == null) return;
        float scale = sample(assets.mesh.scale, 1);
        anchor.scale(scale, scale, scale);
        final float rad = (float)(Math.PI / 180);
        for (Segment part : assets.mesh.parts) {
            anchor.translate(part.delta[0], part.delta[1], part.delta[2]);
            anchor.mulPose(rotation.rotationZYX(sample(part.rotation, 3) * rad,
                    sample(part.rotation, 2) * rad, sample(part.rotation, 1) * rad));
            if (time < part.fade[0] || time >= part.fade[3]) continue;
            int phase = time < part.fade[1] ? 0 : time < part.fade[2] ? 1 : 2;
            var out = buffers.getBuffer(assets.layers[phase]);
            var pose = anchor.last();
            float[] v = part.vertices;
            for (int i = 0; i < v.length; i += 5) {
                out.vertex(pose.pose(), v[i], v[i+1], v[i+2]).color(1F, 1F, 1F, alpha)
                        .uv(v[i+3], v[i+4]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                        .normal(pose.normal(), 0, 1, 0).endVertex();
            }
        }
    }
}
