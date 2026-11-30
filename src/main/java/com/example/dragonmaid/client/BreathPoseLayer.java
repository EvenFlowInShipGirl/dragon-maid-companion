package com.example.dragonmaid.client;

import software.bernie.geckolib.core.animation.Animation;

/** Per-entity reusable layer buffers; retrigger blends offsets instead of stacking impulses. */
final class BreathPoseLayer {
    private final float[] first, pulse, carry, previousPulse;
    private long round = -1;
    private int sequence;
    private double lastTime = Double.NaN;
    private boolean lastPulseActive, retrigger;
    BreathPoseLayer(SharedAnimationPose rig) {
        first = rig.buffer(); pulse = rig.buffer(); carry = rig.buffer(); previousPulse = rig.buffer();
    }
    void apply(SharedAnimationPose rig, Animation firstAnimation, Animation followAnimation,
            BreathTimeline.Frame frame, double now, float[] target) {
        if (frame.round() != round || !Double.isFinite(lastTime) || now < lastTime || now - lastTime > 5) {
            round = frame.round(); sequence = frame.sequence();
            rig.reset(carry); rig.reset(previousPulse);
            retrigger = false;
        } else if (sequence != frame.sequence()) {
            retrigger = lastPulseActive && now - lastTime <= 2;
            if (retrigger) System.arraycopy(previousPulse, 0, carry, 0, carry.length);
            else rig.reset(carry);
            sequence = frame.sequence();
        }
        lastTime = now;
        lastPulseActive = frame.followTick() >= 2 && frame.followTick() < 8 && frame.weight() > 0;
        if (frame.weight() <= 0) { rig.reset(previousPulse); rig.reset(carry); return; }
        if (!frame.lightning()) {
            rig.sampleOnce(firstAnimation, frame.firstTick(), first);
            rig.rotations(firstAnimation, first, frame.weight(), false, target);
        }
        rig.sampleOnce(followAnimation, frame.followTick(), pulse);
        float t = (float)Math.max(0, Math.min(1, frame.shotAge() / 1.5));
        if (retrigger) SharedAnimationPose.mix(carry, pulse, t * t * (3 - 2 * t), pulse);
        System.arraycopy(pulse, 0, previousPulse, 0, pulse.length);
        rig.rotations(followAnimation, pulse, frame.weight(), true, target);
    }
    /** Reuse the follow-up recoil while leaving the sword/claw, feet, root and tail untouched. */
    void applyMelee(SharedAnimationPose rig, Animation followAnimation, BreathTimeline.Frame frame,
            float[] target) {
        if (frame.sequence() <= 0 || frame.shotAge() < 0 || frame.shotAge() >= 6 || frame.weight() <= 0) return;
        rig.sampleOnce(followAnimation, 2 + frame.shotAge(), pulse);
        // Waist is the authored torso impulse. Apply it to Body (not the pelvis or weapon arms)
        // so the lower-body attack and both hand trajectories retain their complete tracks.
        rig.addRotationFrom("Waist", "Body", pulse, frame.weight(), target);
        rig.addRotationFrom("Head", "Head", pulse, frame.weight(), target);
    }

}
