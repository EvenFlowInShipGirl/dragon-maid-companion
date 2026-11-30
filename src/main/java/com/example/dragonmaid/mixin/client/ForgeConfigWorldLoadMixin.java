package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.config.GlobalBalanceConfig;
import java.nio.file.Path;
import net.minecraftforge.fml.config.ModConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "fuzs.forgeconfigscreens.client.gui.components.ConfigWorldSelectionList$ConfigWorldListEntry", remap = false)
public abstract class ForgeConfigWorldLoadMixin {
    @Inject(method = "loadModConfig(Lnet/minecraftforge/fml/config/ModConfig;Ljava/nio/file/Path;)V", at = @At("RETURN"))
    private static void dragonmaid$seedWorldFile(ModConfig config, Path basePath, CallbackInfo ci) {
        GlobalBalanceConfig.initializeWorld(config);
    }
}
