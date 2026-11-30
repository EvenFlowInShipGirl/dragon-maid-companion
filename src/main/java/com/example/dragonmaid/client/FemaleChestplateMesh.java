package com.example.dragonmaid.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;
import software.bernie.geckolib.util.RenderUtils;

/** Immutable chest-front addition; the equipment layer retains the complete existing torso. */
final class FemaleChestplateMesh {
    private final float[] geometry;
    private final Map<String, float[]> uvProfiles;
    private final int cubeCount;

    private FemaleChestplateMesh(float[] geometry, Map<String, float[]> profiles, int cubes) {
        this.geometry = geometry;
        this.uvProfiles = Map.copyOf(profiles);
        cubeCount = cubes;
    }

    int cubeCount() { return cubeCount; }
    int vertexCount() { return geometry.length / 6; }

    static FemaleChestplateMesh load(JsonObject geo, JsonObject profiles) {
        require("dragonmaid.chestplate.uv-profiles.v1".equals(profiles.get("schema").getAsString()), "UV schema");
        require("1.12.0".equals(geo.get("format_version").getAsString()), "geo format");
        var geometries = geo.getAsJsonArray("minecraft:geometry");
        require(geometries.size() == 1, "single geometry");
        var bones = geometries.get(0).getAsJsonObject().getAsJsonArray("bones");
        require(bones.size() == 1, "single Body root");
        var body = bones.get(0).getAsJsonObject();
        require("Body".equals(body.get("name").getAsString()), "Body root name");
        require(!body.has("parent"), "root parent absent");
        requireVector(body.getAsJsonArray("pivot"), new double[]{0,24,0}, "Body pivot");
        for (String key : new String[]{"rotation","position"}) {
            if (body.has(key)) requireVector(body.getAsJsonArray(key), new double[]{0,0,0}, "Body " + key);
        }
        if (body.has("scale")) requireVector(body.getAsJsonArray("scale"), new double[]{1,1,1}, "Body scale");
        var cubes = body.getAsJsonArray("cubes");
        var order = profiles.getAsJsonArray("cube_order");
        require(cubes.size() > 0 && cubes.size() == order.size(), "cube order length");
        var names = new HashSet<String>();
        for (var name : order) require(names.add(name.getAsString()), "unique cube names");

        float[] geometry = null;
        var bakedProfiles = new HashMap<String, float[]>();
        for (String profileName : new String[]{"iaf_metal_64x64", "minecraft_64x32"}) {
            var profile = profiles.getAsJsonObject("profiles").getAsJsonObject(profileName);
            int width = profile.get("texture_width").getAsInt();
            int height = profile.get("texture_height").getAsInt();
            require(width == 64 && height == (profileName.equals("iaf_metal_64x64") ? 64 : 32), "profile dimensions");
            var mapped = geo.deepCopy();
            var model = mapped.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            model.getAsJsonObject("description").addProperty("texture_width", width);
            model.getAsJsonObject("description").addProperty("texture_height", height);
            var mappedCubes = model.getAsJsonArray("bones").get(0).getAsJsonObject().getAsJsonArray("cubes");
            var faces = profile.getAsJsonObject("cube_faces");
            require(faces.size() == order.size(), "profile cube count");
            for (int i = 0; i < order.size(); i++) {
                var faceUV = faces.getAsJsonObject(order.get(i).getAsString());
                require(faceUV != null && faceUV.size() == 6, "six cube faces");
                for (String face : new String[]{"north","south","east","west","up","down"}) {
                    var data = faceUV.getAsJsonObject(face);
                    require(data != null, "face " + face);
                    validateUV(data, width, height);
                }
                if (profileName.equals("iaf_metal_64x64")) {
                    require(cubes.get(i).getAsJsonObject().get("uv").equals(faceUV), "geo/default UV order " + i);
                }
                mappedCubes.get(i).getAsJsonObject().add("uv", faceUV.deepCopy());
            }
            // Use the actual GeckoLib conversion, including cube pivots, rotations and handedness.
            var baked = BakedModelFactory.getForNamespace("dragonmaid").constructGeoModel(
                    GeometryTree.fromModel(JsonUtil.GEO_GSON.fromJson(mapped, Model.class)));
            var bakedCubes = baked.topLevelBones().get(0).getCubes();
            float[] positions = new float[cubes.size() * 6 * 4 * 6];
            float[] uvs = new float[cubes.size() * 6 * 4 * 2];
            int index = 0;
            for (GeoCube cube : bakedCubes) {
                var pose = new PoseStack();
                RenderUtils.translateToPivotPoint(pose, cube);
                RenderUtils.rotateMatrixAroundCube(pose, cube);
                RenderUtils.translateAwayFromPivotPoint(pose, cube);
                for (var quad : cube.quads()) {
                    require(quad != null && quad.vertices().length == 4, "complete quad");
                    var normal = pose.last().normal().transform(new Vector3f(quad.normal()));
                    RenderUtils.fixInvertedFlatCube(cube, normal);
                    for (var vertex : quad.vertices()) {
                        var point = pose.last().pose().transformPosition(new Vector3f(vertex.position()));
                        int g = index * 6;
                        positions[g] = point.x; positions[g+1] = point.y; positions[g+2] = point.z;
                        positions[g+3] = normal.x; positions[g+4] = normal.y; positions[g+5] = normal.z;
                        uvs[index*2] = vertex.texU(); uvs[index*2+1] = vertex.texV();
                        index++;
                    }
                }
            }
            require(index * 6 == positions.length, "complete mesh");
            if (geometry == null) geometry = positions;
            else require(java.util.Arrays.equals(geometry, positions), "UV profiles share identical geometry");
            bakedProfiles.put(profileName, uvs);
        }
        return new FemaleChestplateMesh(geometry, bakedProfiles, cubes.size());
    }

