package com.example.dragonmaid.client;

/** Supply sub-tick time exactly once across GeckoLib's replaced-entity clock versions. */
final class ReplacedEntityAnimationClock {
    private ReplacedEntityAnimationClock() {}

    static double tick(double entityTick, float partialTick, boolean libraryInterpolates) {
        return libraryInterpolates ? entityTick : entityTick + partialTick;
    }
}
