package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import org.joml.Vector3f;
import org.slf4j.LoggerFactory;

final class PlayerBladeMotion extends SimplePreparableReloadListener<Map<PlayerBladeMotion.Action, PlayerBladeMotion.Clip>> {
    static final PlayerBladeMotion INSTANCE = new PlayerBladeMotion();
    private static final ResourceLocation RESOURCE = new ResourceLocation(DragonMaid.MODID, "player_motions/player_first_person.motion.json");
    private Map<Action, Clip> clips = Map.of();

    enum Action {
        RIPOSTE("longsword_riposte"), CHARGE("katana_charge"), READY("katana_ready"),
        RELEASE("katana_release"), RECOVER("katana_recover"), CANCEL("katana_cancel");

        final String key;
        Action(String key) { this.key = key; }
    }

    private static final String[] OBJECTS = {"RightGrip", "Scabbard", "RightForearm", "LeftForearm"};

    @Override protected Map<Action, Clip> prepare(ResourceManager resources, ProfilerFiller profiler) {
        try (var reader = resources.getResourceOrThrow(RESOURCE).openAsReader()) {
            JsonObject source = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("clips");
            var result = new EnumMap<Action, Clip>(Action.class);
            for (Action action : Action.values()) {
                JsonObject entry = source.getAsJsonObject(action.key);
                float seconds = entry.get("reviewDurationSeconds").getAsFloat();
                JsonArray keys = entry.getAsJsonArray("keyframes");
                if (!(seconds > 0 && seconds <= 10) || keys.size() < 2 || keys.size() > 64)
                    throw new IllegalArgumentException(action.key);
                var frames = new Frame[keys.size()];
                float previous = -1;
                for (int index = 0; index < frames.length; index++) {
                    JsonObject key = keys.get(index).getAsJsonObject();
                    float phase = key.get("phase").getAsFloat();
                    if (!Float.isFinite(phase) || phase <= previous || phase > 1
                            || (index == 0 && phase != 0) || (index == frames.length - 1 && phase != 1))
                        throw new IllegalArgumentException(action.key + " keyframe " + index);
                    var parts = new Transform[action == Action.RIPOSTE ? 1 : OBJECTS.length];
                    for (int i = 0; i < parts.length; i++) {
                        JsonObject part = key.getAsJsonObject("objects").getAsJsonObject(OBJECTS[i]);
                        parts[i] = new Transform(vector(part.getAsJsonArray("position")),
                                vector(part.getAsJsonArray("rotationZYXDegrees")));
                    }
                    frames[index] = new Frame(phase, new Pose(parts));
                    previous = phase;
                }
                result.put(action, new Clip(seconds, frames));
            }
            return result;
        } catch (Exception exception) {
            LoggerFactory.getLogger(PlayerBladeMotion.class).warn("Could not load first-person blade motions", exception);
            return Map.of();
        }
    }

    @Override protected void apply(Map<Action, Clip> prepared, ResourceManager resources, ProfilerFiller profiler) {
        clips = prepared;
    }

    Clip get(Action action) { return clips.get(action); }

    private static Vector3f vector(JsonArray values) {
        if (values.size() != 3) throw new IllegalArgumentException("Expected three components");
        var vector = new Vector3f(values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat());
        if (!vector.isFinite()) throw new IllegalArgumentException("Non-finite motion component");
        return vector;
    }

    record Transform(Vector3f position, Vector3f rotation) {
        void apply(PoseStack pose, float side) {
            pose.translate(side * position.x, position.y, position.z);
            pose.mulPose(Axis.ZP.rotationDegrees(side * rotation.z));
            pose.mulPose(Axis.YP.rotationDegrees(side * rotation.y));
            pose.mulPose(Axis.XP.rotationDegrees(rotation.x));
        }

        Transform interpolate(Transform next, float fraction) {
            return new Transform(new Vector3f(position).lerp(next.position, fraction),
                    new Vector3f(rotation).lerp(next.rotation, fraction));
        }

        Transform near(Transform previous) {
            return new Transform(position, new Vector3f(previous.rotation.x + Mth.wrapDegrees(rotation.x - previous.rotation.x),
                    previous.rotation.y + Mth.wrapDegrees(rotation.y - previous.rotation.y),
                    previous.rotation.z + Mth.wrapDegrees(rotation.z - previous.rotation.z)));
        }
    }

    record Pose(Transform[] parts) {
        Pose interpolate(Pose next, float fraction) {
            var result = new Transform[parts.length];
            for (int i = 0; i < parts.length; i++) result[i] = parts[i].interpolate(next.parts[i], fraction);
            return new Pose(result);
        }

        Pose near(Pose previous) {
            var result = new Transform[parts.length];
            for (int i = 0; i < parts.length; i++) result[i] = parts[i].near(previous.parts[i]);
            return new Pose(result);
        }

        Transform grip() { return parts[0]; }
        Transform scabbard() { return parts[1]; }
        Transform mainArm() { return parts[2]; }
        Transform supportArm() { return parts[3]; }
    }

    record Frame(float phase, Pose pose) {}

    record Clip(float seconds, Frame[] frames) {
        Pose sample(float time) {
            float phase = Mth.clamp(time / seconds, 0, 1);
            for (int index = 1; index < frames.length; index++) {
                Frame next = frames[index];
                if (phase > next.phase) continue;
                Frame previous = frames[index - 1];
                return previous.pose.interpolate(next.pose, (phase - previous.phase) / (next.phase - previous.phase));
            }
            return frames[frames.length - 1].pose;
        }

        Clip continueFrom(Pose start, float earliestKeySeconds) {
            int first = 1;
            while (first < frames.length - 1 && frames[first].phase * seconds < earliestKeySeconds - 1E-5F) first++;
            var result = new Frame[frames.length - first + 1];
            result[0] = new Frame(0, start);
            for (int index = first; index < frames.length; index++) {
                int target = index - first + 1;
                result[target] = new Frame(frames[index].phase, frames[index].pose.near(result[target - 1].pose));
            }
            return new Clip(seconds, result);
        }
    }
}