    private static void validateUV(JsonObject data, int width, int height) {
        var uv = data.getAsJsonArray("uv");
        var size = data.getAsJsonArray("uv_size");
        require(uv.size() == 2 && size.size() == 2, "UV vector dimensions");
        require(!data.has("uv_rotation") || data.get("uv_rotation").getAsDouble() == 0, "v1 unrotated UV");
        for (int axis = 0; axis < 2; axis++) {
            double start = uv.get(axis).getAsDouble(), extent = size.get(axis).getAsDouble();
            double end = start + extent;
            // Bedrock/GeckoLib signed uv_size reverses a face. Preserve the delivered values.
            require(Double.isFinite(start) && Double.isFinite(extent) && Math.min(start, end) >= 0
                    && Math.max(start, end) <= (axis == 0 ? width : height), "UV endpoint bounds");
        }
    }

    private static void requireVector(JsonArray actual, double[] expected, String label) {
        require(actual != null && actual.size() == expected.length, label);
        for (int i = 0; i < expected.length; i++) require(actual.get(i).getAsDouble() == expected[i], label);
    }

    private static void require(boolean valid, String detail) {
        if (!valid) throw new IllegalArgumentException("Invalid female chestplate interface: " + detail);
    }

    void render(PoseStack pose, VertexConsumer output, int light, FemaleChestplateMaterial material) {
        var uvs = uvProfiles.get(material.uvProfile());
        var point = new Vector3f();
        var normal = new Vector3f();
        for (int i = 0; i < vertexCount(); i++) {
            int g = i * 6;
            pose.last().pose().transformPosition(point.set(geometry[g], geometry[g+1], geometry[g+2]));
            pose.last().normal().transform(normal.set(geometry[g+3], geometry[g+4], geometry[g+5])).normalize();
            output.vertex(point.x, point.y, point.z, material.red, material.green, material.blue, 1,
                    uvs[i*2], uvs[i*2+1], OverlayTexture.NO_OVERLAY, light, normal.x, normal.y, normal.z);
        }
    }
}
