package com.example.dragonmaid.client;

import com.example.dragonmaid.item.ServiceDragonArmorItem.Style;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;

/** Reloadable dragon attire drawn in the existing character bones' final space. */
public final class ServiceArmorResources extends SimplePreparableReloadListener<ServiceArmorResources.Snapshot> {
    private static final List<String> DRAGON_SPECIES = List.of("fire", "ice", "lightning");
    private static final Map<Style, ServiceArmorResources> SETS = Map.of(
            Style.SERVICE, new ServiceArmorResources("service", DRAGON_SPECIES),
            Style.KIMONO, new ServiceArmorResources("kimono", DRAGON_SPECIES),
            Style.XIA, new ServiceArmorResources("xia", DRAGON_SPECIES),
            Style.VIKING, new ServiceArmorResources("viking", List.of("fire")),
            Style.FROSTSILVER, new ServiceArmorResources("frostsilver", List.of("ice")));

    static ServiceArmorResources of(Style style) { return SETS.get(style); }

    private static final Map<Integer, List<String>> EXPECTED_SLOTS = Map.of(
            1, List.of("Head"),
            2, List.of("Right Arm", "Left Arm", "arm_lower_right", "arm_lower_left", "hand_right", "hand_left"),
            3, List.of("Body"),
            4, List.of("Right Leg", "Left Leg", "leg_lower_right", "leg_lower_left", "foot_right", "foot_left"));
    private static final Map<String, Binding> BINDINGS = Map.ofEntries(
            Map.entry("Root", new Binding(null, 0, 0, 0)),
            Map.entry("Waist", new Binding("Root", 0, 12, 0)),
            Map.entry("Head", new Binding("Waist", 0, 24, 0)),
            Map.entry("Body", new Binding("Waist", 0, 24, 0)),
            Map.entry("Right Arm", new Binding("Waist", -5, 22, 0)),
            Map.entry("Left Arm", new Binding("Waist", 5, 22, 0)),
            Map.entry("arm_lower_right", new Binding("Right Arm", -5.5, 18, 0)),
            Map.entry("arm_lower_left", new Binding("Left Arm", 5.5, 18, 0)),
            Map.entry("hand_right", new Binding("arm_lower_right", -5.5, 14, 0)),
            Map.entry("hand_left", new Binding("arm_lower_left", 5.5, 14, 0)),
            Map.entry("Right Leg", new Binding("Root", -1.9, 12, 0)),
            Map.entry("Left Leg", new Binding("Root", 1.9, 12, 0)),
            Map.entry("leg_lower_right", new Binding("Right Leg", -1.9, 6, 0)),
            Map.entry("leg_lower_left", new Binding("Left Leg", 1.9, 6, 0)),
            Map.entry("foot_right", new Binding("leg_lower_right", -1.9, 2, 0)),
            Map.entry("foot_left", new Binding("leg_lower_left", 1.9, 2, 0)));
    private static final List<String> DRAGON_PARTS = List.of("head", "neck", "body", "tail");
    private final ResourceLocation contractPath;
    private final List<String> dragonSpecies;
    private volatile Snapshot current = Snapshot.EMPTY;

    private ServiceArmorResources(String set, List<String> dragonSpecies) {
        contractPath = new ResourceLocation("dragonmaid", "armor/" + set + "/" + set + "_armor_contract.json");
        this.dragonSpecies = dragonSpecies;
    }

