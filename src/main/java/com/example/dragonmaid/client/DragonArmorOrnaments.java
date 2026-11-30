package com.example.dragonmaid.client;

import com.example.dragonmaid.item.ServiceDragonArmorItem;
import com.github.alexthe666.citadel.client.model.AdvancedEntityModel;
import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.github.alexthe666.citadel.client.model.TabulaModel;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;
import software.bernie.geckolib.util.RenderUtils;

/** Attached geometry uses the live IAF skeleton and its existing render scale. */
public final class DragonArmorOrnaments {
    private DragonArmorOrnaments() {}

    static Mesh bake(JsonObject source, ResourceLocation texture) {
        var geometry = source.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        var description = geometry.getAsJsonObject("description");
        if (description.get("texture_width").getAsInt() != 128 || description.get("texture_height").getAsInt() != 128)
            throw new IllegalArgumentException("Dragon armor ornament UVs must use a 128x128 texture: " + texture);
        for (JsonElement entry : geometry.getAsJsonArray("bones")) {
            var bone = entry.getAsJsonObject();
            if (!bone.has("cubes")) continue;
            for (JsonElement cube : bone.getAsJsonArray("cubes"))
                ServiceArmorResources.validateCube(cube.getAsJsonObject(), texture.toString());
        }

        var baked = BakedModelFactory.getForNamespace("dragonmaid").constructGeoModel(
                GeometryTree.fromModel(JsonUtil.GEO_GSON.fromJson(source, Model.class)));
        var head = new ArrayList<Attachment>();
        var body = new ArrayList<Attachment>();
        for (GeoBone root : baked.topLevelBones()) collect(root, head, body);
        return new Mesh(texture, List.copyOf(head), List.copyOf(body));
    }

    private static void collect(GeoBone bone, List<Attachment> head, List<Attachment> body) {
        if (!bone.getCubes().isEmpty()) {
            var faces = new ArrayList<Face>();
            var local = new PoseStack();
            for (var cube : bone.getCubes()) {
                local.pushPose();
                RenderUtils.translateToPivotPoint(local, cube);
                RenderUtils.rotateMatrixAroundCube(local, cube);
                RenderUtils.translateAwayFromPivotPoint(local, cube);
                for (var quad : cube.quads()) {
                    if (quad == null) continue;
                    var normal = local.last().normal().transform(new Vector3f(quad.normal()));
                    RenderUtils.fixInvertedFlatCube(cube, normal);
                    var vertices = new GeoVertex[quad.vertices().length];
                    for (int i = 0; i < vertices.length; i++) {
                        var vertex = quad.vertices()[i];
                        var point = local.last().pose().transformPosition(new Vector3f(vertex.position()));
                        // Gecko's X/Y are opposite to Citadel's. Center on the exported bone
                        // pivot and retain each vertex's signed face UV from the original GEO.
                        point.set(-point.x + bone.getPivotX() / 16, -point.y + bone.getPivotY() / 16,
                                point.z - bone.getPivotZ() / 16);
                        vertices[i] = new GeoVertex(point, vertex.texU(), vertex.texV());
                    }
                    faces.add(new Face(vertices, normal.set(-normal.x, -normal.y, normal.z)));
                }
                local.popPose();
            }
            List<Attachment> slot = switch (bone.getName()) {
                case "Head", "HornL", "HornR" -> head;
                case "BodyUpper", "BodyLower", "armL1", "armL2", "armR1", "armR2",
                        "WingExistingPositiveX1", "WingExistingPositiveX2" -> body;
                default -> throw new IllegalArgumentException("Unknown dragon armor ornament bone: " + bone.getName());
            };
            slot.add(new Attachment(bone.getName(), List.copyOf(faces)));
        }
        for (GeoBone child : bone.getChildBones()) collect(child, head, body);
    }

