package com.example.dragonmaid.client;

import com.example.dragonmaid.movement.PerchFlight;
import com.github.alexthe666.citadel.client.model.TabulaModel;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

public final class PerchWingMotion {
    // These are all bones whose local rotations differ between the shoulder pose and any
    // of the six flight poses in IAF beta-5. Their pivots match in all three species.
    private static final String[] WINGS = {
            "armL1", "armL2", "ClawL", "fingerL1.1", "fingerL2.1", "fingerL3.1", "fingerL4.1",
            "membraneL3", "membraneL4", "membraneL5", "membraneL6",
            "armR1", "armR2", "ClawR", "fingerR1.1", "fingerR2.1", "fingerR3.1", "fingerR4.1",
            "membraneR3", "membraneR4", "membraneR5", "membraneR6"
    };
    private static final Map<EntityDragonBase, Blend> BLENDS = new WeakHashMap<>();

    private static final class Blend {
        float age;
        float weight;
        Blend(float age) { this.age = age; }
    }

    private PerchWingMotion() {}

    public static void apply(TabulaModel model, TabulaModel[] flight, EntityDragonBase dragon, float age) {
        if (!(dragon.getVehicle() instanceof Player carrier) || !PerchFlight.isCarrierDragon(carrier, dragon)
                || flight == null || flight.length != 6) return;
        boolean active = !carrier.onGround() && PerchFlight.supportsAirMovement(carrier);
        Blend blend = BLENDS.get(dragon);
        if (blend == null) {
            if (!active) return;
            blend = new Blend(age - 1);
            BLENDS.put(dragon, blend);
        }
        float step = Mth.clamp((age - blend.age) / 4.0F, 0, 1);
        blend.age = age;
        blend.weight = Mth.clamp(blend.weight + (active ? step : -step), 0, 1);
        if (blend.weight == 0) {
            BLENDS.remove(dragon);
            return;
        }

        // IAF advances two units per tick through a 60-unit cycle. Offset each dragon
        // slightly so three dragons picked up together don't flap in lockstep.
        float phase = (age % 30 + Math.floorMod(dragon.getId(), 30)) % 30 / 5.0F;
        int index = (int) phase;
        float t = phase - index;
        TabulaModel from = flight[(index + 5) % 6];
        TabulaModel to = flight[index];
        if (from == null || to == null) return;
        for (String bone : WINGS) {
            var live = model.getCube(bone);
            var a = from.getCube(bone);
            var b = to.getCube(bone);
            if (live == null || a == null || b == null) continue;
            live.rotateAngleX = angle(live.rotateAngleX, a.rotateAngleX, b.rotateAngleX, t, blend.weight);
            live.rotateAngleY = angle(live.rotateAngleY, a.rotateAngleY, b.rotateAngleY, t, blend.weight);
            live.rotateAngleZ = angle(live.rotateAngleZ, a.rotateAngleZ, b.rotateAngleZ, t, blend.weight);
        }
    }

    private static float angle(float base, float a, float b, float t, float weight) {
        float flightAngle = a + t * (Mth.wrapDegrees((b - a) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD);
        if (weight == 1) return flightAngle;
        return base + weight * (Mth.wrapDegrees((flightAngle - base) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD);
    }
}