    @Override protected Snapshot prepare(ResourceManager resources, ProfilerFiller profiler) {
        try {
            JsonObject contract = read(resources, contractPath);
            requireString(contract, "schema", "dragonmaid.service-armor.v1");
            requireString(contract, "binding", "existing_bone_final_space");
            requireString(contract, "tail_mode", "existing_dynamic_overlay");
            Map<String, Integer> slots = loadSlots(object(contract, "slots"));
            var human = new HashMap<Boolean, HumanModel>();
            JsonObject humanData = object(contract, "human");
            for (boolean male : new boolean[]{false, true}) {
                JsonObject entry = object(humanData, male ? "male" : "female");
                ResourceLocation geometry = location(entry, "model");
                ResourceLocation texture = location(entry, "texture");
                validatePng(resources, texture, 128, 128);
                var model = new HashMap<>(loadModel(read(resources, geometry), geometry, slots));
                List<GeoCube> veil = List.of();
                if (entry.has("translucent_head_cubes")) {
                    int count = entry.get("translucent_head_cubes").getAsInt();
                    List<GeoCube> head = model.getOrDefault("Head", List.of());
                    require(count > 0 && count < head.size(), geometry + " translucent head cube count");
                    int first = head.size() - count;
                    // The art export appends the translucent veil pieces after the existing opaque hat.
                    veil = List.copyOf(head.subList(first, head.size()));
                    model.put("Head", List.copyOf(head.subList(0, first)));
                }
                human.put(male, new HumanModel(texture, Map.copyOf(model), veil));
            }
            var dragon = new HashMap<String, List<ResourceLocation>>();
            var ornaments = new HashMap<String, DragonArmorOrnaments.Mesh>();
            JsonObject dragonData = object(contract, "dragon");
            for (String species : dragonSpecies) {
                JsonObject entry = object(dragonData, species);
                var textures = new java.util.ArrayList<ResourceLocation>();
                for (String part : DRAGON_PARTS) {
                    ResourceLocation texture = location(entry, part);
                    validatePng(resources, texture, 512, 256);
                    textures.add(texture);
                }
                dragon.put(species, List.copyOf(textures));
                if (entry.has("ornaments")) {
                    JsonObject overlay = object(entry, "ornaments");
                    ResourceLocation geometry = location(overlay, "model");
                    ResourceLocation texture = location(overlay, "texture");
                    validatePng(resources, texture, 128, 128);
                    ornaments.put(species, DragonArmorOrnaments.bake(read(resources, geometry), texture));
                }
            }
            return new Snapshot(Map.copyOf(human), Map.copyOf(slots), Map.copyOf(dragon), Map.copyOf(ornaments));
        } catch (IOException | RuntimeException error) {
            throw new IllegalStateException("Cannot load dragon armor contract " + contractPath + ": " + error.getMessage(), error);
        }
    }

    private static Map<String, Integer> loadSlots(JsonObject source) {
        require(source.keySet().equals(Set.of("1", "2", "3", "4")), "exact inventory slots 1..4");
        var slots = new HashMap<String, Integer>();
        for (var entry : EXPECTED_SLOTS.entrySet()) {
            String key = Integer.toString(entry.getKey());
            JsonArray bones = source.getAsJsonArray(key);
            require(bones != null && bones.size() == entry.getValue().size(), "slot " + key + " bone count");
            var delivered = new HashSet<String>();
            for (JsonElement bone : bones) {
                String name = bone.getAsString();
                require(delivered.add(name), "duplicate slot bone " + name);
                require(slots.put(name, entry.getKey()) == null, "bone occurs in multiple slots: " + name);
            }
            require(delivered.equals(Set.copyOf(entry.getValue())), "slot " + key + " existing bone names");
        }
        return slots;
    }

    private static Map<String, List<GeoCube>> loadModel(JsonObject geo, ResourceLocation source, Map<String, Integer> slots) {
        requireString(geo, "format_version", "1.12.0");
        JsonArray geometries = geo.getAsJsonArray("minecraft:geometry");
        require(geometries != null && geometries.size() == 1, source + " single geometry");
        JsonObject geometry = geometries.get(0).getAsJsonObject();
        JsonObject description = object(geometry, "description");
        require(description.get("texture_width").getAsDouble() == 128
                && description.get("texture_height").getAsDouble() == 128, source + " logical texture must be 128x128");
        JsonArray rawBones = geometry.getAsJsonArray("bones");
        require(rawBones != null, source + " bones");
        var found = new HashSet<String>();
        for (JsonElement element : rawBones) {
            JsonObject bone = element.getAsJsonObject();
            String name = bone.get("name").getAsString();
            require(found.add(name), source + " duplicate bone " + name);
            if (BINDINGS.containsKey(name)) {
                Binding expected = BINDINGS.get(name);
                if (expected.parent() == null) require(!bone.has("parent"), source + " Root has no parent");
                else requireString(bone, "parent", expected.parent());
                requireVector(bone.getAsJsonArray("pivot"), new double[]{expected.x(), expected.y(), expected.z()}, source + " " + name + " pivot");
                for (String key : List.of("rotation", "position"))
                    if (bone.has(key)) requireVector(bone.getAsJsonArray(key), new double[]{0, 0, 0}, source + " " + name + " " + key);
                if (bone.has("scale")) requireVector(bone.getAsJsonArray("scale"), new double[]{1, 1, 1}, source + " " + name + " scale");
                require(!bone.has("neverRender") || !bone.get("neverRender").getAsBoolean(), source + " hidden equipment bone " + name);
            }
            JsonArray cubes = bone.getAsJsonArray("cubes");
            if (cubes == null || cubes.isEmpty()) continue;
            require(slots.containsKey(name), source + " clothing cubes on unsupported bone " + name);
            for (JsonElement cube : cubes) validateCube(cube.getAsJsonObject(), source + " " + name);
        }
        require(found.containsAll(BINDINGS.keySet()), source + " missing existing equipment bones or ancestors");
        // The character renderer already applied bone transforms. Retain only each bone's own
        // cubes; traversing the clothing skeleton here would apply those transforms twice.
        var baked = BakedModelFactory.getForNamespace("dragonmaid").constructGeoModel(
                GeometryTree.fromModel(JsonUtil.GEO_GSON.fromJson(geo, Model.class)));
        var meshes = new HashMap<String, List<GeoCube>>();
        for (GeoBone root : baked.topLevelBones()) collectCubes(root, slots, meshes);
        return Map.copyOf(meshes);
    }