    public static void render(EntityDragonBase dragon, AdvancedEntityModel<EntityDragonBase> model,
                              PoseStack pose, MultiBufferSource buffers, int light) {
        if (!(model instanceof TabulaModel tabula) || dragon.isInvisible()) return;
        renderSlot(dragon, tabula, EquipmentSlot.HEAD, pose, buffers, light);
        renderSlot(dragon, tabula, EquipmentSlot.LEGS, pose, buffers, light);
    }

    private static void renderSlot(EntityDragonBase dragon, TabulaModel model, EquipmentSlot slot,
                                   PoseStack pose, MultiBufferSource buffers, int light) {
        var style = ServiceDragonArmorItem.styleOf(dragon.getItemBySlot(slot), dragon);
        if (style == null) return;
        var mesh = ServiceArmorResources.of(style).ornaments(dragon);
        if (mesh == null) return;
        var attachments = slot == EquipmentSlot.HEAD ? mesh.head() : mesh.body();
        if (attachments.isEmpty()) return;
        var consumer = buffers.getBuffer(RenderType.entityCutoutNoCull(mesh.texture()));
        for (Attachment attachment : attachments) {
            var bone = resolveBone(model, attachment.bone(), dragon instanceof EntityLightningDragon);
            if (bone == null) continue;
            pose.pushPose();
            try {
                if (applyBonePose(pose, bone, false)) draw(attachment, pose.last(), consumer, light);
            } finally {
                pose.popPose();
            }
        }
    }

    private static AdvancedModelBox resolveBone(TabulaModel model, String name, boolean lightning) {
        if (!lightning) return model.getCube(name);
        // Lightning's Tabula file repeats armL1/armL2 on both sides. The name map
        // retains only one copy. Resolve the two arms through the actual hierarchy.
        return switch (name) {
            case "armL1" -> lightningArm(model, true);
            case "armL2" -> lightningForewing(lightningArm(model, true));
            case "WingExistingPositiveX1" -> lightningArm(model, false);
            case "WingExistingPositiveX2" -> lightningForewing(lightningArm(model, false));
            default -> model.getCube(name);
        };
    }

    private static AdvancedModelBox lightningArm(TabulaModel model, boolean positive) {
        var body = model.getCube("BodyUpper");
        if (body == null) return null;
        for (var child : body.childModels) {
            if (child instanceof AdvancedModelBox arm && (positive ? arm.defaultPositionX > 0 : arm.defaultPositionX < 0)
                    && ("armL1".equals(arm.boxName) || "armR1".equals(arm.boxName))) return arm;
        }
        return null;
    }

    private static AdvancedModelBox lightningForewing(AdvancedModelBox arm) {
        if (arm == null) return null;
        for (var child : arm.childModels) {
            if (child instanceof AdvancedModelBox wing && ("armL2".equals(wing.boxName) || "armR2".equals(wing.boxName)))
                return wing;
        }
        return null;
    }

    private static boolean applyBonePose(PoseStack pose, AdvancedModelBox bone, boolean parent) {
        if (!bone.showModel || bone.getParent() != null && !applyBonePose(pose, bone.getParent(), true)) return false;
        bone.translateAndRotate(pose);
        if (parent && !bone.scaleChildren)
            pose.scale(1 / Math.max(bone.scaleX, .0001F), 1 / Math.max(bone.scaleY, .0001F), 1 / Math.max(bone.scaleZ, .0001F));
        return true;
    }

    private static void draw(Attachment attachment, PoseStack.Pose pose, VertexConsumer consumer, int light) {
        for (Face face : attachment.faces()) {
            var normal = face.normal();
            for (GeoVertex vertex : face.vertices()) {
                var point = vertex.position();
                consumer.vertex(pose.pose(), point.x, point.y, point.z).color(255, 255, 255, 255)
                        .uv(vertex.texU(), vertex.texV()).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                        .normal(pose.normal(), normal.x, normal.y, normal.z).endVertex();
            }
        }
    }

    record Mesh(ResourceLocation texture, List<Attachment> head, List<Attachment> body) {}
    private record Attachment(String bone, List<Face> faces) {}
    private record Face(GeoVertex[] vertices, Vector3f normal) {}
}
