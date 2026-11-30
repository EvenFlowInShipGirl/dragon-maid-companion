package com.example.dragonmaid.client;

import com.example.dragonmaid.combat.SpecialWeapons;
import com.example.dragonmaid.item.DragonsteelBladeItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Retarget the sheath and blade to the rigid arms on the vanilla player model. */
public final class PlayerKatanaGrip {
    private static final float SHEATH_TILT = 23F;
    private static final float HAND_HEIGHT = 10.5F / 16;
    private static final float SUPPORT_GRIP_SPACING = 2.6F / 16;
    private static final float GRIP_TO_MOUTH = 2.4F / 16;
    private static final float READY_SHOULDER_ADVANCE = 3F;
    private static final float SHEATH_INSERTION = .125F / 16;
    private static final float DRAGONSTEEL_SHEATH_INSERTION = .35F / 16;
    private static final float SHEATHED_WIDTH = .72F;
    private static final float SHEATHED_THICKNESS = .30F;
    // The vanilla item's diagonal sprite is longer than the authored sheath.
    private static final float SHEATHED_LENGTH = .80F;
    // The dragonsteel sheath fits the full blade. Its mouth is 6.25 pixels up the diagonal from the grip.
    private static final float DRAGONSTEEL_GRIP_TO_MOUTH = 6.25F * Mth.SQRT_OF_TWO / 32 * KatanaSheathLayer.THIRD_PERSON_SCALE;
    // Roll around the sprite's hilt-to-tip diagonal without moving the tip or either grip point.
    private static final Quaternionf KATANA_EDGE_FLIP = new Quaternionf()
            .rotationAxis(Mth.PI, Mth.SQRT_OF_TWO / 2, Mth.SQRT_OF_TWO / 2, 0);
    private static final PoseStack MODEL_SPACE = new PoseStack();
    private static final float[] ARM_ROTATION = new float[3];
    private static UUID wearer;
    private static PlayerModel<?> wearerModel;
    private static Blade blade;
    private static float sheathTilt;

    private PlayerKatanaGrip() {}

    static void clear() {
        wearer = null;
        wearerModel = null;
        blade = null;
    }

    static float sheathTilt(PlayerModel<?> model, AbstractClientPlayer player) {
        return wearerModel == model && player.getUUID().equals(wearer) ? sheathTilt : 0;
    }

    static void hold(PlayerModel<?> model, AbstractClientPlayer player, ModelPart main, ModelPart support) {
        use(model, player, restingGrip(model, player, main, support, 1), 0);
    }

    static void charge(PlayerModel<?> model, AbstractClientPlayer player, ModelPart main, ModelPart support, float weight) {
        float tilt = SHEATH_TILT * weight;
        var mount = mount(model, player, tilt);
        var sheathed = mount.blade(0);
        var grip = weight < 1 ? restingGrip(model, player, main, support, 1 - weight).blend(sheathed, weight) : sheathed;
        reachSheath(main, support, sheathed.grip, mount.mouth, weight);
        use(model, player, grip, tilt);
    }

    static void draw(PlayerModel<?> model, AbstractClientPlayer player, ModelPart main, ModelPart support,
            float tick, float cutEnd, float finish, float pitch) {
        float leavingSheath = PlayerKatanaPose.ease((tick - 2.5F) / 5F);
        float tilt = SHEATH_TILT * (1 - leavingSheath);
        var mount = mount(model, player, tilt);
        var withdrawn = mount.blade(.18F * PlayerKatanaPose.ease(tick / 3.5F));
        float side = player.getMainArm() == HumanoidArm.RIGHT ? 1F : -1F;
        float sweep = PlayerKatanaPose.ease((tick - 3.5F) / 6F);
        float angle = Mth.lerp(sweep, .35F, 2.7F);
        var tip = new Vector3f(side * Mth.cos(angle), -.10F, -Mth.sin(angle)).rotateX(pitch);
        // Follow the sweep with the cutting edge, which is on the lower-right side of the sprite.
        var edge = new Vector3f(-side * Mth.sin(angle), 0, -Mth.cos(angle)).rotateX(pitch);
        var cutting = new Blade(palm(main), orientation(tip, edge), 1, 0);
        var grip = leavingSheath < 1 ? withdrawn.blend(cutting, leavingSheath) : cutting;
        if (leavingSheath < 1) {
            reachSheath(main, support, grip.grip, mount.mouth, 1 - leavingSheath);
        }
        if (tick >= cutEnd) {
            float settle = PlayerKatanaPose.ease((tick - cutEnd) / (finish - cutEnd));
            grip = grip.blend(restingGrip(model, player, main, support, settle), settle);
        }
        use(model, player, grip, tilt);
    }

