package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.config.GlobalBalanceConfig;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.config.ModConfig;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.Map;

/** Keep internal synchronization files out of the user-facing config selector. */
@Pseudo
@Mixin(targets = "fuzs.forgeconfigscreens.client.gui.screens.SelectConfigScreen", remap = false)
public abstract class ForgeConfigSelectionMixin {
    @Shadow @Final @Mutable private Map<ModConfig, ?> configs;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dragonmaid$globalFiles(CallbackInfo ci) {
        if (configs.keySet().stream().noneMatch(GlobalBalanceConfig::transport)) return;
        Minecraft minecraft = Minecraft.getInstance();
        boolean remote = minecraft.level != null && minecraft.getSingleplayerServer() == null;
        var visible = new java.util.LinkedHashMap<>(configs);
        visible.keySet().removeIf(config -> GlobalBalanceConfig.transport(config)
                || remote && GlobalBalanceConfig.worldOverride(config));
        configs = visible;
    }
}