    private static void collectCubes(GeoBone bone, Map<String, Integer> slots, Map<String, List<GeoCube>> result) {
        if (slots.containsKey(bone.getName())) result.put(bone.getName(), List.copyOf(bone.getCubes()));
        for (GeoBone child : bone.getChildBones()) collectCubes(child, slots, result);
    }

    static void validateCube(JsonObject cube, String label) {
        finiteVector(cube.getAsJsonArray("origin"), 3, label + " cube origin");
        JsonArray size = cube.getAsJsonArray("size");
        finiteVector(size, 3, label + " cube size");
        for (JsonElement component : size) require(component.getAsDouble() >= 0, label + " non-negative cube size");
        for (String key : List.of("pivot", "rotation"))
            if (cube.has(key)) finiteVector(cube.getAsJsonArray(key), 3, label + " cube " + key);
        if (cube.has("inflate")) require(Double.isFinite(cube.get("inflate").getAsDouble()), label + " cube inflate");
        JsonElement uv = cube.get("uv");
        require(uv != null, label + " cube UV");
        if (uv.isJsonArray()) {
            JsonArray box = uv.getAsJsonArray();
            finiteVector(box, 2, label + " box UV");
            double u = box.get(0).getAsDouble(), v = box.get(1).getAsDouble();
            double width = Math.floor(size.get(0).getAsDouble());
            double height = Math.floor(size.get(1).getAsDouble());
            double depth = Math.floor(size.get(2).getAsDouble());
            require(u >= 0 && v >= 0 && u + 2 * (width + depth) <= 128 && v + depth + height <= 128, label + " box UV bounds");
        } else {
            JsonObject faces = uv.getAsJsonObject();
            require(!faces.keySet().isEmpty() && Set.of("north", "south", "east", "west", "up", "down").containsAll(faces.keySet()), label + " UV face names");
            for (var face : faces.entrySet()) {
                JsonObject data = face.getValue().getAsJsonObject();
                JsonArray start = data.getAsJsonArray("uv"), extent = data.getAsJsonArray("uv_size");
                finiteVector(start, 2, label + " " + face.getKey() + " UV");
                finiteVector(extent, 2, label + " " + face.getKey() + " UV size");
                for (int axis = 0; axis < 2; axis++) {
                    double a = start.get(axis).getAsDouble(), b = a + extent.get(axis).getAsDouble();
                    require(Math.min(a, b) >= 0 && Math.max(a, b) <= 128, label + " " + face.getKey() + " signed UV bounds");
                }
                if (data.has("uv_rotation")) {
                    double angle = data.get("uv_rotation").getAsDouble();
                    require(angle == 0 || angle == 90 || angle == 180 || angle == 270, label + " UV rotation");
                }
            }
        }
    }

