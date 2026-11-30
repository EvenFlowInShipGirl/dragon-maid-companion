package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.KnowledgeSupport;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderBlockScreenEffectEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class RiddenLavaVision {
    private RiddenLavaVision() {}

    @SubscribeEvent
    public static void improveLavaFog(ViewportEvent.RenderFog event) {
        var camera = event.getCamera();
        if (event.getType() != FogType.LAVA || !protectedRider(camera)) return;
        event.setNearPlaneDistance(Math.max(event.getNearPlaneDistance(), 1F));
        event.setFarPlaneDistance(Math.max(event.getFarPlaneDistance(), 12F));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void clearFireOverlay(RenderBlockScreenEffectEvent event) {
        if (event.getOverlayType() != RenderBlockScreenEffectEvent.OverlayType.FIRE) return;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        if (camera.getEntity() == event.getPlayer() && camera.getFluidInCamera() == FogType.LAVA
                && protectedRider(camera)) event.setCanceled(true);
    }

    private static boolean protectedRider(Camera camera) {
        return camera.getEntity() instanceof LocalPlayer player
                && player.getVehicle() instanceof EntityDragonBase dragon
                && KnowledgeSupport.hasRiddenFireProtection(dragon, player);
    }
}