    private static void use(PlayerModel<?> model, AbstractClientPlayer player, Blade grip, float tilt) {
        wearer = player.getUUID();
        wearerModel = model;
        blade = grip;
        sheathTilt = tilt;
    }

    private static Mount mount(PlayerModel<?> model, AbstractClientPlayer player, float tilt) {
        MODEL_SPACE.setIdentity();
        KatanaSheathLayer.mountOnPlayer(MODEL_SPACE, model, player.getMainArm() == HumanoidArm.LEFT, tilt);
        var matrix = MODEL_SPACE.last().pose();
        boolean dragonsteel = player.getMainHandItem().getItem() instanceof DragonsteelBladeItem;
        return new Mount(matrix.getTranslation(new Vector3f()),
                matrix.transformDirection(new Vector3f(0, -1, 0)).normalize(),
                matrix.transformDirection(new Vector3f(0, 0, -1)).normalize(),
                dragonsteel ? DRAGONSTEEL_GRIP_TO_MOUTH - DRAGONSTEEL_SHEATH_INSERTION
                        : GRIP_TO_MOUTH * SHEATHED_LENGTH - SHEATH_INSERTION,
                dragonsteel ? 1 : SHEATHED_LENGTH);
    }

    private static Blade restingGrip(PlayerModel<?> model, AbstractClientPlayer player, ModelPart main,
            ModelPart support, float weight) {
        HumanoidArm arm = player.getMainArm();
        var rotation = vanillaSwordRotation(model, arm);
        if (model.attackTime > 0 || !player.getOffhandItem().isEmpty()) {
            // Keep the single edge facing the same way relative to the hand during the vanilla swing.
            return new Blade(palm(main), rotation.mul(KATANA_EDGE_FLIP), 1, 0);
        }

        // Use two positions along the same hilt, with both shoulders able to reach them.
        var supportOffset = lowerGripOffset(rotation);
        var shoulder = new Vector3f(main.x / 16, main.y / 16, main.z / 16);
        var span = new Vector3f(support.x / 16, support.y / 16, support.z / 16).sub(supportOffset).sub(shoulder);
        float halfSpan = span.length() / 2;
        var grip = shoulder.fma(.5F, span);
        span.normalize();
        var reach = new Vector3f(0, 1, -.58F);
        reach.fma(-reach.dot(span), span).normalize();
        grip.fma(Mth.sqrt(Math.max(0, HAND_HEIGHT * HAND_HEIGHT - halfSpan * halfSpan)), reach);
        pointArm(main, grip, weight);
        // Keep Minecraft's sword angle relative to the hand after the arms move into the two-handed pose.
        rotation = vanillaSwordRotation(model, arm);
        pointArm(support, new Vector3f(grip).add(lowerGripOffset(rotation)), weight);
        return new Blade(grip, rotation.mul(KATANA_EDGE_FLIP), 1, 0);
    }

    private static Vector3f lowerGripOffset(Quaternionf rotation) {
        return rotation.transform(new Vector3f(-Mth.SQRT_OF_TWO / 2, -Mth.SQRT_OF_TWO / 2, 0))
                .mul(SUPPORT_GRIP_SPACING);
    }

    private static Quaternionf vanillaSwordRotation(PlayerModel<?> model, HumanoidArm arm) {
        MODEL_SPACE.setIdentity();
        model.translateToHand(arm, MODEL_SPACE);
        // Match ItemInHandLayer's axes and take the angle from Minecraft's handheld sword model.
        MODEL_SPACE.mulPose(Axis.XP.rotationDegrees(-90));
        MODEL_SPACE.mulPose(Axis.YP.rotationDegrees(180));
        boolean left = arm == HumanoidArm.LEFT;
        var display = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(Items.IRON_SWORD)
                .applyTransform(display, MODEL_SPACE, left);
        return MODEL_SPACE.last().pose().getUnnormalizedRotation(new Quaternionf()).normalize();
    }

