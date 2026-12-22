package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.entity.BuckthornBait;
import com.example.dragonmaid.entity.ModEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BuckthornBaitRenderer extends EntityRenderer<BuckthornBait> {
    private static final ResourceLocation MODEL = new ResourceLocation(DragonMaid.MODID, "item/buckthorn_bait");
    private final BlockRenderDispatcher blocks;

    private BuckthornBaitRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks = context.getBlockRenderDispatcher();
        shadowRadius = .82F;
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.BUCKTHORN_BAIT.get(), BuckthornBaitRenderer::new);
    }

    @SubscribeEvent
    public static void registerModel(ModelEvent.RegisterAdditional event) {
        event.register(MODEL);
    }

    @Override
    public void render(BuckthornBait bait, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.scale(BuckthornBait.MODEL_SCALE, BuckthornBait.MODEL_SCALE, BuckthornBait.MODEL_SCALE);
        pose.translate(-.5, 0, -.5);
        var model = blocks.getBlockModelShaper().getModelManager().getModel(MODEL);
        blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), null,
                model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
        super.render(bait, yaw, partialTick, pose, buffers, light);
    }

    @Override public ResourceLocation getTextureLocation(BuckthornBait entity) { return TextureAtlas.LOCATION_BLOCKS; }
}
