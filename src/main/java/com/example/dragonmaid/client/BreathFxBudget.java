package com.example.dragonmaid.client;

/** Shared tick budget, including child trails and impact remnants; independent of world classes. */
final class BreathFxBudget {
    private long tick = Long.MIN_VALUE;
    private int particles, rays, limit, rayLimit;
    void reset() { tick = Long.MIN_VALUE; }
    void begin(long now, int quality) {
        if (now == tick) return;
        tick = now; particles = rays = 0;
        limit = quality == 0 ? 180 : quality == 1 ? 80 : 28;
        rayLimit = quality == 0 ? 64 : quality == 1 ? 32 : 12;
    }
    boolean particle(boolean impact) {
        if (particles >= (impact ? limit : limit * 2 / 3)) return false;
        particles++; return true;
    }
    boolean available(boolean impact) { return particles < (impact ? limit : limit * 2 / 3); }
    boolean ray() { if (rays >= rayLimit) return false; rays++; return true; }
    int particles() { return particles; }
    int remaining(boolean impact) { return Math.max(0, (impact ? limit : limit * 2 / 3) - particles); }
}
