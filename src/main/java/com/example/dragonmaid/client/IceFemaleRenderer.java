package com.example.dragonmaid.client;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.appearance.Appearance;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.ArrayList;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.util.RenderUtils;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Rendering replacement only; never creates or replaces an Ice and Fire entity. */
final class IceFemaleRenderer extends GeoReplacedEntityRenderer<EntityDragonBase, IceFemaleAnimatable> {
    private final FemaleDragonAssets assets;
    private final int stage;
    private Matrix4f mouthRenderInverse;
    private BakedGeoModel wingBakedModel;
    private ContinuousWingMesh wingProfile;
    private ContinuousWingMesh.Bound wingBinding, activeWing;
    private int wingDepth;
    private Appearance previewLook;
    private WardrobeTextures.Skin activeSkin;
    private final WardrobeWings fittingWings=new WardrobeWings();
    private WardrobeWings.Pair replacement;
    private Appearance.Variant wingPart;
    private SharedAnimationPose menuRig;
    private float[] menuSaved, menuPose;
    private final Vector3f cubeNormal = new Vector3f();
    private final Vector4f cubeVertex = new Vector4f();
    private final IceFemaleEquipmentLayer equipment;
    private final TailArmorLayer tailArmor;
    private final ArrayList<ArmorDraw> armorDraws = new ArrayList<>();
    private final PoseStack veilPose = new PoseStack();
    private boolean collectingVeil, veilQueued;
    private boolean worldRender, collectingArmor;
    private final RescueTailLayer rescueTail = new RescueTailLayer();
    private BufferBuilder bodyBatch;
    private int armorDrawCount;

    private static final class ArmorDraw {
        final PoseStack pose = new PoseStack();
        GeoBone bone;
        boolean tail;
    }
    IceFemaleRenderer(EntityRendererProvider.Context context, FemaleDragonAssets assets, int stage) {
        super(context, new IceFemaleModel(context, assets, stage), new IceFemaleAnimatable(assets));
        this.assets = assets;
        this.stage = stage;
        shadowRadius = 0.4F;
        equipment = new IceFemaleEquipmentLayer(this, context);
        tailArmor = new TailArmorLayer(this);
        addRenderLayer(equipment);
        addRenderLayer(tailArmor);
    }

    @Override public ResourceLocation getTextureLocation(IceFemaleAnimatable animatable) {
        return getTextureLocation(getCurrentEntity());
    }
    @Override public ResourceLocation getTextureLocation(EntityDragonBase dragon) {
        var skin=skin(dragon);
        return skin==null?originalTexture(dragon):skin.texture;
    }
    private WardrobeTextures.Skin skin(EntityDragonBase dragon) {
        if(dragon==null) return null;
        var look=previewLook==null?Appearance.of(dragon):previewLook;
        return WardrobeTextures.INSTANCE.resolve(assets,stage,dragon.getVariant(),look,originalTexture(dragon));
    }
    private ResourceLocation originalTexture(EntityDragonBase dragon) {
        return dragon != null && assets.species.equals("ice") && DragonForms.state(dragon).dragonmaid$hasFrostyTail()
                ? assets.frostyTexture(stage, dragon.getVariant())
                : assets.texture(stage, dragon == null ? 0 : dragon.getVariant());
    }
    @Override public void render(EntityDragonBase dragon, float yaw, float partial, PoseStack pose,
            MultiBufferSource buffers, int light) {
        animatable.prepare(dragon);
        mouthRenderInverse = ClientMouthEffects.begin(dragon, pose);
        worldRender = dragon.level() == net.minecraft.client.Minecraft.getInstance().level
                && !ClientMouthEffects.isGuiPreview();
        try {
            super.render(dragon, yaw, partial, pose, buffers, light);
        } finally {
            mouthRenderInverse = null;
            currentEntity = null;
            worldRender = false;
        }
    }

    boolean clearWorldState() {
        currentEntity = null;
        mouthRenderInverse = null;
        wingBakedModel = null; wingProfile = null; wingBinding = activeWing = null; wingDepth = 0;
        fittingWings.clear();
        menuRig = null; menuSaved = menuPose = null;
        armorDraws.clear();
        boolean usedWorld = animatable.clearWorldState();
        ((IceFemaleModel) model).clearWorldState();
        return usedWorld;
    }

