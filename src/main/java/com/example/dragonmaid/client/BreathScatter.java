package com.example.dragonmaid.client;

/** Continuous fan-volume samples. Collision bins never determine visible emission positions. */
final class BreathScatter {
    static final int COLUMNS = 9, ROWS = 5, CELLS = COLUMNS * ROWS;
    record Sample(double side, double height, double depth, int layer) {}
    private BreathScatter() {}
    static int count(int quality) { return quality == 0 ? 54 : quality == 1 ? 30 : 12; }
    static Sample sample(long seed, int tick, int index) {
        long n = seed + tick * 1009L + index * 37L;
        double u = fract(index * 0.6180339887498949 + unit(seed + tick * 101L));
        double side = (u * 2 - 1) * .97;
        int layer = index % 6; // Two solid core, three volume, one debris, interleaved at every quality.
        double height = (unit(n + 7) * 2 - 1) * Math.sqrt(1 - side * side);
        if (layer == 0 || layer == 2) height *= .48;
        if (layer == 4 || layer == 5) {
            // A sparse shell around the core, not a curtain of fog through its center.
            double angle = u * Math.PI * 2, radius = .70 + unit(n + 23) * .25;
            side = Math.cos(angle) * radius;
            height = Math.sin(angle) * radius;
        }
        return new Sample(side, height * .96, unit(n + 19), layer);
    }
    static Sample fireSample(long seed, int tick, int index) {
        Sample sample = sample(seed, tick, index);
        if (sample.layer == 0 || sample.layer == 2)
            return new Sample(sample.side * .68, sample.height * .9, sample.depth, sample.layer);
        if (sample.layer == 1)
            return new Sample(sample.side * .68, sample.height * .48 * .9, sample.depth, sample.layer);
        return sample;
    }
    static int cell(double side, double height) {
        int x = Math.max(0, Math.min(COLUMNS - 1, (int)((side + 1) * .5 * COLUMNS)));
        int y = Math.max(0, Math.min(ROWS - 1, (int)((height + 1) * .5 * ROWS)));
        return y * COLUMNS + x;
    }
    private static double fract(double n) { return n - Math.floor(n); }
    private static double unit(long n) {
        n = (n ^ (n >>> 30)) * 0xbf58476d1ce4e5b9L;
        n = (n ^ (n >>> 27)) * 0x94d049bb133111ebL;
        return ((n ^ (n >>> 31)) >>> 11) * 0x1.0p-53;
    }
}