    private static JsonObject read(ResourceManager resources, ResourceLocation location) throws IOException {
        try (var reader = new InputStreamReader(resources.getResourceOrThrow(location).open(), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static void validatePng(ResourceManager resources, ResourceLocation texture, int width, int height) throws IOException {
        try (var stream = resources.getResourceOrThrow(texture).open(); var image = NativeImage.read(stream)) {
            require(image.getWidth() == width && image.getHeight() == height, texture + " PNG must be " + width + "x" + height);
        }
    }

    private static JsonObject object(JsonObject parent, String key) {
        require(parent.has(key) && parent.get(key).isJsonObject(), "object " + key);
        return parent.getAsJsonObject(key);
    }

    private static ResourceLocation location(JsonObject parent, String key) {
        require(parent.has(key) && parent.get(key).isJsonPrimitive(), "resource " + key);
        var location = new ResourceLocation(parent.get(key).getAsString());
        require("dragonmaid".equals(location.getNamespace()), "service resource namespace " + location);
        return location;
    }

    private static void finiteVector(JsonArray actual, int count, String label) {
        require(actual != null && actual.size() == count, label);
        for (JsonElement component : actual) require(Double.isFinite(component.getAsDouble()), label + " finite components");
    }

    private static void requireVector(JsonArray actual, double[] expected, String label) {
        finiteVector(actual, expected.length, label);
        for (int axis = 0; axis < expected.length; axis++)
            require(actual.get(axis).getAsDouble() == expected[axis], label + " canonical existing rig");
    }

    private static void requireString(JsonObject object, String key, String expected) {
        require(object.has(key) && expected.equals(object.get(key).getAsString()), key + " must be " + expected);
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new IllegalArgumentException("Invalid dragon attire: " + detail);
    }

    @Override protected void apply(Snapshot snapshot, ResourceManager resources, ProfilerFiller profiler) {
        current = snapshot;
        ServiceDragonArmorTextures.clearCache();
    }

    public List<GeoCube> forBone(boolean male, String bone) {
        HumanModel model = current.human().get(male);
        return model == null ? List.of() : model.cubes().getOrDefault(bone, List.of());
    }

    List<GeoCube> veil() {
        HumanModel model = current.human().get(false);
        return model == null ? List.of() : model.veil();
    }

    public int slotForBone(String bone) { return current.slots().getOrDefault(bone, 0); }

    public ResourceLocation humanTexture(boolean male) {
        HumanModel model = current.human().get(male);
        if (model == null) throw new IllegalStateException("Missing dragon armor resources: " + contractPath);
        return model.texture();
    }

    public ResourceLocation dragonTexture(EntityDragonBase dragon, int inventorySlot) {
        return dragonTexture(speciesOf(dragon), inventorySlot);
    }

    ResourceLocation humanoidTailTexture(EntityDragonBase dragon) {
        // Humanoid tails share TailArmorMesh's UV islands across species. Single-species
        // outfits can use their authored texture on that shared mesh.
        String species = dragonSpecies.size() == 1 ? dragonSpecies.get(0) : speciesOf(dragon);
        return dragonTexture(species, 4);
    }

    private ResourceLocation dragonTexture(String species, int inventorySlot) {
        if (inventorySlot < 1 || inventorySlot > 4)
            throw new IllegalArgumentException("Dragon armor inventory slot must be 1..4: " + inventorySlot);
        List<ResourceLocation> textures = current.dragon().get(species);
        if (textures == null) throw new IllegalStateException("Missing dragon armor resources for " + species + ": " + contractPath);
        return textures.get(inventorySlot - 1);
    }

    DragonArmorOrnaments.Mesh ornaments(EntityDragonBase dragon) {
        return current.ornaments().get(speciesOf(dragon));
    }

    private static String speciesOf(EntityDragonBase dragon) {
        return dragon instanceof EntityIceDragon ? "ice" : dragon instanceof EntityLightningDragon ? "lightning" : "fire";
    }

    private record Binding(String parent, double x, double y, double z) {}
    private record HumanModel(ResourceLocation texture, Map<String, List<GeoCube>> cubes, List<GeoCube> veil) {}
    record Snapshot(Map<Boolean, HumanModel> human, Map<String, Integer> slots,
                    Map<String, List<ResourceLocation>> dragon, Map<String, DragonArmorOrnaments.Mesh> ornaments) {
        static final Snapshot EMPTY = new Snapshot(Map.of(), Map.of(), Map.of(), Map.of());
    }
}
