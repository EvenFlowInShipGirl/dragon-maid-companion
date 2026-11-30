package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.MiniatureForm;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.*;
import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.world.phys.Vec3;

/** Offline V9 samples, including stage III rigs used by visually shrunken adults. */
public final class ArmedTailGeometry {
    private record Rig(int trail, double[][] samples) {}
    private static final Map<String, Rig> RIGS = load("armed_tail_geometry");
    private static final Map<String, Rig> WATERFOWL_RIGS = load("waterfowl_tail_geometry");
    private ArmedTailGeometry() {}

    private static Map<String, Rig> load(String file) {
        try (var stream = ArmedTailGeometry.class.getResourceAsStream("/data/dragonmaid/combat/" + file + ".json")) {
            if (stream == null) return Map.of();
            var root = new Gson().fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), com.google.gson.JsonObject.class);
            Map<String, Rig> rigs = new HashMap<>();
            for (var e : root.entrySet()) {
                Rig rig = new Gson().fromJson(e.getValue(), Rig.class);
                if (rig.samples.length != 11) throw new IllegalArgumentException("Invalid armed tail samples");
                int length = rig.samples[0].length;
                if (length == 0 || length % 4 != 0 || rig.trail < 0 || rig.trail >= length / 4) throw new IllegalArgumentException("Invalid tail cube index");
                for (double[] frame : rig.samples) {
                    if (frame.length != length) throw new IllegalArgumentException("Changing tail topology");
                    for (int i = 0; i < length; i++) if (!Double.isFinite(frame[i]) || i % 4 == 3 && frame[i] <= 0)
                        throw new IllegalArgumentException("Invalid tail coordinate");
                }
                rigs.put(e.getKey(), rig);
            }
            return Map.copyOf(rigs);
        } catch (Exception e) {
            com.mojang.logging.LogUtils.getLogger().error("Tail geometry {} unavailable; skipping this skill", file, e);
            return Map.of();
        }
    }

    public static double reach(EntityDragonBase dragon) { return HumanoidTailSweep.reach(dragon) * 1.4; }

    private static Rig rig(EntityDragonBase dragon, boolean waterfowl) {
        String species = dragon instanceof EntityFireDragon ? "fire" : dragon instanceof EntityLightningDragon ? "lightning" : "ice";
        int stage = Math.max(3, Math.min(5, MiniatureForm.humanoidModelStage(dragon)));
        return (waterfowl ? WATERFOWL_RIGS : RIGS).get(species + "_" + (dragon.isMale() ? "male" : "female") + "_" + stage);
    }

    public static boolean available(EntityDragonBase dragon) { return available(dragon, false); }
    static boolean available(EntityDragonBase dragon, boolean waterfowl) { return rig(dragon, waterfowl) != null; }

    public static List<TailSweepGeometry.Frame> frames(EntityDragonBase dragon, float yaw) {
        return frames(dragon, yaw, false);
    }

    static List<TailSweepGeometry.Frame> frames(EntityDragonBase dragon, float yaw, boolean waterfowl) {
        Rig rig = rig(dragon, waterfowl);
        if (rig == null) return List.of();
        double scale = DragonForms.modelScale(dragon) / 16.0;
        double angle = Math.toRadians(yaw), cos = Math.cos(angle), sin = Math.sin(angle);
        List<TailSweepGeometry.Frame> frames = new ArrayList<>(11);
        for (double[] sample : rig.samples) {
            List<TailSweepGeometry.Sphere> spheres = new ArrayList<>(sample.length / 4 + 7);
            for (int i = 0; i < sample.length; i += 4) {
                Vec3 center = new Vec3(dragon.getX() + (-cos * sample[i] + sin * sample[i + 2]) * scale,
                        dragon.getY() + sample[i + 1] * scale + 0.01 * DragonForms.modelScale(dragon),
                        dragon.getZ() + (-sin * sample[i] - cos * sample[i + 2]) * scale);
                spheres.add(new TailSweepGeometry.Sphere(center, sample[i + 3] * scale));
            }
            Vec3 tip = spheres.get(rig.trail).center();
            Vec3 radial = new Vec3(tip.x - dragon.getX(), 0, tip.z - dragon.getZ()).normalize();
            double outer = Math.max(0, reach(dragon) - .55 - tip.subtract(dragon.position()).horizontalDistance());
            Vec3 edge = tip.add(radial.scale(outer));
            // The visible physical wake extends this tail direction, not a spherical explosion.
            for (int i = 0; i < 7; i++) spheres.add(new TailSweepGeometry.Sphere(tip.lerp(edge, i / 6.0), .55));
            frames.add(new TailSweepGeometry.Frame(List.copyOf(spheres), edge));
        }
        return List.copyOf(frames);
    }
}
