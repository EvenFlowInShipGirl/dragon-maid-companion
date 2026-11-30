package com.example.dragonmaid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Map;

/** IAF human armor adapted to the existing female rig, with no replacement texture or model asset. */
final class NativeMetalEquipment {
    private final Map<String, ArticulatedArmorMesh> pieces = new HashMap<>();

    NativeMetalEquipment(NativeMetalArmor material) {
        var inner=material.model(true); var outer=material.model(false);
        var head=new java.util.ArrayList<>(ArticulatedArmorMesh.capture(inner.head));
        head.addAll(ArticulatedArmorMesh.capture(inner.hat));
        pieces.put("Head", ArticulatedArmorMesh.slice(head, -100, 100, 0));
        pieces.put("Body", ArticulatedArmorMesh.slice(ArticulatedArmorMesh.capture(outer.body), -100, 100, 0));
        for(String side:new String[]{"right","left"}) {
            boolean right=side.equals("right");
            var arm=ArticulatedArmorMesh.capture(right ? outer.rightArm : outer.leftArm);
            pieces.put(right ? "Right Arm" : "Left Arm", ArticulatedArmorMesh.slice(arm,-100,4,0));
            pieces.put("arm_lower_"+side, ArticulatedArmorMesh.slice(arm,4,8,4));
            pieces.put("hand_"+side, ArticulatedArmorMesh.slice(arm,8,100,8));
        }
        pieces.putAll(LegArmorMesh.pieces(inner, outer));
    }

    void render(String bone, PoseStack pose, VertexConsumer buffer, int light) {
        var mesh=pieces.get(bone);
        if(mesh==null) return;
        pose.pushPose();
        boolean upper=bone.equals("Right Arm") || bone.equals("Left Arm");
        boolean lower=bone.startsWith("arm_lower_") || bone.startsWith("hand_");
        if(upper || lower) {
            boolean right=bone.equals("Right Arm") || bone.endsWith("right");
            // Convert the native four-pixel arms to the authored three-pixel arms.
            pose.translate((right ? 1 : -1)*(upper ? .25 : .75)/16,0,0);
            pose.scale(.75F,1,1);
        }
        mesh.render(pose,buffer,light);
        pose.popPose();
    }
}
