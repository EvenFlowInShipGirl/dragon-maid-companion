package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.ConfigEntryLanguage;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "fuzs.forgeconfigscreens.client.gui.data.EntryData", remap = false)
public abstract class ForgeConfigEntryLanguageMixin implements ConfigEntryLanguage {
    @Shadow @Final private String path;
    @Unique private String dragonmaid$key;
    @Unique private Component dragonmaid$title;

    @Override public String dragonmaid$entryPath() { return path; }
    @Override public void dragonmaid$languageKey(String key) {
        dragonmaid$key = key;
        dragonmaid$title = Component.translatable(key);
    }

    @Inject(method = "getTitle", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$title(CallbackInfoReturnable<Component> cir) {
        if (dragonmaid$key != null && I18n.exists(dragonmaid$key)) cir.setReturnValue(dragonmaid$title);
    }

    @Inject(method = "getComment", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$description(CallbackInfoReturnable<String> cir) {
        if (dragonmaid$key != null && I18n.exists(dragonmaid$key + ".tooltip"))
            cir.setReturnValue(I18n.get(dragonmaid$key + ".tooltip"));
    }
}
