package com.example.dragonmaid.client;

import com.eliotlash.mclib.math.Constant;
import com.eliotlash.mclib.math.IValue;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.EasingType;
import software.bernie.geckolib.core.keyframe.AnimationPoint;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.core.keyframe.Keyframe;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Quaternionf;
import net.minecraft.util.Mth;

/** Evaluates GeckoLib's baked keyframes for simultaneous, distance-driven idle/walk mixing. */
final class SharedAnimationPose {
    private static final int CHANNELS = 9; // rotation, position, scale, each XYZ
    private final CoreGeoBone[] bones;
    private final Map<String, Integer> offsets = new HashMap<>();
    private final float[] bind;
    private final Quaternionf aimedRotation = new Quaternionf();

    SharedAnimationPose(Collection<? extends CoreGeoBone> registered) {
        bones = registered.toArray(CoreGeoBone[]::new);
        bind = new float[bones.length * CHANNELS];
        for (int i = 0; i < bones.length; i++) {
            int o = i * CHANNELS;
            offsets.put(bones[i].getName(), o);
            var b = bones[i].getInitialSnapshot();
            bind[o] = b.getRotX(); bind[o + 1] = b.getRotY(); bind[o + 2] = b.getRotZ();
            bind[o + 3] = b.getOffsetX(); bind[o + 4] = b.getOffsetY(); bind[o + 5] = b.getOffsetZ();
            bind[o + 6] = b.getScaleX(); bind[o + 7] = b.getScaleY(); bind[o + 8] = b.getScaleZ();
        }
    }

    boolean matches(Collection<? extends CoreGeoBone> registered) {
        return registered.size() == bones.length && !registered.isEmpty() && registered.iterator().next() == bones[0];
    }
    float[] buffer() { return bind.clone(); }
    void reset(float[] pose) { System.arraycopy(bind, 0, pose, 0, bind.length); }
    void resetBone(float[] pose, String name) {
        Integer o = offsets.get(name);
        if (o != null) System.arraycopy(bind, o, pose, o, CHANNELS);
    }
    void mixBone(String name, float[] source, float weight, float[] target) {
        Integer offset = offsets.get(name);
        if (offset == null) return;
        for (int i = offset; i < offset + CHANNELS; i++) target[i] += (source[i] - target[i]) * weight;
    }
    void positionScale(String name, float[] layer, float[] target) {
        Integer o = offsets.get(name);
        if (o != null) System.arraycopy(layer, o + 3, target, o + 3, 6);
    }
    void eyelids(float[] layer, float weight, float[] target) {
        positionScale("sleep_eyelids", layer, target);
        Integer o = offsets.get("sleep_eyelids");
        if (o != null) target[o + 7] *= Math.max(0, Math.min(1, weight));
    }
    void set(float[] pose, String name, int channel, float value) {
        Integer o = offsets.get(name);
        if (o != null) pose[o + channel] = value;
    }
    void add(float[] pose, String name, int channel, float value) {
        Integer o = offsets.get(name);
        if (o != null) pose[o + channel] += value;
    }
    void rotateParentX(float[] pose, String bone, float pitch) {
        Integer o = offsets.get(bone);
        if (o == null || pitch == 0) return;
        aimedRotation.rotationZYX(pose[o + 2], pose[o + 1], pose[o]).rotateLocalX(pitch);
        writeRotation(aimedRotation, pose, o);
    }
    /** Blend one sampled channel without disturbing the other pose layers. */
    void blendChannel(String name, int channel, float[] source, float weight, float[] target) {
        Integer o = offsets.get(name);
        if (o != null) target[o + channel] += (source[o + channel] - target[o + channel]) * weight;
    }
    void capture(float[] pose) {
        for (int i = 0; i < bones.length; i++) {
            int o = i * CHANNELS; var b = bones[i];
            pose[o] = b.getRotX(); pose[o + 1] = b.getRotY(); pose[o + 2] = b.getRotZ();
            pose[o + 3] = b.getPosX(); pose[o + 4] = b.getPosY(); pose[o + 5] = b.getPosZ();
            pose[o + 6] = b.getScaleX(); pose[o + 7] = b.getScaleY(); pose[o + 8] = b.getScaleZ();
        }
    }
    void apply(float[] pose) {
        for (int i = 0; i < bones.length; i++) {
            int o = i * CHANNELS; var b = bones[i];
            b.updateRotation(pose[o], pose[o + 1], pose[o + 2]);
            b.updatePosition(pose[o + 3], pose[o + 4], pose[o + 5]);
            b.updateScale(pose[o + 6], pose[o + 7], pose[o + 8]);
            // These procedural layers must not poison GeckoLib's next controller reset.
            b.resetStateChanges();
        }
    }

