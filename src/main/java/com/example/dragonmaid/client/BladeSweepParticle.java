package com.example.dragonmaid.client;

import com.example.dragonmaid.combat.KatanaCharge;
import com.example.dragonmaid.combat.KatanaSweep;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A short world-space arc, placed at the attack's outer radius. */
final class BladeSweepParticle extends TextureSheetParticle {
    private static final int KATANA_SEGMENTS = 24;
    private final double radius, halfAngle;
    private final KatanaSweep plane;
    private final boolean legacyWideArc;
    private final SweepSegment[] katanaArc;

    BladeSweepParticle(ClientLevel level, double x, double y, double z, double yaw, double radius,
            double angleOrPitch, SpriteSet sprites) {
        super(level, x, y, z);
        boolean tilted = radius < 0;
        this.radius = Mth.clamp(Math.abs(radius), .1, 16);
        halfAngle = Math.toRadians(tilted ? KatanaCharge.ARC_DEGREES / 2 : Mth.clamp(angleOrPitch, 1, 150));
        plane = tilted ? new KatanaSweep((float) yaw, (float) angleOrPitch)
                : new KatanaSweep((float) Math.toDegrees(yaw), 0);
        legacyWideArc = angleOrPitch > 90;
        lifetime = tilted || legacyWideArc ? 9 : 7;
        katanaArc = tilted ? makeKatanaArc() : null;
        pickSprite(sprites);
        setBoundingBox(getBoundingBox().inflate(this.radius, tilted ? this.radius : .4, this.radius));
    }

    @Override public void tick() {
        if (++age >= lifetime) remove();
    }

    @Override public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        var view = camera.getPosition();
        double centerX = x - view.x, centerY = y - view.y, centerZ = z - view.z;
        float time = age + partialTick;
        float fade = 1 - Mth.clamp((time - 2) / (lifetime - 2), 0, 1);
        if (katanaArc != null) {
            renderKatana(buffer, new Vec3(centerX, centerY, centerZ), fade);
            return;
        }
        double end = Math.min(1, .65 + .24 * time);
        int segments = legacyWideArc ? 24 : 16;
        for (int i = 0; i < segments; i++) {
            double left = (double)i / segments * end, right = (double)(i + 1) / segments * end;
            edge(buffer, centerX, centerY, centerZ, left, fade, true);
            edge(buffer, centerX, centerY, centerZ, left, fade, false);
            edge(buffer, centerX, centerY, centerZ, right, fade, false);
            edge(buffer, centerX, centerY, centerZ, right, fade, true);
        }
    }

    private SweepSegment[] makeKatanaArc() {
        SweepSegment[] segments = new SweepSegment[KATANA_SEGMENTS];
        SweepPoint left = katanaPoint(0);
        for (int i = 0; i < segments.length; i++) {
            SweepPoint right = katanaPoint((double) (i + 1) / segments.length);
            SweepPoint wider = left.taper > right.taper ? left : right;
            Vec3 normal = right.outer.subtract(left.outer).cross(wider.inner.subtract(wider.outer));
            segments[i] = new SweepSegment(left, right, normal, normal.dot(left.outer));
            left = right;
        }
        return segments;
    }

    private SweepPoint katanaPoint(double fraction) {
        double angle = (2 * fraction - 1) * halfAngle;
        float taper = (float) Math.sqrt(Math.max(0, Math.sin(Math.PI * fraction)));
        Vec3 direction = plane.direction(angle);
        double width = radius * .22 * taper;
        return new SweepPoint(direction.scale(radius),
                direction.scale(radius - width).add(plane.normal().scale(width * .50)), taper);
    }

    private void renderKatana(VertexConsumer buffer, Vec3 center, float fade) {
        for (SweepSegment segment : katanaArc) {
            SweepPoint left = segment.left;
            SweepPoint right = segment.right;
            // Face the viewing side of each quad so a cut can be read from above or below.
            if (segment.normal.dot(center) + segment.offset <= 0) {
                katanaEdge(buffer, center, left, fade, true);
                katanaEdge(buffer, center, right, fade, true);
                katanaEdge(buffer, center, right, fade, false);
                katanaEdge(buffer, center, left, fade, false);
            } else {
                katanaEdge(buffer, center, left, fade, false);
                katanaEdge(buffer, center, right, fade, false);
                katanaEdge(buffer, center, right, fade, true);
                katanaEdge(buffer, center, left, fade, true);
            }
        }
    }

    private void katanaEdge(VertexConsumer buffer, Vec3 center, SweepPoint point, float fade, boolean outer) {
        Vec3 position = outer ? point.outer : point.inner;
        vertex(buffer, center.x + position.x, center.y + position.y, center.z + position.z,
                outer ? .96F : .18F, outer ? .99F : .61F, fade * point.taper * (outer ? 1F : .66F));
    }

    private void edge(VertexConsumer buffer, double x, double y, double z, double fraction, float fade, boolean outer) {
        double angle = (2 * fraction - 1) * halfAngle;
        float taper = (float)Math.sqrt(Math.max(0, Math.sin(Math.PI * fraction)));
        double width = Math.min(radius * .35, legacyWideArc ? .46 : .30) * taper;
        double r = outer ? radius : radius - width;
        double height = Math.sin(angle) * .15 + (outer ? width * .36 : -width * .46);
        var direction = plane.direction(angle);
        var normal = plane.normal();
        float opacity = fade * taper * (outer ? .95F : .53F);
        float red = outer ? .94F : legacyWideArc ? .16F : .61F;
        float green = outer ? .99F : legacyWideArc ? .57F : .76F;
        vertex(buffer, x + direction.x * r + normal.x * height,
                y + direction.y * r + normal.y * height, z + direction.z * r + normal.z * height, red, green, opacity);
    }

    private void vertex(VertexConsumer buffer, double x, double y, double z, float red, float green, float alpha) {
        buffer.vertex(x, y, z)
                .uv((getU0() + getU1()) * .5F, (getV0() + getV1()) * .5F).color(red, green, 1F, alpha)
                .uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    private record SweepPoint(Vec3 outer, Vec3 inner, float taper) {}
    private record SweepSegment(SweepPoint left, SweepPoint right, Vec3 normal, double offset) {}
}
