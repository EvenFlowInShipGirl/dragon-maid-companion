package com.example.dragonmaid.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;

/** Solid cutout cores/debris and separately blended clouds; all movement is client-side. */
public final class FadingBreathParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final BreathParticleStyle style;
    private final float originalSize;
    private float sizeMultiplier = 1;
    FadingBreathParticle(ClientLevel level, double x, double y, double z,
            double dx, double dy, double dz, SpriteSet sprites, BreathParticleStyle style) {
        super(level, x, y, z, dx, dy, dz);
        this.sprites = sprites; this.style = style;
        hasPhysics = false;
        lifetime = style.ticks + (style.flash() ? 0 : random.nextInt(4));
        // Vanilla campfires use LAVA: retain its .75 gravity, .999 drag and quadratic shrink,
        // but bound lifetime and child emissions through our common client budget.
        friction = style.friction();
        gravity = style.gravity();
        quadSize = originalSize = style.size * (.8F + random.nextFloat() * .4F);
        alpha = style.alphaAt(0);
        switch (style) {
            case ICE, ICE_IMPACT -> setColor(.82F, .96F, 1);
            case MIST -> setColor(.68F, .85F, 1);
            case SHARD -> setColor(.48F, .79F, 1);
            case SMOKE -> setColor(.13F, .105F, .09F);
            case EMBER -> setColor(1, .73F, .14F);
            case SPARK -> setColor(1, .82F, .28F);
            case WISP -> setColor(1, .42F, .035F);
            default -> setColor(1, .95F, .67F);
        }
        if (style == BreathParticleStyle.SHARD) roll = oRoll = random.nextFloat() * 6.28F;
        if (style == BreathParticleStyle.SPARK) roll = oRoll = random.nextFloat() * 6.28F;
        setSpriteFromAge(sprites); setParticleSpeed(dx, dy, dz);
    }
    void visualScale(float scale) { sizeMultiplier = scale; quadSize = originalSize * scale; }
    @Override public void tick() {
        super.tick();
        if (!isAlive()) return;
        setSpriteFromAge(sprites);
        float progress = Mth.clamp(age / (float)lifetime, 0, 1);
        alpha = style.alphaAt(progress);
        quadSize = originalSize * sizeMultiplier * style.sizeAt(progress);
        if (style == BreathParticleStyle.SMOKE || style == BreathParticleStyle.WISP) yd += .004;
        if (style == BreathParticleStyle.MIST) yd -= .0008;
        if (style == BreathParticleStyle.FIRE) {
            gCol = .95F - progress * .60F; bCol = .67F * (1 - progress); yd += .003;
        }
        if (style == BreathParticleStyle.SPARK) {
            gCol = .82F - progress * .35F; bCol = .28F * (1 - progress);
            oRoll = roll; roll += .09F;
        }
        if (style == BreathParticleStyle.SHARD) { oRoll = roll; roll += .16F; }
        if (style == BreathParticleStyle.EMBER) {
            gCol = .73F - progress * .45F; bCol = .14F * (1 - progress);
            if (age == 3 || age == 7) BreathVisuals.trail(level, xo, yo, zo);
        }
    }
    @Override public ParticleRenderType getRenderType() {
        return style.solid ? ParticleRenderType.PARTICLE_SHEET_OPAQUE : ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
    @Override public int getLightColor(float partial) { return style.glow ? 0xF000F0 : super.getLightColor(partial); }
}
