package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.config.DragonMaidClientConfig;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityBoundSoundInstance.class)
abstract class HumanoidDragonVoiceSoundMixin extends AbstractTickableSoundInstance {
    @Unique private EntityDragonBase dragonmaid$voiceDragon;

    protected HumanoidDragonVoiceSoundMixin(SoundEvent sound, SoundSource source, RandomSource random) {
        super(sound, source, random);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dragonmaid$locateVoice(SoundEvent sound, SoundSource source, float volume, float pitch,
            Entity entity, long seed, CallbackInfo ci) {
        if (entity instanceof EntityDragonBase dragon && DragonForms.isHumanoid(dragon) && dragonmaid$isDragonCall(sound)) {
            dragonmaid$voiceDragon = dragon;
            y = dragon.getEyeY();
        }
    }

    @Inject(method = "canPlaySound", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$muteOwnedVoice(CallbackInfoReturnable<Boolean> cir) {
        if (dragonmaid$voiceDragon == null || DragonMaidClientConfig.voice() != DragonMaidClientConfig.Voice.OFF) return;
        var player = Minecraft.getInstance().player;
        if (player != null && player.getUUID().equals(dragonmaid$voiceDragon.getOwnerUUID())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void dragonmaid$followHead(CallbackInfo ci) {
        if (dragonmaid$voiceDragon != null) y = dragonmaid$voiceDragon.getEyeY();
    }

    @Unique
    private static boolean dragonmaid$isDragonCall(SoundEvent sound) {
        var id = sound.getLocation();
        if (!id.getNamespace().equals("iceandfire")) return false;
        String path = id.getPath();
        return (path.startsWith("firedragon_") || path.startsWith("icedragon_") || path.startsWith("lightningdragon_"))
                && (path.endsWith("_idle") || path.endsWith("_hurt") || path.endsWith("_death") || path.endsWith("_roar"));
    }
}