    private static Vector3f palm(ModelPart arm) {
        MODEL_SPACE.setIdentity();
        arm.translateAndRotate(MODEL_SPACE);
        return MODEL_SPACE.last().pose().transformPosition(new Vector3f(0, HAND_HEIGHT, -.04F));
    }

    private static void reachSheath(ModelPart main, ModelPart support, Vector3f grip, Vector3f mouth, float weight) {
        // Use the same mirrored cross-body reach on either side, ahead of the torso.
        main.z -= READY_SHOULDER_ADVANCE * weight;
        pointArm(main, grip, weight);
        pointArm(support, mouth, weight);
    }

    private static void pointArm(ModelPart arm, Vector3f target, float weight) {
        var direction = new Vector3f(target).sub(arm.x / 16, arm.y / 16, arm.z / 16).normalize();
        var desired = new Quaternionf().rotationTo(0, 1, 0, direction.x, direction.y, direction.z);
        var current = new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot).slerp(desired, weight);
        SharedAnimationPose.writeRotation(current, ARM_ROTATION, 0);
        arm.xRot = ARM_ROTATION[0];
        arm.yRot = ARM_ROTATION[1];
        arm.zRot = ARM_ROTATION[2];
    }

    private static Quaternionf orientation(Vector3f tip, Vector3f edge) {
        var along = new Vector3f(tip).normalize();
        var normal = new Vector3f(edge).cross(along).normalize();
        var across = new Vector3f(along).cross(normal);
        return new Quaternionf().setFromNormalized(new Matrix3f().setColumn(0, across)
                .setColumn(1, along).setColumn(2, normal)).rotateZ(Mth.PI / 4);
    }

    public static boolean render(PlayerModel<?> model, AbstractClientPlayer player, ItemStack stack, HumanoidArm arm,
            PoseStack pose, MultiBufferSource buffers, int light) {
        if (wearerModel != model || blade == null || !player.getUUID().equals(wearer) || arm != player.getMainArm()
                || !SpecialWeapons.isKatana(stack)) return false;
        pose.pushPose();
        try {
            pose.translate(blade.grip.x, blade.grip.y, blade.grip.z);
            pose.mulPose(blade.rotation);
            if (blade.length != 1 || blade.seated > 0) {
                pose.mulPose(Axis.ZP.rotationDegrees(-45));
                // The extruded item is as thick as the sheath's outside wall. Fit it between the faces until drawn.
                pose.scale(Mth.lerp(blade.seated, 1, SHEATHED_WIDTH), blade.length,
                        Mth.lerp(blade.seated, 1, SHEATHED_THICKNESS));
                pose.mulPose(Axis.ZP.rotationDegrees(45));
            }
            float scale = KatanaSheathLayer.THIRD_PERSON_SCALE;
            pose.scale(scale, scale, scale);
            float offset = KatanaSheathLayer.gripOffset(stack);
            pose.translate(offset, offset, 0);
            Minecraft.getInstance().getItemRenderer().renderStatic(player, stack, ItemDisplayContext.NONE, false,
                    pose, buffers, player.level(), light, OverlayTexture.NO_OVERLAY, player.getId());
        } finally {
            pose.popPose();
        }
        return true;
    }

    private record Mount(Vector3f mouth, Vector3f tip, Vector3f edge, float gripToMouth, float bladeLength) {
        Blade blade(float pull) {
            return new Blade(new Vector3f(tip).mul(-(gripToMouth + pull)).add(mouth),
                    orientation(tip, edge), bladeLength, 1);
        }
    }

    private record Blade(Vector3f grip, Quaternionf rotation, float length, float seated) {
        Blade blend(Blade next, float weight) {
            return new Blade(new Vector3f(grip).lerp(next.grip, weight),
                    new Quaternionf(rotation).slerp(next.rotation, weight),
                    Mth.lerp(weight, length, next.length), Mth.lerp(weight, seated, next.seated));
        }
    }
}
