package com.example.dragonmaid.client;

/** Composition rules shared with offline checks; core density is independent of the sparse shell. */
final class BreathFxTuning {
    enum Role { CORE, EMBER, FRAGMENT, HAZE, SKIP }
    private BreathFxTuning() {}
    static Role role(int index, int age) {
        int layer = index % 6;
        if (layer == 0 || layer == 2) return Role.CORE;
        if (layer == 5) return Role.FRAGMENT;
        if (layer == 4 && (index / 6 + age) % 6 == 0) return Role.HAZE;
        return Role.SKIP;
    }
    /** A forward stream carries the fan; sparse native lava accents no longer carry it alone. */
    static Role fireRole(int index, int age, int candidates) {
        int layer = index % 6, group = index / 6;
        if (layer == 0 || layer == 2) {
            int ordinal = group * 2 + (layer == 2 ? 1 : 0);
            int desired = candidates >= 54 ? 12 : candidates >= 30 ? 6 : 3;
            return (ordinal + age) % (candidates / 3) < desired ? Role.CORE : Role.SKIP;
        }
        int accents = candidates >= 54 ? 3 : candidates >= 30 ? 2 : 1;
        if (layer == 1 && (group + age) % (candidates / 6) < accents) return Role.EMBER;
        if (layer == 5 && (group + age) % 3 == 0) return Role.FRAGMENT;
        return role(index, age) == Role.HAZE ? Role.HAZE : Role.SKIP;
    }
    static int fireCoreLifetime() { return 12; } // Plus 0..2 random ticks in the native provider.
    /** Replace a few core slots, without adding emissions or fixing them to a ray. */
    static boolean fireCoreSpark(int index, int age, int candidates) {
        int ordinal = index / 6 * 2 + (index % 6 == 2 ? 1 : 0);
        return (ordinal + age) % (candidates / 3) % 4 == 0;
    }
    static float fireCoreScale() { return .95F; }
    // Quad size is the half-width of the rendered particle, in blocks.
    static float fireCoreCappedScale(float originalSize, float requestedScale) {
        return originalSize > 0 ? Math.min(requestedScale, .18F / originalSize) : requestedScale;
    }
    static int fireCoreLimit(int quality) { return quality == 0 ? 160 : quality == 1 ? 80 : 36; }
    static int burstCount(boolean ice, int quality, int available) {
        int previous = Math.min(Math.max(0, available), quality == 0 ? 28 : quality == 1 ? 17 : 7);
        return ice ? previous * 2 / 3 : previous;
    }
    static boolean residueTick(boolean ice, long age) {
        return ice ? age == 4 || age == 10 : age >= 0 && age <= 16 && age % 4 == 0;
    }
}
