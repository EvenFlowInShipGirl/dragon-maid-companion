package com.example.dragonmaid.client;

/** PlayerRenderer's swim body rotation/translation, expressed on an upward-Y GeckoLib Root. */
final class SwimPose {
    private SwimPose() {}
    static void root(SharedAnimationPose rig, float[] pose, float pitchDegrees) {
        float angle = (float)Math.toRadians(-90 - Math.max(-90, Math.min(90, pitchDegrees)));
        rig.set(pose, "Root", 0, angle);
        // PlayerRenderer translates (0,-1,.3) after rotation; bone positions precede rotation.
        rig.set(pose, "Root", 4, (float)(-Math.cos(angle) - .3 * Math.sin(angle)) * 16);
        rig.set(pose, "Root", 5, (float)(-Math.sin(angle) + .3 * Math.cos(angle)) * 16);
    }
}
