package com.example.dragonmaid.client;

/** Distinct material and lifetime curves, also testable without a game world. */
enum BreathParticleStyle {
    FIRE(true, true, .24F, 1, 9), ICE(true, true, .19F, 1, 9),
    EMBER(true, true, .075F, 1, 12), SHARD(true, true, .085F, 1, 11),
    SPARK(true, true, .07F, 1, 8),
    WISP(false, true, .12F, .20F, 8), SMOKE(false, false, .13F, .22F, 12),
    MIST(false, false, .16F, .20F, 12),
    FIRE_IMPACT(true, true, .48F, 1, 4), ICE_IMPACT(true, true, .48F, 1, 4);
    final boolean solid, glow;
    final float size, opacity;
    final int ticks;
    BreathParticleStyle(boolean solid, boolean glow, float size, float opacity, int ticks) {
        this.solid = solid; this.glow = glow; this.size = size; this.opacity = opacity; this.ticks = ticks;
    }
    boolean flash() { return this == FIRE_IMPACT || this == ICE_IMPACT; }
    boolean cloud() { return this == WISP || this == SMOKE || this == MIST; }
    float gravity() { return this == EMBER ? .75F : this == SHARD ? .35F : this == SPARK ? .18F : 0; }
    float friction() { return this == EMBER ? .999F : this == SHARD || this == SPARK ? .98F : .91F; }
    float alphaAt(float progress) {
        if (solid) return 1;
        return opacity * Math.min(1, .55F + progress * 5) * (1 - progress * progress);
    }
    float sizeAt(float progress) {
        if (cloud()) return 1 + progress * (this == MIST ? .45F : .35F);
        if (this == EMBER) return Math.max(0, 1 - progress * progress);
        if (this == SPARK) return Math.max(0, 1 - progress);
        if (flash()) return (1 + progress) * Math.max(0, 1 - progress * progress);
        return Math.max(.08F, 1 - Math.max(0, progress - .55F) / .45F);
    }
}
