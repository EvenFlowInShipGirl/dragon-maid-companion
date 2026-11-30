package com.example.dragonmaid.client;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.combat.HumanoidRoar;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraftforge.registries.ForgeRegistries;

/** Replace this model/texture adapter when the user's character assets are ready. */
public final class HumanoidDragonRenderer extends LivingEntityRenderer<EntityDragonBase, HumanoidModel<EntityDragonBase>> {
    private org.joml.Matrix4f mouthRenderInverse;
    private static final ResourceLocation PLACEHOLDER = new ResourceLocation("minecraft", "textures/entity/player/wide/steve.png");
    private static final ResourceLocation FEMALE = new ResourceLocation("minecraft", "textures/entity/player/slim/alex.png");

    public HumanoidDragonRenderer(EntityRendererProvider.Context context, boolean slim) {
        super(context, createPoseModel(context, slim), 0.4F);
        addLayer(new DragonArmorLayer(this, context));
        addLayer(new HumanoidBannerLayer(this, context));
        addLayer(new RenderLayer<EntityDragonBase, HumanoidModel<EntityDragonBase>>(this) {
            @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, EntityDragonBase dragon,
                    float limb, float amount, float partial, float age, float yaw, float pitch) {
                if (mouthRenderInverse == null) return;
                pose.pushPose();
                getParentModel().head.translateAndRotate(pose);
                ClientMouthEffects.capture(dragon, mouthRenderInverse, pose, 0, -1.5F / 16F, -4.05F / 16F, partial);
                pose.popPose();
                mouthRenderInverse = null;
            }
        });
    }

    @Override public void render(EntityDragonBase dragon, float yaw, float partial, PoseStack pose,
            MultiBufferSource buffers, int light) {
        mouthRenderInverse = ClientMouthEffects.begin(dragon, pose);
        try {
            super.render(dragon, yaw, partial, pose, buffers, light);
        } finally {
            mouthRenderInverse = null;
        }
    }

    /** Shared vanilla movement and existing action poses, also used by the custom ice model. */
    static HumanoidModel<EntityDragonBase> createPoseModel(EntityRendererProvider.Context context, boolean slim) {
        return createPoseModel(context, slim, true);
    }

    /** Authored sitting rigs must never inherit the placeholder's command-driven riding pose. */
    static HumanoidModel<EntityDragonBase> createPoseModel(EntityRendererProvider.Context context, boolean slim,
            boolean commandSitting) {
        return new HumanoidModel<>(context.bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER)) {
            @Override public void setupAnim(EntityDragonBase dragon, float limb, float amount, float age, float yaw, float pitch) {
                if (dragon.isModelDead()) {
                    riding = false;
                    crouching = false;
                    attackTime = 0;
                    swimAmount = 0;
                    super.setupAnim(dragon, 0, 0, 0, 0, 0);
                    head.xRot = head.yRot = head.zRot = 0;
                    rightArm.xRot = rightArm.yRot = rightArm.zRot = 0;
                    leftArm.xRot = leftArm.yRot = leftArm.zRot = 0;
                    rightLeg.xRot = rightLeg.yRot = rightLeg.zRot = 0;
                    leftLeg.xRot = leftLeg.yRot = leftLeg.zRot = 0;
                    body.yScale = com.example.dragonmaid.data.HumanoidLife.isInjured(dragon)
                            ? 1F + 0.008F * Mth.sin(age * 0.1F) : 1F;
                    hat.copyFrom(head);
                    return;
                }
                body.yScale = 1F;
                riding = dragon.isPassenger() || commandSitting && DragonForms.isSeated(dragon);
                crouching = !riding && dragon.getPose() == Pose.CROUCHING;
                super.setupAnim(dragon, limb, amount, age, yaw, pitch);
                // The shared adapter supplies the vanilla player stroke underwater; combat
                // arm overrides must not replace that stroke after vanilla has evaluated it.
                if (com.example.dragonmaid.data.HumanoidWater.submerged(dragon)) return;
                int action = DragonForms.state(dragon).dragonmaid$getAction();
                if (action == 1) { rightArm.xRot = -1.5F; leftArm.xRot = -0.4F; }
                if (action == 2) { rightArm.xRot = -1.2F; leftArm.xRot = -1.2F; }
                if (action == 3) { rightArm.xRot = -0.65F; leftArm.xRot = -0.65F; }
                if (action == 4) { rightArm.xRot = -0.35F; leftArm.xRot = -0.35F; }
                if (action == 5 || HumanoidRoar.isRoaring(dragon)) {
                    head.xRot = -0.4F;
                    rightArm.xRot = -0.75F;
                    leftArm.xRot = -0.75F;
                    rightArm.zRot = 0.35F;
                    leftArm.zRot = -0.35F;
                }
                hat.copyFrom(head);
            }
        };
    }

    @Override public ResourceLocation getTextureLocation(EntityDragonBase dragon) { return dragon.isMale() ? PLACEHOLDER : FEMALE; }
    @Override protected void scale(EntityDragonBase dragon, PoseStack pose, float partial) {
        float scale = DragonForms.modelScale(dragon);
        pose.scale(scale, scale, scale);
    }
    @Override protected void setupRotations(EntityDragonBase dragon, PoseStack pose, float age, float yaw, float partial) {
        super.setupRotations(dragon, pose, age, yaw, partial);
        // Use the original dragon's sleep transition, including its wake-up fade.
        // Species schedules, commands and wake conditions remain owned by Ice and Fire.
        float rest = dragon.isModelDead() ? 1F : Mth.clamp(
                Mth.lerp(partial, dragon.prevAnimationProgresses[1], dragon.sleepProgress) / 20F, 0F, 1F);
        if (DragonForms.isSeated(dragon)) {
            pose.translate(0, -DragonForms.SEATED_MODEL_DROP * DragonForms.modelScale(dragon) * (1F - rest), 0);
        }
        if (rest > 0F) {
            pose.translate(0, 0.25F * rest, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(90F * rest));
        }
    }

    /** Original dragon slots, with native IAF silver/copper geometry and fallbacks for other materials. */
    private static final class DragonArmorLayer extends RenderLayer<EntityDragonBase, HumanoidModel<EntityDragonBase>> {
        private final HumanoidModel<EntityDragonBase> armor;
        private record NativeModels(HumanoidModel<EntityDragonBase> inner, HumanoidModel<EntityDragonBase> outer) {}
        private final java.util.Map<NativeMetalArmor, NativeModels> nativeArmor
                = new java.util.EnumMap<>(NativeMetalArmor.class);
        DragonArmorLayer(HumanoidDragonRenderer parent, EntityRendererProvider.Context context) {
            super(parent);
            armor = new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
        }
        @Override public void render(PoseStack pose, MultiBufferSource buffer, int light, EntityDragonBase dragon,
                float limb, float amount, float partial, float age, float yaw, float pitch) {
            if (dragon.isInvisible()) return;
            for (int slot = 1; slot <= 4; slot++) {
                var stack = dragon.dragonInventory.getItem(slot);
                if (stack.isEmpty()) continue;
                NativeMetalArmor metal = NativeMetalArmor.of(stack);
                if (metal != null) {
                    var models = nativeArmor.computeIfAbsent(metal, key -> new NativeModels(key.model(true), key.model(false)));
                    var nativeModel = slot == 1 || slot == 4 ? models.inner() : models.outer();
                    getParentModel().copyPropertiesTo(nativeModel);
                    nativeModel.setAllVisible(false);
                    switch (slot) {
                        case 1 -> { nativeModel.head.visible = true; nativeModel.hat.visible = true; }
                        case 2 -> { nativeModel.leftArm.visible = true; nativeModel.rightArm.visible = true; }
                        case 3 -> nativeModel.body.visible = true;
                        case 4 -> { nativeModel.leftLeg.visible = true; nativeModel.rightLeg.visible = true; }
                    }
                    nativeModel.renderToBuffer(pose, buffer.getBuffer(RenderType.armorCutoutNoCull(metal.texture(slot))),
                            light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
                    continue;
                }
                getParentModel().copyPropertiesTo(armor);
                armor.setAllVisible(false);
                switch (slot) {
                    case 1 -> armor.head.visible = true;
                    case 2 -> { armor.leftArm.visible = true; armor.rightArm.visible = true; }
                    case 3 -> armor.body.visible = true;
                    case 4 -> { armor.leftLeg.visible = true; armor.rightLeg.visible = true; }
                }
                ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
                String name = key == null ? "" : key.getPath();
                String material = name.contains("gold") ? "gold" : name.contains("diamond") ? "diamond"
                        : name.contains("dragonsteel") ? "netherite" : "iron";
                float r = 1F, g = 1F, b = 1F;
                if (name.contains("fire")) { g = 0.55F; b = 0.4F; }
                else if (name.contains("ice")) { r = 0.55F; g = 0.8F; }
                else if (name.contains("lightning")) { g = 0.6F; }
                var vertices = buffer.getBuffer(RenderType.armorCutoutNoCull(new ResourceLocation("minecraft",
                        "textures/models/armor/" + material + "_layer_1.png")));
                armor.renderToBuffer(pose, vertices, light, OverlayTexture.NO_OVERLAY, r, g, b, 1F);
            }
        }
    }
}