    void sample(Animation animation, double time, float[] pose) {
        sample(animation, time, pose, true);
    }
    void sampleOnce(Animation animation, double time, float[] pose) {
        sample(animation, time, pose, false);
    }
    private void sample(Animation animation, double time, float[] pose, boolean loop) {
        reset(pose);
        if (animation == null) return;
        double tick = tick(animation, time, loop);
        for (var b : animation.boneAnimations()) {
            Integer o = offsets.get(b.boneName());
            if (o != null) sampleTrack(b, tick, o, pose);
        }
    }

    /** Independent blinks need only this bone, leaving all other layer channels untouched. */
    void sampleBone(Animation animation, double time, String name, float[] pose) {
        Integer o = offsets.get(name);
        if (o == null) return;
        System.arraycopy(bind, o, pose, o, CHANNELS);
        if (animation == null) return;
        double tick = tick(animation, time, true);
        for (var bone : animation.boneAnimations()) {
            if (name.equals(bone.boneName())) {
                sampleTrack(bone, tick, o, pose);
                return;
            }
        }
    }

    private static double tick(Animation animation, double time, boolean loop) {
        return animation.length() <= 0 ? 0 : loop
                ? (time % animation.length() + animation.length()) % animation.length()
                : Math.max(0, Math.min(time, animation.length()));
    }

    private void sampleTrack(BoneAnimation bone, double tick, int o, float[] pose) {
        var r = bone.rotationKeyFrames(); var p = bone.positionKeyFrames(); var s = bone.scaleKeyFrames();
        pose[o] += value(r.xKeyframes(), tick, true, -1, 0);
        pose[o + 1] += value(r.yKeyframes(), tick, true, -1, 0);
        pose[o + 2] += value(r.zKeyframes(), tick, true, 1, 0);
        pose[o + 3] = value(p.xKeyframes(), tick, false, 1, bind[o + 3]);
        pose[o + 4] = value(p.yKeyframes(), tick, false, 1, bind[o + 4]);
        pose[o + 5] = value(p.zKeyframes(), tick, false, 1, bind[o + 5]);
        pose[o + 6] = value(s.xKeyframes(), tick, false, 1, bind[o + 6]);
        pose[o + 7] = value(s.yKeyframes(), tick, false, 1, bind[o + 7]);
        pose[o + 8] = value(s.zKeyframes(), tick, false, 1, bind[o + 8]);
    }

    /** Merge only authored rotation channels; absent tracks never reset the walking legs/position. */
    void rotations(Animation animation, float[] layer, float weight, boolean additive, float[] target) {
        if (animation == null || weight <= 0) return;
        for (var bone : animation.boneAnimations()) {
            Integer o = offsets.get(bone.boneName());
            if (o == null) continue;
            var keys = bone.rotationKeyFrames();
            if (!keys.xKeyframes().isEmpty()) rotation(o, layer, weight, additive, target);
            if (!keys.yKeyframes().isEmpty()) rotation(o + 1, layer, weight, additive, target);
            if (!keys.zKeyframes().isEmpty()) rotation(o + 2, layer, weight, additive, target);
        }
    }
    void addRotationFrom(String sourceBone, String targetBone, float[] layer, float weight, float[] target) {
        Integer from = offsets.get(sourceBone), to = offsets.get(targetBone);
        if (from == null || to == null) return;
        for (int axis = 0; axis < 3; axis++) target[to + axis] += (layer[from + axis] - bind[from + axis]) * weight;
    }
    private void rotation(int offset, float[] layer, float weight, boolean additive, float[] target) {
        // An increment is relative to bind rotation, never another copy of the default skeleton.
        target[offset] += (layer[offset] - (additive ? bind[offset] : target[offset])) * weight;
    }

    private static float value(List<Keyframe<IValue>> keys, double tick, boolean rotation, int sign, float fallback) {
        if (keys.isEmpty()) return fallback;
        double start = 0;
        for (var key : keys) {
            double end = start + key.length();
            if (end > tick) {
                double from = numeric(key.startValue(), rotation, sign);
                double to = numeric(key.endValue(), rotation, sign);
                return (float)EasingType.lerpWithOverride(new AnimationPoint(key, tick - start, key.length(), from, to), null);
            }
            start = end;
        }
        return (float)numeric(keys.get(keys.size() - 1).endValue(), rotation, sign);
    }
    private static double numeric(IValue value, boolean rotation, int sign) {
        // GeckoLib already converts constant rotations to radians and flips X/Y at bake time.
        return rotation && !(value instanceof Constant) ? Math.toRadians(value.get()) * sign : value.get();
    }