    void renderFitting(EntityDragonBase dragon, Appearance look, float yaw, PoseStack pose,
                       MultiBufferSource buffers, int light, float partial) {
        var previous=previewLook;
        previewLook=look;
        try { renderMenuPreview(dragon,yaw,pose,buffers,light,partial); }
        finally { previewLook=previous; }
    }
    /** Menu preview has no ClientLevel. Sample idle directly, without world-bound Molang/controllers. */
    void renderMenuPreview(EntityDragonBase dragon,float yaw,PoseStack pose,MultiBufferSource buffers,int light,float partial) {
        var baked=model.getBakedModel(model.getModelResource(animatable));
        var bones=model.getAnimationProcessor().getRegisteredBones();
        if(menuRig==null||!menuRig.matches(bones)){menuRig=new SharedAnimationPose(bones);menuSaved=menuRig.buffer();menuPose=menuRig.buffer();}
        menuRig.capture(menuSaved);
        EntityDragonBase previous=currentEntity;Matrix4f mouth=mouthRenderInverse;
        IceFemaleModel human=(IceFemaleModel)model;boolean stowed=human.heldItemsStowed();
        currentEntity=dragon;mouthRenderInverse=null;pose.pushPose();
        try {
            human.setHeldItemsStowed(false);
            menuRig.sample(model.getAnimation(animatable,"animation.dragon_shared.idle"),dragon.tickCount+partial,menuPose);
            menuRig.apply(menuPose);
            // Eyelids may have been hidden by a different world's controller; do not edit those flags.
            float scale=DragonForms.modelScale(dragon);pose.scale(scale,scale,scale);
            pose.mulPose(Axis.YP.rotationDegrees(180-yaw));pose.translate(0,.01F,0);
            RenderType body=RenderType.entityCutoutNoCull(getTextureLocation(dragon));
            VertexConsumer vertices=buffers.getBuffer(body);
            for(var bone:baked.topLevelBones())renderRecursively(pose,animatable,bone,body,buffers,vertices,false,partial,light,OverlayTexture.NO_OVERLAY,1,1,1,1);
        } finally {pose.popPose();currentEntity=previous;mouthRenderInverse=mouth;human.setHeldItemsStowed(stowed);menuRig.apply(menuSaved);}
    }

