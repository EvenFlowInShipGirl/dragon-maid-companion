package com.example.dragonmaid.client;

import com.example.dragonmaid.item.DragonBloodBladeItem;
import com.example.dragonmaid.item.DragonsteelBladeItem;
import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.SpecialWeapons;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.util.RenderUtils;
import org.joml.Vector3f;
import org.joml.Vector4f;

final class KatanaSheathLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation DRAGONBONE_KATANA = new ResourceLocation(DragonMaid.MODID, "dragonbone_katana");
    // Match the third-person scale in companion_katana_handheld.json.
    static final float THIRD_PERSON_SCALE = 1.0625F;

    enum Style {
        STANDARD("katana_sheath", .3F),
        // The 32-pixel sheath mouth is at (10.5, 21.5). Keep the authored 4.6-pixel diagonal from grip to mouth.
        DRAGONBONE("dragonbone_katana_sheath", .315625F),
        DRAGONSTEEL_FIRE("dragonsteel_fire_katana_sheath", 10F / 32),
        DRAGONSTEEL_ICE("dragonsteel_ice_katana_sheath", 10F / 32),
        DRAGONSTEEL_LIGHTNING("dragonsteel_lightning_katana_sheath", 10F / 32);

        final ResourceLocation model;
        final RenderType type;
        final float gripOffset;

        Style(String asset, float gripOffset) {
            this.model = new ResourceLocation(DragonMaid.MODID, "geo/" + asset + ".geo.json");
            this.type = RenderType.entityCutoutNoCull(new ResourceLocation(DragonMaid.MODID, "textures/item/" + asset + ".png"));
            this.gripOffset = gripOffset;
        }
    }

    static Style style(ItemStack weapon) {
        var id = ForgeRegistries.ITEMS.getKey(weapon.getItem());
        if (weapon.getItem() instanceof DragonsteelBladeItem && id != null && DragonMaid.MODID.equals(id.getNamespace())) {
            return switch (id.getPath()) {
                case "dragonsteel_fire_katana" -> Style.DRAGONSTEEL_FIRE;
                case "dragonsteel_ice_katana" -> Style.DRAGONSTEEL_ICE;
                case "dragonsteel_lightning_katana" -> Style.DRAGONSTEEL_LIGHTNING;
                default -> Style.STANDARD;
            };
        }
        if (weapon.getItem() instanceof DragonBloodBladeItem
                || DRAGONBONE_KATANA.equals(id)) return Style.DRAGONBONE;
        return Style.STANDARD;
    }

    static float gripOffset(ItemStack weapon) {
        return style(weapon).gripOffset;
    }

    KatanaSheathLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
            float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float headYaw, float headPitch) {
        if (player.isInvisible()) return;
        ItemStack weapon = player.getMainHandItem();
        boolean mainHand = SpecialWeapons.isKatana(weapon);
        if (!mainHand) {
            weapon = player.getOffhandItem();
            if (!SpecialWeapons.isKatana(weapon)) return;
        }
        boolean rightHip = mainHand && player.getMainArm() == HumanoidArm.LEFT;
        pose.pushPose();
        try {
            mountOnPlayer(pose, getParentModel(), rightHip, PlayerKatanaGrip.sheathTilt(getParentModel(), player));
            renderModel(pose, buffers, light, LivingEntityRenderer.getOverlayCoords(player, 0), style(weapon));
        } finally {
            pose.popPose();
        }
    }

    static void mountOnPlayer(PoseStack pose, PlayerModel<?> model, boolean rightHip, float tilt) {
        (rightHip ? model.rightLeg : model.leftLeg).translateAndRotate(pose);
        // The supporting hand lifts the sheath and rolls its mouth forward to meet the grip.
        pose.translate(0, -tilt / 256F, -tilt / 144F);
        pose.scale(rightHip ? 1 : -1, -1, 1);
        mount(pose, -3.0, tilt);
    }

    /** Draw the independent prop at the animated left-leg pivot. Offsets follow the V7 mount data. */
    static void renderMounted(PoseStack pose, MultiBufferSource buffers, int light, int overlay, double offsetX, Style style) {
        mount(pose, offsetX, 0);
        renderModel(pose, buffers, light, overlay, style);
    }

    private static void mount(PoseStack pose, double offsetX, float tilt) {
        pose.translate(offsetX / 16, -.4 / 16, 0);
        pose.mulPose(Axis.XP.rotationDegrees(-30));
        if (tilt != 0) pose.mulPose(Axis.ZP.rotationDegrees(-tilt));
        pose.scale(THIRD_PERSON_SCALE, THIRD_PERSON_SCALE, THIRD_PERSON_SCALE);
    }

    static void renderModel(PoseStack pose, MultiBufferSource buffers, int light, int overlay, Style style) {
        var model = GeckoLibCache.getBakedModels().get(style.model);
        if (model == null) return;
        var vertices = buffers.getBuffer(style.type);
        var normal = new Vector3f();
        var point = new Vector4f();
        var base = pose.last();
        pose.pushPose();
        try {
            var matrix = pose.last();
            GeoCube previous = null;
            for (var root : model.topLevelBones()) for (var cube : root.getCubes()) {
                // The bone sheath's pixel cubes share their pivot and orientation.
                if (previous == null || !previous.rotation().equals(cube.rotation()) || !previous.pivot().equals(cube.pivot())) {
                    matrix.pose().set(base.pose());
                    matrix.normal().set(base.normal());
                    RenderUtils.translateToPivotPoint(pose, cube);
                    RenderUtils.rotateMatrixAroundCube(pose, cube);
                    RenderUtils.translateAwayFromPivotPoint(pose, cube);
                }
                previous = cube;
                for (var quad : cube.quads()) {
                    if (quad == null) continue;
                    matrix.normal().transform(normal.set(quad.normal())).normalize();
                    for (var vertex : quad.vertices()) {
                        var position = vertex.position();
                        matrix.pose().transform(point.set(position.x(), position.y(), position.z(), 1));
                        vertices.vertex(point.x, point.y, point.z, 1, 1, 1, 1, vertex.texU(), vertex.texV(),
                                overlay, light, normal.x, normal.y, normal.z);
                    }
                }
            }
        } finally {
            pose.popPose();
        }
    }
}
