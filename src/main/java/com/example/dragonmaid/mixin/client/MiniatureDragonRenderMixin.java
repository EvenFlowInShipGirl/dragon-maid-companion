package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.accessory.MiniatureForm;
import com.github.alexthe666.iceandfire.client.render.entity.RenderDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(RenderDragonBase.class)
public abstract class MiniatureDragonRenderMixin {
    @Redirect(method = "scale(Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;Lcom/mojang/blaze3d/vertex/PoseStack;F)V",
            remap = false, at = @At(value = "INVOKE", target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;getRenderSize()F"))
    private float dragonmaid$modelAndShadowScale(EntityDragonBase dragon) { return MiniatureForm.visualSize(dragon); }
}
