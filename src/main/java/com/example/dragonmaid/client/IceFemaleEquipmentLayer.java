package com.example.dragonmaid.client;

import com.example.dragonmaid.item.ServiceDragonArmorItem;
import com.example.dragonmaid.combat.SpecialWeapons;
import com.github.alexthe666.iceandfire.client.model.ModelTideTrident;
import com.github.alexthe666.iceandfire.client.render.entity.RenderTideTrident;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.TridentModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.example.dragonmaid.accessory.DragonHands;
import com.mojang.math.Axis;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtils;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Bone-bound equipment; IAF silver/copper models replace their former placeholders. */
final class IceFemaleEquipmentLayer extends GeoRenderLayer<IceFemaleAnimatable> {
    private record Piece(int slot, ModelPart model) {}
    private final IceFemaleRenderer parent;
    private final ItemInHandRenderer items;
    private final ItemRenderer itemModels;
    private final PoseStack katanaTransform = new PoseStack();
    private final Vector3f katanaGrip = new Vector3f();
    private final TridentModel trident;
    private final ModelTideTrident tideTrident = new ModelTideTrident();
    private final Map<String, Piece> armor = new HashMap<>();
    private final Map<String, ArticulatedArmorMesh> legArmor = LegArmorMesh.vanilla();
    private final Map<NativeMetalArmor, NativeMetalEquipment> nativeArmor = new java.util.EnumMap<>(NativeMetalArmor.class);

    IceFemaleEquipmentLayer(IceFemaleRenderer parent, EntityRendererProvider.Context context) {
        super(parent);
        this.parent = parent;
        items = context.getItemInHandRenderer();
        itemModels = context.getItemRenderer();
        trident = new TridentModel(context.bakeLayer(ModelLayers.TRIDENT));
        piece("Head", 1, 0, 0, -4, -8, -4, 8, 8, 8);
        piece("Body", 3, 16, 16, -4, 0, -2, 8, 12, 4);
        piece("Right Arm", 2, 40, 16, -2, -2, -2, 3, 6, 4);
        piece("Left Arm", 2, 40, 16, -1, -2, -2, 3, 6, 4);
        for (String side : new String[]{"right", "left"}) {
            piece("arm_lower_" + side, 2, 40, 22, -1.5F, 0, -2, 3, 4, 4);
            piece("hand_" + side, 2, 40, 26, -1.5F, 0, -2, 3, 2, 4);
        }
        legArmor.keySet().forEach(bone -> armor.put(bone, new Piece(4, null)));
    }

    private void piece(String bone, int slot, int u, int v, float x, float y, float z, int w, int h, int d) {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("piece", CubeListBuilder.create().texOffs(u, v)
                .addBox(x, y, z, w, h, d, new CubeDeformation(0.6F)), PartPose.ZERO);
        armor.put(bone, new Piece(slot, LayerDefinition.create(mesh, 64, 32).bakeRoot().getChild("piece")));
    }

