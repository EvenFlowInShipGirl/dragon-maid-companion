package com.example.dragonmaid.client;

import com.example.dragonmaid.entity.DragonTridentFlight;
import com.github.alexthe666.iceandfire.client.model.ModelTideTrident;
import com.github.alexthe666.iceandfire.client.render.entity.RenderTideTrident;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.ThrownTridentRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class DragonTridentRenderer extends ThrownTridentRenderer {
    private final ModelTideTrident tide = new ModelTideTrident();
    private final ItemRenderer items;

    DragonTridentRenderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.getItemRenderer();
    }

    @Override public void render(ThrownTrident shot, float yaw, float partial, PoseStack pose,
            MultiBufferSource buffers, int light) {
        ItemStack stack = shot instanceof DragonTridentFlight flight ? flight.displayStack() : ItemStack.EMPTY;
        // Recordings made before the stack was synced still have the original vanilla fallback.
        if (stack.isEmpty() || stack.is(Items.TRIDENT)) {
            super.render(shot, yaw, partial, pose, buffers, light);
            return;
        }
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partial, shot.yRotO, shot.getYRot()) - 90));
            pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partial, shot.xRotO, shot.getXRot()) + 90));
            if (stack.is(IafItemRegistry.TIDE_TRIDENT.get())) {
                var vertices = ItemRenderer.getFoilBuffer(buffers, tide.renderType(RenderTideTrident.TRIDENT), false, shot.isFoil());
                tide.renderToBuffer(pose, vertices, light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
            } else {
                var model = items.getModel(stack, shot.level(), null, shot.getId());
                if (!model.isGui3d() && !model.isCustomRenderer()) pose.mulPose(Axis.ZP.rotationDegrees(-135));
                items.render(stack, ItemDisplayContext.NONE, false, pose, buffers, light, OverlayTexture.NO_OVERLAY, model);
            }
        } finally {
            pose.popPose();
        }
    }
}
