package com.example.dragonmaid.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;

/** ART-TAIL-01: one tail item supplies leggings and boots on the existing leg joints. */
final class LegArmorMesh {
    private LegArmorMesh() {}

    static int textureLayer(String bone) {
        return bone.equals("Right Leg") || bone.equals("Left Leg") ? 2 : 1;
    }

    static Map<String, ArticulatedArmorMesh> vanilla() {
        // Keep the existing .6-pixel shell. Slice the complete leg so its side UVs
        // remain continuous instead of giving every short box another top/bottom row.
        var root = LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(.6F), 0), 64, 32).bakeRoot();
        var model = new HumanoidModel<>(root);
        return pieces(model, model);
    }

    static Map<String, ArticulatedArmorMesh> pieces(HumanoidModel<?> leggings, HumanoidModel<?> boots) {
        var result = new HashMap<String, ArticulatedArmorMesh>();
        for (String side : new String[]{"right", "left"}) {
            boolean right = side.equals("right");
            var upper = ArticulatedArmorMesh.capture(right ? leggings.rightLeg : leggings.leftLeg);
            var lower = ArticulatedArmorMesh.capture(right ? boots.rightLeg : boots.leftLeg);
            result.put(right ? "Right Leg" : "Left Leg", ArticulatedArmorMesh.slice(upper, -100, 6, 0));
            result.put("leg_lower_" + side, ArticulatedArmorMesh.slice(lower, 6, 10, 6));
            result.put("foot_" + side, ArticulatedArmorMesh.slice(lower, 10, 100, 10));
        }
        return result;
    }
}
