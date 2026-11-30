package com.example.dragonmaid.mixin.client;

import net.minecraft.client.renderer.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityRenderer.class)
public interface RendererAccessor {
    @Accessor("shadowRadius") void dragonmaid$setShadowRadius(float radius);
}
