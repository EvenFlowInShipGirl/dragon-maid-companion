package com.example.dragonmaid.mixin.client;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(RenderType.class)
public interface WingRenderTypeAccessor {
    @Accessor("sortOnUpload") boolean dragonmaid$wingSortOnUpload();
}
