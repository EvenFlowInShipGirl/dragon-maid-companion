package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.combat.HumanoidMeleeMode;
import com.example.dragonmaid.config.DragonMaidClientConfig.Appearance;
import com.example.dragonmaid.config.DragonMaidClientConfig.Voice;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "fuzs.forgeconfigscreens.client.gui.screens.ConfigScreen$EnumEntry", remap = false)
public abstract class ForgeConfigMeleeValueMixin {
    @Inject(method = "valueToString(Ljava/lang/Enum;)Ljava/lang/String;", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$translatedValue(Enum<?> value, CallbackInfoReturnable<String> cir) {
        if (value instanceof HumanoidMeleeMode mode)
            cir.setReturnValue(Component.translatable(mode.translationKey()).getString());
        else if (value instanceof Appearance appearance)
            cir.setReturnValue(Component.translatable(appearance.translationKey()).getString());
        else if (value instanceof Voice voice)
            cir.setReturnValue(Component.translatable(voice.translationKey()).getString());
    }
}
