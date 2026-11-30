package com.example.dragonmaid.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemDisplayContext;

/** The existing dragon banner slot, using the vanilla raid-captain banner transform. */
final class HumanoidBannerLayer extends RenderLayer<EntityDragonBase, HumanoidModel<EntityDragonBase>> {
    private final ItemInHandRenderer items;

    HumanoidBannerLayer(HumanoidDragonRenderer parent, EntityRendererProvider.Context context) {
        super(parent);
        items = context.getItemInHandRenderer();
    }

    @Override public void render(PoseStack pose, MultiBufferSource buffer, int light, EntityDragonBase dragon,
            float limb, float amount, float partial, float age, float yaw, float pitch) {
        var banner = dragon.getOffhandItem(); // Ice and Fire maps equipment slot 0 to OFFHAND.
        if (dragon.isInvisible() || !(banner.getItem() instanceof BannerItem)) return;
        pose.pushPose();
        // Follow the torso so looking around does not swing the banner through the head.
        getParentModel().body.translateAndRotate(pose);
        CustomHeadLayer.translateToHead(pose, false);
        items.renderItem(dragon, banner, ItemDisplayContext.HEAD, false, pose, buffer, light);
        pose.popPose();
    }
}
