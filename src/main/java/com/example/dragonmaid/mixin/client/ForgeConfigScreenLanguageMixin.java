package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.client.ConfigEntryLanguage;
import com.example.dragonmaid.config.GlobalBalanceConfig;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Mark only this mod's entries, once before the editor builds rows, search and subpages. */
@Pseudo
@Mixin(targets = "fuzs.forgeconfigscreens.client.gui.screens.ConfigScreen", remap = false)
public abstract class ForgeConfigScreenLanguageMixin {
    @Shadow @Final private Map<Object, ?> valueToData;
    @Shadow @Final @Mutable private List<?> screenEntries;
    @Shadow @Final @Mutable private List<?> searchEntries;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dragonmaid$hideInitializationFlag(CallbackInfo ci) {
        var internal = valueToData.entrySet().stream()
                .filter(entry -> GlobalBalanceConfig.internalEntry(entry.getKey()))
                .findFirst().orElse(null);
        if (internal == null) return;
        screenEntries = screenEntries.stream().filter(entry -> entry != internal.getValue()).toList();
        searchEntries = searchEntries.stream().filter(entry -> entry != internal.getValue()).toList();
    }

    @Inject(method = "create", at = @At("HEAD"))
    private static void dragonmaid$localize(Screen parent, Component title, ModConfig config,
            Map<Object, Object> entries, CallbackInfoReturnable<Object> cir) {
        if (!DragonMaid.MODID.equals(config.getModId()) || !(config.getSpec() instanceof ForgeConfigSpec spec)) return;
        for (var entry : entries.entrySet()) {
            if (!(entry.getValue() instanceof ConfigEntryLanguage translated)) continue;
            if (entry.getKey() instanceof ForgeConfigSpec.ConfigValue<?> value) {
                ForgeConfigSpec.ValueSpec metadata = spec.getRaw(value.getPath());
                if (metadata != null && metadata.getTranslationKey() != null)
                    translated.dragonmaid$languageKey(metadata.getTranslationKey());
            } else {
                translated.dragonmaid$languageKey("config.dragonmaid.category." + translated.dragonmaid$entryPath());
            }
        }
    }
}
