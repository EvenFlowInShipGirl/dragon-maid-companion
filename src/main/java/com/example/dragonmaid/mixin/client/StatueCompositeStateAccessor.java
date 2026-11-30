package com.example.dragonmaid.mixin.client;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderType.CompositeState.class)
public interface StatueCompositeStateAccessor {
    @Accessor("textureState") RenderStateShard.EmptyTextureStateShard dragonmaid$statueTextureState();
}
