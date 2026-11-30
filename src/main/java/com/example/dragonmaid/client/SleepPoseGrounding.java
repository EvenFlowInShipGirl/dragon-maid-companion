package com.example.dragonmaid.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import java.util.Set;

/** Historical offline grounding helper; no longer called by the renderer after the authored clip fix. */
final class SleepPoseGrounding {
    private static final Set<String> SUPPORT = Set.of("Head", "Body", "Chest",
            "Right Arm", "Left Arm", "arm_lower_right", "arm_lower_left", "hand_right", "hand_left",
            "Right Leg", "Left Leg", "leg_lower_right", "leg_lower_left", "foot_right", "foot_left");
    // GeoReplacedEntityRenderer lifts the model by 0.01 blocks after animating it.
    private static final float CONTACT_Y = 0.005F - 0.01F;

    private SleepPoseGrounding() {}

    static void align(GeoBone root) {
        float lowest = lowestSupportPoint(root);
        if (Float.isFinite(lowest)) root.setPosY(root.getPosY() + (CONTACT_Y - lowest) * 16F);
        root.resetStateChanges();
    }

    static float lowestSupportPoint(GeoBone root) {
        return lowest(root, new Matrix4f(), new Vector3f());
    }

    private static float lowest(GeoBone bone, Matrix4f parent, Vector3f vertex) {
        // Decorative tail/wing/horn tips should not suspend the body above the floor.
        String name = bone.getName();
        if (!name.equals("Root") && !name.equals("Waist") && !SUPPORT.contains(name)) return Float.POSITIVE_INFINITY;
        Matrix4f matrix = new Matrix4f(parent)
                .translate(-bone.getPosX() / 16F, bone.getPosY() / 16F, bone.getPosZ() / 16F)
                .translate(bone.getPivotX() / 16F, bone.getPivotY() / 16F, bone.getPivotZ() / 16F)
                .rotateZ(bone.getRotZ()).rotateY(bone.getRotY()).rotateX(bone.getRotX())
                .scale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ())
                .translate(-bone.getPivotX() / 16F, -bone.getPivotY() / 16F, -bone.getPivotZ() / 16F);
        float result = Float.POSITIVE_INFINITY;
        if (SUPPORT.contains(name) && !bone.isHidden()) {
            for (var cube : bone.getCubes()) {
                var pivot = cube.pivot();
                var rotation = cube.rotation();
                Matrix4f cubeMatrix = new Matrix4f(matrix)
                        .translate((float)pivot.x / 16F, (float)pivot.y / 16F, (float)pivot.z / 16F)
                        .rotateZ((float)rotation.z).rotateY((float)rotation.y).rotateX((float)rotation.x)
                        .translate((float)-pivot.x / 16F, (float)-pivot.y / 16F, (float)-pivot.z / 16F);
                for (var quad : cube.quads()) {
                    if (quad == null) continue;
                    for (var point : quad.vertices()) {
                        cubeMatrix.transformPosition(point.position(), vertex);
                        result = Math.min(result, vertex.y);
                    }
                }
            }
        }
        if (!bone.isHidingChildren()) {
            for (var child : bone.getChildBones()) result = Math.min(result, lowest(child, matrix, vertex));
        }
        return result;
    }
}
