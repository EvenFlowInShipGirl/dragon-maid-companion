package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.config.GlobalBalanceConfig;
import com.example.dragonmaid.config.DragonMaidClientConfig;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.config.ModConfig;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "fuzs.forgeconfigscreens.client.gui.components.ConfigSelectionList$ConfigListEntry", remap = false)
public abstract class ForgeConfigFileLabelMixin {
    @Shadow @Final private ModConfig config;
    @Shadow @Final @Mutable private Component nameComponent;
    @Shadow @Final @Mutable private Component typeComponent;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dragonmaid$translatedFile(CallbackInfo ci) {
        if (config.getSpec() == GlobalBalanceConfig.GAMEPLAY || config.getSpec() == GlobalBalanceConfig.RECALL) {
            nameComponent = Component.translatable(config.getSpec() == GlobalBalanceConfig.GAMEPLAY
                    ? "config.dragonmaid.file.gameplay" : "config.dragonmaid.file.recall");
            typeComponent = Component.translatable("config.dragonmaid.scope.global");
        } else if (GlobalBalanceConfig.worldOverride(config)) {
            nameComponent = Component.translatable(config.getSpec() == GlobalBalanceConfig.WORLD_GAMEPLAY
                    ? "config.dragonmaid.file.worldGameplay" : "config.dragonmaid.file.worldRecall");
            typeComponent = Component.translatable("config.dragonmaid.scope.world");
        } else if (config.getSpec() == DragonMaidClientConfig.SPEC) {
            nameComponent = Component.translatable("config.dragonmaid.file.client");
            typeComponent = Component.translatable("config.dragonmaid.scope.client");
        }
    }
}
