package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.combat.HumanoidMeleeMode;
import com.example.dragonmaid.config.DragonMaidClientConfig.Appearance;
import com.example.dragonmaid.config.DragonMaidClientConfig.Voice;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "fuzs.forgeconfigscreens.client.gui.screens.EditEnumScreen$EnumList$Entry", remap = false)
public abstract class ForgeConfigMeleeLabelMixin {
    @Shadow @Final private Enum<?> value;
    @Shadow @Final @Mutable private Component name;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dragonmaid$translatedLabel(CallbackInfo ci) {
        if (value instanceof HumanoidMeleeMode mode) name = Component.translatable(mode.translationKey());
        else if (value instanceof Appearance appearance) name = Component.translatable(appearance.translationKey());
        else if (value instanceof Voice voice) name = Component.translatable(voice.translationKey());
    }
}
