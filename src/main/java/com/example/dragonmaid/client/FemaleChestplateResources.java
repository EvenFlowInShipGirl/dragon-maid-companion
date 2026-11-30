package com.example.dragonmaid.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/** Optional front addition only. Absent new contract means unchanged closed male-derived torso. */
final class FemaleChestplateResources extends SimplePreparableReloadListener<FemaleChestplateMesh> {
    static final FemaleChestplateResources INSTANCE = new FemaleChestplateResources();
    static final ResourceLocation CONTRACT = new ResourceLocation("dragonmaid", "armor/female_chestplate_male_base_front_contract.json");
    static final ResourceLocation GEOMETRY = new ResourceLocation("dragonmaid", "geo/female_chestplate_male_base_front.geo.json");
    static final ResourceLocation UV_PROFILES = new ResourceLocation("dragonmaid", "armor/female_chestplate_male_base_front_uv.json");
    private volatile FemaleChestplateMesh current;

    @Override protected FemaleChestplateMesh prepare(ResourceManager resources, ProfilerFiller profiler) {
        // Rejected V1/V2 resources have no place in this new contract. No art is fabricated here.
        if (resources.getResource(CONTRACT).isEmpty()) return null;
        var contract = read(resources, CONTRACT, null);
        validateContract(contract);
        return FemaleChestplateMesh.load(read(resources, GEOMETRY, contract.get("geometry_sha256").getAsString()),
                read(resources, UV_PROFILES, contract.get("uv_sha256").getAsString()));
    }

    static void validateContract(JsonObject contract) {
        requireString(contract, "schema", "dragonmaid.chestplate.male-base-front.v1");
        requireString(contract, "render_mode", "additive_front");
        requireString(contract, "torso_source", "existing_male_body");
        require(contract.has("retain_existing_body") && contract.get("retain_existing_body").getAsBoolean(), "complete existing body retained");
        require(contract.has("body_inventory_slot") && contract.get("body_inventory_slot").getAsInt() == 3, "body slot 3");
        require(contract.has("shoulder_inventory_slot") && contract.get("shoulder_inventory_slot").getAsInt() == 2, "shoulder slot 2");
        require(contract.has("no_shoulders") && contract.get("no_shoulders").getAsBoolean(), "no shoulder addition");
        requireString(contract, "geometry", GEOMETRY.toString());
        requireString(contract, "uv_profiles", UV_PROFILES.toString());
        for (String field : new String[]{"geometry_sha256", "uv_sha256"})
            require(contract.has(field) && contract.get(field).getAsString().matches("(?i)[0-9a-f]{64}"), field);
    }

    private static void requireString(JsonObject contract, String field, String expected) {
        require(contract.has(field) && expected.equals(contract.get(field).getAsString()), field);
    }

    private static void require(boolean valid, String field) {
        if (!valid) throw new IllegalArgumentException("Invalid male-base chest-front contract: " + field);
    }

    private static JsonObject read(ResourceManager resources, ResourceLocation location, String expectedHash) {
        try (var stream = resources.getResourceOrThrow(location).open()) {
            byte[] data = stream.readAllBytes();
            if (expectedHash != null) {
                String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
                require(hash.equalsIgnoreCase(expectedHash), "paired resource hash " + location);
            }
            return JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (java.io.IOException | NoSuchAlgorithmException error) {
            throw new IllegalStateException("Cannot load male-base chest-front " + location, error);
        }
    }

    @Override protected void apply(FemaleChestplateMesh mesh, ResourceManager resources, ProfilerFiller profiler) {
        current = mesh;
    }

    FemaleChestplateMesh forEquipment(boolean male, int slot, String bone, FemaleChestplateMaterial material) {
        return !male && slot == 3 && "Body".equals(bone) && material != null ? current : null;
    }
}
