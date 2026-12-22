package com.example.dragonmaid.client;

import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.LoggerFactory;

/** A bad/missing/mismatched pair falls back to both original wings, including after resource reload. */
final class ContinuousWingResources extends SimplePreparableReloadListener<Map<ResourceLocation,ContinuousWingMesh>> {
    static final ContinuousWingResources INSTANCE=new ContinuousWingResources();
    private volatile Map<ResourceLocation,ContinuousWingMesh> meshes=Map.of();
    @Override protected Map<ResourceLocation,ContinuousWingMesh> prepare(ResourceManager resources,ProfilerFiller profiler) {
        var result=new HashMap<ResourceLocation,ContinuousWingMesh>();
        for(String species:List.of("ice","fire","lightning"))for(String sex:List.of("female","male"))for(int stage=3;stage<=5;stage++) {
            var location=new ResourceLocation("dragonmaid","wing_membranes/"+species+"_"+sex+"_"+stage+".json");
            if(resources.getResource(location).isEmpty())continue;
            try(var input=resources.getResourceOrThrow(location).open()) {
                var mesh=ContinuousWingMesh.parse(JsonParser.parseString(new String(input.readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject());
                String model=stage>3?"dragon_"+species+"_"+sex+"_stage"+stage:species.equals("ice")&&sex.equals("female")?"dragon_female.sleep":"dragon_"+species+"_"+sex;
                ContinuousWingMesh.require(mesh.id.equals(species+"_"+sex+"_"+stage)&&mesh.model.equals(new ResourceLocation("dragonmaid","geo/"+model+".geo.json")),"model identity");
                try(var geometry=resources.getResourceOrThrow(mesh.model).open()) {
                    String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(geometry.readAllBytes()));
                    ContinuousWingMesh.require(hash.equals(mesh.modelHash),"model resource changed");
                }
                result.put(mesh.model,mesh);
            } catch(Exception error) {LoggerFactory.getLogger("DragonMaidWings").warn("Keeping original wings for {}: {}",location,error.toString());}
        }
        // Some shapes share a GEO but not the membrane's UV/anchors. Bind by profile location.
        for (var entry:resources.listResources("wing_membranes/appearance",id ->
                id.getNamespace().equals("dragonmaid") && id.getPath().endsWith(".json")).entrySet()) {
            var location=entry.getKey();
            try(var input=entry.getValue().openAsReader()) {
                // Native swept V4 has a single painted web per panel. Keep both windings, but
                // sample the painted UV for both sides instead of the transparent reverse strip.
                boolean shared=location.getPath().matches("wing_membranes/appearance/native_(ice|fire|lightning)_[345]\\.json");
                var mesh=ContinuousWingMesh.parse(JsonParser.parseReader(input).getAsJsonObject(),shared);
                ContinuousWingMesh.require(location.getPath().equals("wing_membranes/appearance/"+mesh.id+".json"),"profile identity");
                try(var geometry=resources.getResourceOrThrow(mesh.model).open()) {
                    String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(geometry.readAllBytes()));
                    ContinuousWingMesh.require(hash.equals(mesh.modelHash),"model resource changed");
                }
                result.put(location,mesh);
            } catch(Exception error) {LoggerFactory.getLogger("DragonMaidWings").warn("Keeping original wings for {}: {}",location,error.toString());}
        }
        return Map.copyOf(result);
    }
    @Override protected void apply(Map<ResourceLocation,ContinuousWingMesh> prepared,ResourceManager resources,ProfilerFiller profiler) {meshes=prepared;ContinuousWingRenderType.clear();}
    ContinuousWingMesh get(ResourceLocation model) {return meshes.get(model);}
}
