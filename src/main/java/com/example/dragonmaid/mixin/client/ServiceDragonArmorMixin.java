package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.DragonArmorOrnaments;
import com.example.dragonmaid.client.ServiceDragonArmorTextures;
import com.github.alexthe666.citadel.client.model.AdvancedEntityModel;
import com.github.alexthe666.iceandfire.client.render.entity.layer.LayerDragonArmor;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LayerDragonArmor.class)
public abstract class ServiceDragonArmorMixin
        extends RenderLayer<EntityDragonBase, AdvancedEntityModel<EntityDragonBase>> {
    protected ServiceDragonArmorMixin(RenderLayerParent<EntityDragonBase, AdvancedEntityModel<EntityDragonBase>> parent) {
        super(parent);
    }

    // IAF's typed overload retains the name render in both mapped and production JARs.
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILcom/github/alexthe666/iceandfire/entity/EntityDragonBase;FFFFFF)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void dragonmaid$serviceArmor(PoseStack pose, MultiBufferSource buffers, int light,
            EntityDragonBase dragon, float limbSwing, float limbSwingAmount, float partialTick,
            float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo callback) {
        if (!ServiceDragonArmorTextures.hasCustomArmor(dragon)) return;
        var texture = ServiceDragonArmorTextures.texture(dragon);
        getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)),
                light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        DragonArmorOrnaments.render(dragon, getParentModel(), pose, buffers, light);
        callback.cancel();
    }
}