    private void renderTrident(PoseStack pose, MultiBufferSource buffers, int light, ItemStack stack, float slide) {
        boolean vanilla = stack.is(Items.TRIDENT);
        // Both native meshes point toward -Y. Anchor the palm to the same area of each shaft as the player.
        pose.translate(0, -1.5 / 16, (slide - (vanilla ? 12 : 15)) / 16.0);
        pose.mulPose(Axis.XP.rotationDegrees(90));
        var type = vanilla ? trident.renderType(TridentModel.TEXTURE) : RenderType.entityCutoutNoCull(RenderTideTrident.TRIDENT);
        var foil = ItemRenderer.getFoilBufferDirect(buffers, type, false, stack.hasFoil());
        if (vanilla) trident.renderToBuffer(pose, foil, light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        else tideTrident.renderToBuffer(pose, foil, light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
    }

    private void renderKatana(EntityDragonBase dragon, ItemStack held, boolean left, PoseStack pose,
            MultiBufferSource buffers, int light) {
        var display = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        var model = itemModels.getModel(held, dragon.level(), dragon, dragon.getId() + display.ordinal());
        float offset = KatanaSheathLayer.gripOffset(held);
        // The authored grip is on the handle, toward the lower-left of the item sprite.
        katanaTransform.setIdentity();
        model.getTransforms().getTransform(display).apply(left, katanaTransform);
        katanaTransform.last().pose().transformPosition(katanaGrip.set(-offset, -offset, 0));
        pose.translate(-katanaGrip.x, -katanaGrip.y, -katanaGrip.z);
        itemModels.render(held, display, left, pose, buffers, light, OverlayTexture.NO_OVERLAY, model);
    }

    @Override public void renderForBone(PoseStack pose, IceFemaleAnimatable animatable, GeoBone bone,
            RenderType renderType, MultiBufferSource buffers, VertexConsumer vertices, float partial,
            int light, int overlay) {
        EntityDragonBase dragon = parent.getCurrentEntity();
        if (dragon.isInvisible()) return;
        var model = (IceFemaleModel) getGeoModel();
        if (!bone.isHidden() && bone.getName().equals("Left Leg")) {
            ItemStack blade = DragonHands.availableMainHand(dragon);
            if (SpecialWeapons.isKatana(blade)) {
                pose.pushPose();
                try {
                    RenderUtils.translateToPivotPoint(pose, bone);
                    KatanaSheathLayer.renderMounted(pose, buffers, light, overlay, -3.3, KatanaSheathLayer.style(blade));
                } finally {
                    pose.popPose();
                    buffers.getBuffer(renderType);
                }
            }
        }
        if (!bone.isHidden() && (bone.getName().equals("hand_right") || bone.getName().equals("hand_left"))
                && !model.heldItemsStowed()) {
            boolean left = bone.getName().equals("hand_left");
            ItemStack held = left ? model.tridentPose() ? ItemStack.EMPTY : DragonHands.offHand(dragon)
                    : DragonHands.availableMainHand(dragon);
            if (!left && model.airTridentReleased() && SpecialWeapons.isTrident(held)) held = ItemStack.EMPTY;
            if (!held.isEmpty()) {
                pose.pushPose();
                try {
                    // Shared melee contract: the grip is 1.5 model units below the animated hand pivot.
                    RenderUtils.translateToPivotPoint(pose, bone);
                    if (!left && (held.is(Items.TRIDENT) || held.is(IafItemRegistry.TIDE_TRIDENT.get()))) {
                        renderTrident(pose, buffers, light, held, model.airTridentPose() ? model.tridentGripZ() : 0);
                    } else {
                        double slide = !left && model.tridentPose() && SpecialWeapons.isTrident(held) ? model.tridentGripZ() / 16 : 0;
                        pose.translate(0, -1.5 / 16, slide);
                        pose.mulPose(Axis.XP.rotationDegrees(left ? -90 : -80));
                        if (SpecialWeapons.isKatana(held)) renderKatana(dragon, held, left, pose, buffers, light);
                        else items.renderItem(dragon, held, left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                                : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, left, pose, buffers, light);
                    }
                } finally {
                    pose.popPose();
                    buffers.getBuffer(renderType);
                }
            }
        }
        Piece piece = armor.get(bone.getName());
        if (piece != null && dragon.dragonInventory != null) {
            var stack = dragon.dragonInventory.getItem(piece.slot());
            if (!stack.isEmpty()) {
                if (piece.slot() == 1 && !dragon.isMale() && !bone.isHidden()
                        && ServiceDragonArmorItem.styleOf(stack) == ServiceDragonArmorItem.Style.XIA)
                    parent.queueVeil(pose, bone);
                if (!parent.queueArmor(pose, bone, false)) {
                    try { drawArmor(pose, bone, buffers, light); }
                    finally { buffers.getBuffer(renderType); }
                }
            }
        }
        if (bone.getName().equals("Body") && dragon.getOffhandItem().getItem() instanceof BannerItem) {
            pose.pushPose();
            try {
                RenderUtils.translateToPivotPoint(pose, bone);
                pose.scale(-1, -1, 1);
                CustomHeadLayer.translateToHead(pose, false);
                items.renderItem(dragon, dragon.getOffhandItem(), ItemDisplayContext.HEAD, false, pose, buffers, light);
            } finally {
                pose.popPose();
                buffers.getBuffer(renderType);
            }
        }
    }

    void drawArmor(PoseStack pose, GeoBone bone, MultiBufferSource buffers, int light) {
        var dragon = parent.getCurrentEntity();
        Piece piece = armor.get(bone.getName());
        ItemStack stack = dragon.dragonInventory.getItem(piece.slot());
        pose.pushPose();
        try {
            var style = ServiceDragonArmorItem.styleOf(stack);
            if (style != null) {
                if (bone.isHidden()) return;
                var resources = ServiceArmorResources.of(style);
                if (resources.slotForBone(bone.getName()) != piece.slot())
                    throw new IllegalStateException("Dragon attire slot mismatch: " + bone.getName());
                var texture = ServiceDragonArmorTextures.dyedTexture(resources.humanTexture(dragon.isMale()), stack);
                var armorBuffer = buffers.getBuffer(RenderType.armorCutoutNoCull(texture));
                // The existing character already applied the final bone and stage transforms.
                // Render own cubes only; do not replay the garment's duplicate skeleton.
                drawAttire(pose, resources.forBone(dragon.isMale(), bone.getName()), armorBuffer, light);
                return;
            }
            var material = piece.slot() == 3 ? FemaleChestplateMaterial.of(stack) : null;
            var shell = FemaleChestplateResources.INSTANCE.forEquipment(dragon.isMale(),
                    piece.slot(), bone.getName(), material);
            if (shell != null) {
                // Already in the character's final Body matrix: cube transforms were baked once.
                shell.render(pose, buffers.getBuffer(RenderType.armorCutoutNoCull(material.texture)), light, material);
            }
            // GeoRenderLayer is called in the bone's transformed space, away from its pivot.
            // Only the native ModelPart pieces use this coordinate conversion here.
            RenderUtils.translateToPivotPoint(pose, bone);
            pose.scale(-1, -1, 1);
            if (!stack.isEmpty()) {
                NativeMetalArmor metal = NativeMetalArmor.of(stack);
                // Retain the complete current male-derived Body, including sides/back/bottom
                // and silver robe children. The new asset is a chest-front addition only.
                if (metal != null) {
                    nativeArmor.computeIfAbsent(metal, NativeMetalEquipment::new).render(bone.getName(), pose,
                            buffers.getBuffer(RenderType.armorCutoutNoCull(metal.texture(piece.slot(), bone.getName()))), light);
                } else if (!dragon.isMale() && piece.slot() == 3
                        && FemaleChestplateMaterial.of(stack) != null) {
                    var armorBuffer = buffers.getBuffer(RenderType.armorCutoutNoCull(material.texture));
                    // Draw the original closed torso whether or not the front addition is loaded.
                    piece.model().render(pose, armorBuffer, light, OverlayTexture.NO_OVERLAY,
                            material.red, material.green, material.blue, 1);
                } else {
                    ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
                    String name = key == null ? "" : key.getPath();
                    String legacyMaterial = name.contains("gold") ? "gold" : name.contains("diamond") ? "diamond"
                            : name.contains("dragonsteel") ? "netherite" : "iron";
                    float red = 1, green = 1, blue = 1;
                    if (name.contains("fire")) { green = 0.55F; blue = 0.4F; }
                    else if (name.contains("ice")) { red = 0.55F; green = 0.8F; }
                    else if (name.contains("lightning")) green = 0.6F;
                    int textureLayer = piece.slot() == 4 ? LegArmorMesh.textureLayer(bone.getName()) : 1;
                    var armorBuffer = buffers.getBuffer(RenderType.armorCutoutNoCull(new ResourceLocation("minecraft",
                            "textures/models/armor/" + legacyMaterial + "_layer_" + textureLayer + ".png")));
                    if (piece.slot() == 4) {
                        legArmor.get(bone.getName()).render(pose, armorBuffer, light, red, green, blue);
                    } else {
                        piece.model().render(pose, armorBuffer, light, OverlayTexture.NO_OVERLAY, red, green, blue, 1);
                    }
                }
            }
        } finally {
            pose.popPose();
        }
    }

    void drawVeil(PoseStack pose, MultiBufferSource buffers, int light) {
        var resources = ServiceArmorResources.of(ServiceDragonArmorItem.Style.XIA);
        var veil = resources.veil();
        if (!veil.isEmpty())
            drawAttire(pose, veil, buffers.getBuffer(RenderType.entityTranslucent(resources.humanTexture(false))), light);
    }

    private void drawAttire(PoseStack pose, List<GeoCube> cubes, VertexConsumer vertices, int light) {
        for (var cube : cubes) {
            pose.pushPose();
            try {
                parent.renderCube(pose, cube, vertices, light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
            } finally {
                pose.popPose();
            }
        }
    }
}
