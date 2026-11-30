package com.example.dragonmaid.client;

import com.example.dragonmaid.BuildFeatures;
import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.block.RecallAltarBlockEntity;
import com.example.dragonmaid.recall.RecallContent;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RecallAltarRenderer implements BlockEntityRenderer<RecallAltarBlockEntity> {
    private static final ResourceLocation GEM_MODEL = new ResourceLocation(DragonMaid.MODID, "block/dragon_recall_altar_gem");
    private static final float GEM_PIVOT_Y = 12.85F / 16;
    private final BlockRenderDispatcher blocks;

    private RecallAltarRenderer(BlockEntityRendererProvider.Context context) {
        blocks = context.getBlockRenderDispatcher();
    }

    @SubscribeEvent public static void registerModel(ModelEvent.RegisterAdditional event) {
        if (BuildFeatures.RECALL) event.register(GEM_MODEL);
    }

    @SubscribeEvent public static void registerRenderer(EntityRenderersEvent.RegisterRenderers event) {
        if (BuildFeatures.RECALL) event.registerBlockEntityRenderer(RecallContent.ALTAR_ENTITY.get(), RecallAltarRenderer::new);
    }

    @Override public void render(RecallAltarBlockEntity altar, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
        var model = blocks.getBlockModelShaper().getModelManager().getModel(GEM_MODEL);
        pose.pushPose();
        pose.translate(0.5, altar.gemHeight(partialTick), 0.5);
        // The export's front is north; the book yaw convention starts at east.
        pose.mulPose(Axis.YP.rotation(-altar.gemYaw(partialTick) - Mth.HALF_PI));
        pose.translate(-0.5, -GEM_PIVOT_Y, -0.5);
        blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.solidBlockSheet()), null, model,
                1, 1, 1, light, overlay, ModelData.EMPTY, null);
        pose.popPose();
    }
}