    static void mix(float[] from, float[] to, float weight, float[] output) {
        float t = Math.max(0, Math.min(1, weight));
        for (int i = 0; i < output.length; i++) {
            float delta = to[i] - from[i];
            if (i % CHANNELS < 3) {
                float circle = (float)(Math.PI * 2);
                delta %= circle;
                if (delta > Math.PI) delta -= circle;
                if (delta < -Math.PI) delta += circle;
            }
            output[i] = from[i] + delta * t;
        }
    }

    /** Snapshots belong to an entity, never to the shared renderer/model. */
    static final class Transition {
        private final float[] previous, source;
        private double lastTime = Double.NaN, start;
        private int mode, generation;
        private boolean quaternionBlend;
        Transition(int size) { previous = new float[size]; source = new float[size]; }
        int mode() { return mode; }
        void apply(float[] target, int nextMode, double time, int nextGeneration) {
            apply(target, nextMode, time, nextGeneration, false);
        }
        void apply(float[] target, int nextMode, double time, int nextGeneration, boolean quaternionLife) {
            apply(target, nextMode, time, nextGeneration, quaternionLife, 0);
        }
        void apply(float[] target, int nextMode, double time, int nextGeneration, boolean quaternionLife, double actionAge) {
            if (!Double.isFinite(lastTime) || time < lastTime || time - lastTime > 5 || generation != nextGeneration) {
                mode = nextMode; generation = nextGeneration; start = time - LocomotionMotion.BLEND_TICKS;
            } else {
                if (mode != nextMode) {
                    System.arraycopy(previous, 0, source, 0, target.length);
                    quaternionBlend = quaternionLife && (mode < 0 || nextMode < 0);
                    mode = nextMode; start = time - Math.max(0, actionAge);
                }
                float t = (float)Math.min(1, Math.max(0, (time - start) / LocomotionMotion.BLEND_TICKS));
                if (t < 1) {
                    float weight = t * t * (3 - 2 * t);
                    if (quaternionBlend) mixLife(source, target, weight);
                    else mix(source, target, weight, target);
                }
            }
            System.arraycopy(target, 0, previous, 0, target.length);
            lastTime = time;
        }
    }

    /** Male life clips can describe the same joint using different Euler triples.
     * Interpolate their actual Z-Y-X rotations, matching RenderUtils, to avoid a seam twist. */
    static void mixLife(float[] from, float[] target, float weight) {
        var a = new org.joml.Quaternionf();
        var b = new org.joml.Quaternionf();
        for (int o = 0; o < target.length; o += CHANNELS) {
            a.rotationZYX(from[o + 2], from[o + 1], from[o]);
            b.rotationZYX(target[o + 2], target[o + 1], target[o]);
            a.slerp(b, weight).normalize();
            writeRotation(a, target, o);
            for (int i = o + 3; i < o + CHANNELS; i++) target[i] = from[i] + (target[i] - from[i]) * weight;
        }
    }

    static Quaternionf vanillaRotation(BoneAnimation bone, double tick, Quaternionf target) {
        var keys = bone.rotationKeyFrames();
        // Vanilla model parts flip X/Y relative to the baked GeckoLib model space.
        return target.rotationZYX(value(keys.zKeyframes(), tick, true, 1, 0),
                -value(keys.yKeyframes(), tick, true, -1, 0),
                -value(keys.xKeyframes(), tick, true, -1, 0));
    }

    static void writeRotation(Quaternionf rotation, float[] target, int o) {
        // Explicit ZYX extraction: the bundled JOML version has an incorrect
        // roll denominator in getEulerAnglesZYX. Also handle the +/-90 pitch pole.
        double x = rotation.x, y = rotation.y, z = rotation.z, w = rotation.w;
        double sinPitch = Math.max(-1, Math.min(1, 2 * (w * y - z * x)));
        if (Math.abs(sinPitch) > 1 - 1e-6) {
            target[o] = 0;
            target[o + 1] = (float)Math.copySign(Math.PI / 2, sinPitch);
            target[o + 2] = (float)Math.atan2(2 * (w * z - x * y), 1 - 2 * (x * x + z * z));
        } else {
            target[o] = (float)Math.atan2(2 * (w * x + y * z), 1 - 2 * (x * x + y * y));
            target[o + 1] = (float)Math.asin(sinPitch);
            target[o + 2] = (float)Math.atan2(2 * (w * z + x * y), 1 - 2 * (y * y + z * z));
        }
    }
}