    /** Static drawing only: do not start controllers, motion history, mouth effects, names or leashes. */
    void renderStatue(EntityDragonBase dragon, float yaw, PoseStack pose, MultiBufferSource buffers,
                      int light, ResourceLocation material) {
        var baked = model.getBakedModel(model.getModelResource(animatable));
        var bones = model.getAnimationProcessor().getRegisteredBones().stream().map(bone -> (GeoBone) bone).toList();
        var rig = new SharedAnimationPose(bones);
        float[] previous = rig.buffer(), frozen = rig.buffer();
        rig.capture(previous);
        var savedFlags = new java.util.ArrayList<boolean[]>(bones.size());
        for (var bone : bones) {
            savedFlags.add(new boolean[]{bone.isHidden(), bone.isHidingChildren(), bone.isTrackingMatrices(),
                    bone.hasRotationChanged(), bone.hasPositionChanged(), bone.hasScaleChanged()});
            bone.setTrackingMatrices(false);
        }
        EntityDragonBase previousEntity = currentEntity;
        Matrix4f previousMouth = mouthRenderInverse;
        IceFemaleModel humanoidModel = (IceFemaleModel) model;
        boolean previousStowed = humanoidModel.heldItemsStowed();
        currentEntity = dragon;
        mouthRenderInverse = null;
        // Equipment layers can be extended by other mods. Their failures must not leak a recursive pose push.
        PoseStack drawing = new PoseStack();
        drawing.last().pose().set(pose.last().pose());
        drawing.last().normal().set(pose.last().normal());
        drawing.pushPose();
        try {
            boolean resting = dragon.isSleeping() || DragonForms.isSeated(dragon) || dragon.isModelDead();
            humanoidModel.setHeldItemsStowed(dragon.isSleeping() || DragonForms.isSeated(dragon));
            String clip = dragon.isModelDead() ? assets.sitPrefix + ".injury_breath"
                    : dragon.isSleeping() ? assets.sleepPrefix + ".sleep"
                    : DragonForms.isSeated(dragon) ? assets.sitPrefix + ".sit" : "animation.dragon_shared.idle";
            rig.sample(model.getAnimation(animatable, clip), 0, frozen);
            rig.apply(frozen);
            model.getBone("sleep_eyelids").ifPresent(bone -> bone.setHidden(!resting));
            float scale = DragonForms.modelScale(dragon);
            drawing.scale(scale, scale, scale);
            drawing.mulPose(Axis.YP.rotationDegrees(180 - yaw));
            drawing.translate(0, .01F, 0);
            // Preserve each source texture's cutout silhouette while replacing all its color with stone.
            MultiBufferSource materials = HumanoidStatueMaterials.wrap(buffers, material);
            MultiBufferSource stoneBuffers = type -> untinted(materials.getBuffer(type));
            RenderType body = RenderType.entityCutoutNoCull(getTextureLocation(dragon));
            VertexConsumer output = stoneBuffers.getBuffer(body);
            for (var bone : baked.topLevelBones()) renderRecursively(drawing, animatable, bone, body,
                    stoneBuffers, output, false, 0, light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        } finally {
            humanoidModel.setHeldItemsStowed(previousStowed);
            drawing.popPose();
            currentEntity = previousEntity;
            mouthRenderInverse = previousMouth;
            rig.apply(previous);
            int index = 0;
            for (var bone : bones) {
                boolean[] flags = savedFlags.get(index++);
                bone.setHidden(flags[0]);
                bone.setChildrenHidden(flags[1]);
                bone.setTrackingMatrices(flags[2]);
                bone.resetStateChanges();
                if (flags[3]) bone.markRotationAsChanged();
                if (flags[4]) bone.markPositionAsChanged();
                if (flags[5]) bone.markScaleAsChanged();
            }
        }
    }

    private static VertexConsumer untinted(VertexConsumer sink) {
        return new VertexConsumer() {
            public VertexConsumer vertex(double x, double y, double z) { sink.vertex(x,y,z); return this; }
            public VertexConsumer color(int r, int g, int b, int a) { sink.color(255,255,255,255); return this; }
            public VertexConsumer uv(float u, float v) { sink.uv(u,v); return this; }
            public VertexConsumer overlayCoords(int u, int v) { sink.overlayCoords(OverlayTexture.NO_OVERLAY); return this; }
            public VertexConsumer uv2(int u, int v) { sink.uv2(u,v); return this; }
            public VertexConsumer normal(float x, float y, float z) { sink.normal(x,y,z); return this; }
            public void endVertex() { sink.endVertex(); }
            public void defaultColor(int r, int g, int b, int a) { sink.defaultColor(255,255,255,255); }
            public void unsetDefaultColor() { sink.unsetDefaultColor(); }
        };
    }
    /** Called after Gecko has applied all animation layers. The complete wing pair is drawn once at Root. */
    @Override public void renderRecursively(PoseStack pose, IceFemaleAnimatable animatable, GeoBone bone,
            RenderType type, MultiBufferSource buffers, VertexConsumer vertices, boolean reRender,
            float partial, int light, int overlay, float red, float green, float blue, float alpha) {
        if (replacement!=null && (bone.getName().equals("wing_right") || bone.getName().equals("wing_left"))) return;
        boolean root = wingDepth++ == 0;
        try {
            if (root) {
                collectingArmor = worldRender && !reRender && type != null && !type.isOutline();
                collectingVeil = !reRender && type != null && !type.isOutline();
                // Hand items and banners can switch the active buffer mid-traversal.
                // Keep their normal path, and batch uninterrupted body draws.
                var dragon = getCurrentEntity();
                activeSkin=skin(dragon);
                if (collectingArmor && getRenderLayers().size() == 2 && dragon.getOffhandItem().isEmpty()
                        && com.example.dragonmaid.accessory.DragonHands.availableMainHand(dragon).isEmpty()
                        && com.example.dragonmaid.accessory.DragonHands.offHand(dragon).isEmpty())
                    bodyBatch = DragonVertexBatch.target(vertices);
                var location = model.getModelResource(animatable);
                var profile = ContinuousWingResources.INSTANCE.get(location);
                var baked = model.getBakedModel(location);
                if(dragon!=null && type!=null && type.mode()==com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS) {
                    var look=previewLook==null?Appearance.of(dragon):previewLook;
                    String id=look.id(Appearance.Slot.WING);
                    if(!id.isEmpty()) {
                        wingPart=Appearance.variant(id,Appearance.key(Appearance.species(dragon),assets.male,stage,dragon.getVariant()));
                        replacement=fittingWings.prepare(wingPart,baked,worldRender?((IceFemaleModel)model).wingRest:null);
                    }
                }
                if (wingProfile != profile || wingBakedModel != baked) {
                    wingProfile = profile; wingBakedModel = baked; wingBinding = null;
                    if (profile != null) try { wingBinding = profile.bind(baked); }
                    catch (IllegalArgumentException error) {
                        org.slf4j.LoggerFactory.getLogger("DragonMaidWings").warn("Keeping original {} wings: {}", profile.id, error.getMessage());
                    }
                }
                activeWing = replacement==null && type != null && type.mode() == com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS
                        && wingBinding != null && wingBinding.update() ? wingBinding : null;
            }
            if (collectingArmor && "tail_1".equals(bone.getName()))
                rescueTail.capture(pose, bone, getCurrentEntity(), partial);
            super.renderRecursively(pose, animatable, bone, type, buffers, vertices, reRender, partial, light, overlay, red, green, blue, alpha);
            if (root && bodyBatch != null) {
                DragonVertexBatch.flush(bodyBatch);
                bodyBatch = null;
            }
            if (root && replacement!=null) {
                var texture=WardrobeTextures.INSTANCE.wingTexture(wingPart);
                var layer=type.isOutline()?RenderType.outline(texture):alpha<1?RenderType.entityTranslucent(texture):RenderType.entityCutoutNoCull(texture);
                activeWing=replacement.bound;
                drawPart(pose,replacement.root,buffers.getBuffer(layer),light,overlay,red,green,blue,alpha);
                activeWing.draw(pose,buffers.getBuffer(ContinuousWingRenderType.of(layer)),light,overlay,red,green,blue,alpha);
            } else if (root && activeWing != null) activeWing.draw(pose, buffers.getBuffer(ContinuousWingRenderType.of(type)), light, overlay, red, green, blue, alpha);
            if (root && collectingArmor) {
                collectingArmor = false;
                for (int i = 0; i < armorDrawCount; i++) {
                    var draw = armorDraws.get(i);
                    if (draw.tail) tailArmor.drawArmor(draw.pose, draw.bone, buffers, light);
                    else equipment.drawArmor(draw.pose, draw.bone, buffers, light);
                }
            }
            // The veil blends over the skin and all opaque equipment in both world and menu renders.
            if (root && veilQueued) equipment.drawVeil(veilPose, buffers, light);
            if (root) rescueTail.draw(buffers, alpha);
        } finally {
            wingDepth--;
            if (root) {
                rescueTail.clear();
                if (bodyBatch != null) {
                    DragonVertexBatch.flush(bodyBatch);
                    bodyBatch = null;
                }
                activeWing = null;
                activeSkin = null;
                replacement=null;
                wingPart=null;
                collectingArmor = false;
                collectingVeil = veilQueued = false;
                for (int i = 0; i < armorDrawCount; i++) armorDraws.get(i).bone = null;
                armorDrawCount = 0;
            }
        }
    }

    private void drawPart(PoseStack pose,GeoBone bone,VertexConsumer vertices,int light,int overlay,
                          float red,float green,float blue,float alpha) {
        pose.pushPose();
        try {
            RenderUtils.prepMatrixForBone(pose,bone);
            renderCubesOfBone(pose,bone,vertices,light,overlay,red,green,blue,alpha);
            for(var child:bone.getChildBones()) drawPart(pose,child,vertices,light,overlay,red,green,blue,alpha);
        } finally { pose.popPose(); }
    }

    void queueVeil(PoseStack pose, GeoBone bone) {
        if (!collectingVeil || !bone.getName().equals("Head")) return;
        veilPose.last().pose().set(pose.last().pose());
        veilPose.last().normal().set(pose.last().normal());
        veilQueued = true;
    }

    /** Reuse final bone poses and submit opaque armor after the body, without changing its render type. */
    boolean queueArmor(PoseStack pose, GeoBone bone, boolean tail) {
        if (!collectingArmor) return false;
        if (armorDrawCount == armorDraws.size()) armorDraws.add(new ArmorDraw());
        var draw = armorDraws.get(armorDrawCount++);
        draw.pose.last().pose().set(pose.last().pose());
        draw.pose.last().normal().set(pose.last().normal());
        draw.bone = bone;
        draw.tail = tail;
        return true;
    }
    @Override public void renderCubesOfBone(PoseStack pose, GeoBone bone, VertexConsumer vertices,
            int light, int overlay, float red, float green, float blue, float alpha) {
        if (bone.isHidden() || bone.getCubes().isEmpty()) return;
        var batch = bodyBatch != null ? bodyBatch : DragonVertexBatch.target(vertices);
        int color = DragonVertexBatch.color(red, green, blue, alpha);
        for (var cube : activeSkin==null ? bone.getCubes() : activeSkin.cubes(bone)) {
            if (activeWing != null && activeWing.hiddenCubes.contains(cube)) continue;
            if (cube.rotation().lengthSqr() == 0) {
                drawCube(pose.last(), cube, vertices, batch, color, light, overlay, red, green, blue, alpha);
            } else {
                pose.pushPose();
                try {
                    rotateCube(pose, cube);
                    drawCube(pose.last(), cube, vertices, batch, color, light, overlay, red, green, blue, alpha);
                }
                finally { pose.popPose(); }
            }
        }
        if (batch != null && bodyBatch == null) DragonVertexBatch.flush(batch);
    }

    @Override public void renderCube(PoseStack pose, GeoCube cube, VertexConsumer vertices,
            int light, int overlay, float red, float green, float blue, float alpha) {
        if (cube.rotation().lengthSqr() != 0) rotateCube(pose, cube);
        var batch = DragonVertexBatch.target(vertices);
        drawCube(pose.last(), cube, vertices, batch, DragonVertexBatch.color(red, green, blue, alpha),
                light, overlay, red, green, blue, alpha);
        if (batch != null) DragonVertexBatch.flush(batch);
    }

    private static void rotateCube(PoseStack pose, GeoCube cube) {
        RenderUtils.translateToPivotPoint(pose, cube);
        RenderUtils.rotateMatrixAroundCube(pose, cube);
        RenderUtils.translateAwayFromPivotPoint(pose, cube);
    }

    private void drawCube(PoseStack.Pose pose, GeoCube cube, VertexConsumer out, BufferBuilder batch, int color,
            int light, int overlay, float red, float green, float blue, float alpha) {
        for (var quad : cube.quads()) {
            if (quad == null) continue;
            pose.normal().transform(cubeNormal.set(quad.normal()));
            RenderUtils.fixInvertedFlatCube(cube, cubeNormal);
            float nx = cubeNormal.x, ny = cubeNormal.y, nz = cubeNormal.z;
            int normal = batch == null ? 0 : DragonVertexBatch.normal(nx, ny, nz);
            for (var vertex : quad.vertices()) {
                var point = vertex.position();
                pose.pose().transform(cubeVertex.set(point.x(), point.y(), point.z(), 1));
                if (batch != null) DragonVertexBatch.vertex(batch, cubeVertex.x, cubeVertex.y, cubeVertex.z,
                        vertex.texU(), vertex.texV(), color, overlay, light, normal);
                else out.vertex(cubeVertex.x, cubeVertex.y, cubeVertex.z, red, green, blue, alpha,
                        vertex.texU(), vertex.texV(), overlay, light, nx, ny, nz);
            }
        }
    }
    @Override public void applyRenderLayersForBone(PoseStack pose, IceFemaleAnimatable animatable, GeoBone bone,
            RenderType renderType, MultiBufferSource buffers, VertexConsumer vertices, float partial, int light, int overlay) {
        if (mouthRenderInverse != null && bone.getName().equals("Head")) {
            pose.pushPose();
            RenderUtils.translateToPivotPoint(pose, bone);
            // All eighteen delivered heads share pivot [0,24,0], face z=-4 and mouth y=25.5.
            ClientMouthEffects.capture(getCurrentEntity(), mouthRenderInverse, pose, 0, 1.5F / 16F, -4.05F / 16F, partial);
            pose.popPose();
            mouthRenderInverse = null;
        }
        super.applyRenderLayersForBone(pose, animatable, bone, renderType, buffers, vertices, partial, light, overlay);
    }
    @Override public void preRender(PoseStack pose, IceFemaleAnimatable animatable, BakedGeoModel model,
            MultiBufferSource buffers, VertexConsumer vertices, boolean reRender, float partial, int light,
            int overlay, float red, float green, float blue, float alpha) {
        float scale = DragonForms.modelScale(getCurrentEntity());
        scaleWidth = scale;
        scaleHeight = scale;
        super.preRender(pose, animatable, model, buffers, vertices, reRender, partial, light, overlay, red, green, blue, alpha);
    }
    @Override protected void applyRotations(IceFemaleAnimatable animatable, PoseStack pose, float age,
            float yaw, float partial) {
        // Lock only the rendered body basis; never overwrite replicated entity rotation.
        super.applyRotations(animatable, pose, age,
                ClientTailSweepAnimations.bodyYaw(getCurrentEntity(), partial, yaw), partial);
    }
    @Override protected float getDeathMaxRotation(IceFemaleAnimatable animatable) { return 0F; }
}
