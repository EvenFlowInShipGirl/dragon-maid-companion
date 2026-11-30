package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.MiniatureLightningCharge;
import com.example.dragonmaid.entity.ModEntities;
import com.github.alexthe666.iceandfire.client.render.entity.RenderDragonLightningCharge;
import com.github.alexthe666.iceandfire.entity.EntityDragonLightningCharge;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MiniatureLightningRenderer extends RenderDragonLightningCharge {
    public MiniatureLightningRenderer(EntityRendererProvider.Context context) { super(context); }
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.MINI_LIGHTNING.get(), MiniatureLightningRenderer::new);
        event.registerEntityRenderer(ModEntities.DRAGON_TRIDENT.get(), DragonTridentRenderer::new);
    }
    @Override public void render(EntityDragonLightningCharge shot, float yaw, float partial,
                                 PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        float scale = shot instanceof MiniatureLightningCharge mini && mini.enhanced() ? 0.54F : 0.32F;
        pose.scale(scale, scale, scale);
        super.render(shot, yaw, partial, pose, buffers, light);
        pose.popPose();
    }
}
