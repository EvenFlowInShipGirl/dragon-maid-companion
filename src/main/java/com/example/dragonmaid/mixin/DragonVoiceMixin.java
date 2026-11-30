package com.example.dragonmaid.mixin;

import com.example.dragonmaid.accessory.MiniatureForm;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.misc.IafSoundRegistry;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep the native voice recordings appropriate to the dragon's displayed form. */
@Mixin({EntityFireDragon.class, EntityIceDragon.class, EntityLightningDragon.class})
abstract class DragonVoiceMixin {
    @Unique
    private SoundEvent dragonmaid$formVoice(int kind) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        boolean humanoid = DragonForms.isHumanoid(dragon);
        if (!humanoid && !MiniatureForm.hasDragonEffect(dragon)) return null;
        // Ice and Fire uses the teen recordings for stage III, and child recordings for I and II.
        boolean teen = humanoid && dragon.getDragonStage() >= 5;
        if (dragon instanceof EntityIceDragon) {
            return switch (kind) {
                case 0 -> teen ? IafSoundRegistry.ICEDRAGON_TEEN_IDLE : IafSoundRegistry.ICEDRAGON_CHILD_IDLE;
                case 1 -> teen ? IafSoundRegistry.ICEDRAGON_TEEN_HURT : IafSoundRegistry.ICEDRAGON_CHILD_HURT;
                case 2 -> teen ? IafSoundRegistry.ICEDRAGON_TEEN_DEATH : IafSoundRegistry.ICEDRAGON_CHILD_DEATH;
                default -> teen ? IafSoundRegistry.ICEDRAGON_TEEN_ROAR : IafSoundRegistry.ICEDRAGON_CHILD_ROAR;
            };
        }
        if (dragon instanceof EntityLightningDragon) {
            return switch (kind) {
                case 0 -> teen ? IafSoundRegistry.LIGHTNINGDRAGON_TEEN_IDLE : IafSoundRegistry.LIGHTNINGDRAGON_CHILD_IDLE;
                case 1 -> teen ? IafSoundRegistry.LIGHTNINGDRAGON_TEEN_HURT : IafSoundRegistry.LIGHTNINGDRAGON_CHILD_HURT;
                case 2 -> teen ? IafSoundRegistry.LIGHTNINGDRAGON_TEEN_DEATH : IafSoundRegistry.LIGHTNINGDRAGON_CHILD_DEATH;
                default -> teen ? IafSoundRegistry.LIGHTNINGDRAGON_TEEN_ROAR : IafSoundRegistry.LIGHTNINGDRAGON_CHILD_ROAR;
            };
        }
        return switch (kind) {
            case 0 -> teen ? IafSoundRegistry.FIREDRAGON_TEEN_IDLE : IafSoundRegistry.FIREDRAGON_CHILD_IDLE;
            case 1 -> teen ? IafSoundRegistry.FIREDRAGON_TEEN_HURT : IafSoundRegistry.FIREDRAGON_CHILD_HURT;
            case 2 -> teen ? IafSoundRegistry.FIREDRAGON_TEEN_DEATH : IafSoundRegistry.FIREDRAGON_CHILD_DEATH;
            default -> teen ? IafSoundRegistry.FIREDRAGON_TEEN_ROAR : IafSoundRegistry.FIREDRAGON_CHILD_ROAR;
        };
    }

    @Inject(method = "getAmbientSound", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$formIdle(CallbackInfoReturnable<SoundEvent> cir) {
        var sound = dragonmaid$formVoice(0);
        if (sound != null) cir.setReturnValue(sound);
    }

    @Inject(method = "getHurtSound", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$formHurt(DamageSource source, CallbackInfoReturnable<SoundEvent> cir) {
        var sound = dragonmaid$formVoice(1);
        if (sound != null) cir.setReturnValue(sound);
    }

    @Inject(method = "getDeathSound", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$formDeath(CallbackInfoReturnable<SoundEvent> cir) {
        var sound = dragonmaid$formVoice(2);
        if (sound != null) cir.setReturnValue(sound);
    }

    @Inject(method = "getRoarSound", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$formRoar(CallbackInfoReturnable<SoundEvent> cir) {
        var sound = dragonmaid$formVoice(3);
        if (sound != null) cir.setReturnValue(sound);
    }
}
