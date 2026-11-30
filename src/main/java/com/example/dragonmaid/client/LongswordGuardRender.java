package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.SpecialWeapons;
import com.example.dragonmaid.item.BladeEnchantments;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class LongswordGuardRender {
    private static final Quaternionf SHEATH_TO_GRIP = Axis.of(new Vector3f(1, 0, -1).normalize()).rotationDegrees(180);

    private LongswordGuardRender() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderHandEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null || minecraft.getCameraEntity() != player || player.isScoping()) return;
        if (SpecialWeapons.isKatana(player.getMainHandItem())) {
            int stageTicks = BladeEnchantments.chargeStageTicks(player.getMainHandItem());
            var pose = PlayerBladeAnimation.katana(player, event.getPartialTick(), stageTicks);
            if (event.getHand() == InteractionHand.MAIN_HAND) {
                if (pose != null) renderKatana(minecraft, player, event, pose);
                float age = PlayerBladeAnimation.katanaChargeAge(player, event.getPartialTick(), stageTicks);
                KatanaChargeSparks.render(event, player.getMainArm(), age, stageTicks);
            }
            if (pose != null) event.setCanceled(true);
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND || !SpecialWeapons.isLongsword(event.getItemStack())) return;
        var riposte = PlayerBladeAnimation.longsword(player, event.getPartialTick());
        if (riposte == null && (!player.isUsingItem() || player.getUsedItemHand() != InteractionHand.MAIN_HAND
                || !SpecialWeapons.isLongsword(player.getUseItem()))) return;

        boolean left = player.getMainArm() == HumanoidArm.LEFT;
        float side = left ? -1 : 1;
        var pose = event.getPoseStack();
        pose.pushPose();
        try {
            if (riposte != null) {
                pose.translate(0, -.6F * event.getEquipProgress(), 0);
                riposte.grip().apply(pose, side);
                renderBlade(minecraft, player, event, side, 1.36F, .265625F);
                event.setCanceled(true);
                return;
            }
            // The 1.8 sword guard starts from the unswung held pose.
            pose.translate(side * .56F, -.52F - .6F * event.getEquipProgress(), -.72F);
            pose.mulPose(Axis.YP.rotationDegrees(side * 45));
            pose.scale(.4F, .4F, .4F);
            pose.translate(side * -.5F, .2F, 0);
            pose.mulPose(Axis.YP.rotationDegrees(side * 30));
            pose.mulPose(Axis.XP.rotationDegrees(-80));
            pose.mulPose(Axis.YP.rotationDegrees(side * 60));

            // Apply the legacy sword orientation, keeping the current dragonsteel-sized blade.
            pose.translate(0, .25F, .125F);
            pose.mulPose(Axis.YP.rotationDegrees(side * -135));
            pose.mulPose(Axis.ZP.rotationDegrees(side * 25));
            pose.scale(3.4F, 3.4F, 1.7F);
            minecraft.getItemRenderer().renderStatic(player, event.getItemStack(), ItemDisplayContext.NONE,
                    left, pose, event.getMultiBufferSource(), player.level(), event.getPackedLight(),
                    OverlayTexture.NO_OVERLAY, player.getId());
        } finally {
            pose.popPose();
        }
        event.setCanceled(true);
    }

    private static void renderKatana(Minecraft minecraft, LocalPlayer player, RenderHandEvent event, PlayerBladeMotion.Pose motion) {
        float side = player.getMainArm() == HumanoidArm.LEFT ? -1 : 1;
        var sheath = KatanaSheathLayer.style(player.getMainHandItem());
        var pose = event.getPoseStack();
        pose.pushPose();
        try {
            motion.grip().apply(pose, side);
            pose.pushPose();
            try {
                renderBlade(minecraft, player, event, side, .68F, KatanaSheathLayer.gripOffset(player.getMainHandItem()));
            } finally {
                pose.popPose();
            }
            motion.mainArm().apply(pose, side);
            renderArm(minecraft, player, event, side < 0);
        } finally {
            pose.popPose();
        }

        pose.pushPose();
        try {
            motion.scabbard().apply(pose, side);
            pose.pushPose();
            try {
                // V7 model axes to the grip-space axes used in the first-person export.
                pose.scale(side * .68F, .68F, .68F);
                pose.mulPose(SHEATH_TO_GRIP);
                KatanaSheathLayer.renderModel(pose, event.getMultiBufferSource(), event.getPackedLight(), OverlayTexture.NO_OVERLAY, sheath);
            } finally {
                pose.popPose();
            }
            motion.supportArm().apply(pose, side);
            renderArm(minecraft, player, event, side > 0);
        } finally {
            pose.popPose();
        }
    }

    private static void renderBlade(Minecraft minecraft, LocalPlayer player, RenderHandEvent event, float side, float scale, float gripOffset) {
        var pose = event.getPoseStack();
        pose.scale(side, 1, 1);
        pose.mulPose(Axis.ZP.rotationDegrees(45));
        pose.scale(scale, scale, .68F);
        pose.translate(gripOffset, gripOffset, 0);
        minecraft.getItemRenderer().renderStatic(player, player.getMainHandItem(), ItemDisplayContext.NONE,
                side < 0, pose, event.getMultiBufferSource(), player.level(), event.getPackedLight(),
                OverlayTexture.NO_OVERLAY, player.getId());
    }

    private static void renderArm(Minecraft minecraft, LocalPlayer player, RenderHandEvent event, boolean left) {
        if (player.isInvisible() || !(minecraft.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return;
        boolean slim = "slim".equals(player.getModelName());
        var pose = event.getPoseStack();
        pose.translate(0, .75 / 16, 0);
        pose.scale(.675F, .73F, .675F);
        // Move the vanilla skin and sleeve mesh so the wrist, rather than the shoulder, meets the grip.
        pose.translate((left ? -1 : 1) * (slim ? 5.5 : 6) / 16, -(slim ? 12.5 : 12) / 16, 0);
        if (left) renderer.renderLeftHand(pose, event.getMultiBufferSource(), event.getPackedLight(), player);
        else renderer.renderRightHand(pose, event.getMultiBufferSource(), event.getPackedLight(), player);
    }
}
