package com.example.dragonmaid.mixin;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.DragonAccessoryBehavior;
import com.example.dragonmaid.combat.HumanoidRoar;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.citadel.animation.Animation;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preserve native roar sounds and keep humanoid battle cries under their own scheduler. */
@Mixin(EntityDragonBase.class)
public abstract class DragonRoarAccessoryMixin {
    @Redirect(method = "roar", remap = false, at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;setAnimation(Lcom/github/alexthe666/citadel/animation/Animation;)V"))
    private void dragonmaid$startNativeRoarAnimation(EntityDragonBase dragon, Animation animation) {
        if (DragonForms.isHumanoid(dragon)) return;
        dragon.setAnimation(animation);
        HumanoidRoar.onNativeRoar(dragon);
    }

    @Inject(method = "roar", remap = false, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"),
            cancellable = true)
    private void dragonmaid$skipNativeRoarEffectsInHumanForm(CallbackInfo ci) {
        if (DragonForms.isHumanoid((EntityDragonBase) (Object) this)) ci.cancel();
    }

    @ModifyArg(method = "roar", remap = false, at = @At(value = "INVOKE", remap = true, ordinal = 0,
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;playSound(Lnet/minecraft/sounds/SoundEvent;FF)V"),
            index = 2)
    private float dragonmaid$scaleChildVoiceOffsetWithEpicRoar(float pitch) {
        var dragon = (EntityDragonBase) (Object) this;
        // The head-sound hook adds .5 for stage III humanoids. The deep roar scales that offset by .7 too.
        return DragonForms.isHumanoid(dragon) && dragon.getDragonStage() == 3 ? pitch - .15F : pitch;
    }

    @Redirect(method = "roar", remap = false, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;addEffect(Lnet/minecraft/world/effect/MobEffectInstance;)Z", remap = true))
    private boolean dragonmaid$enhanceNativeRoar(LivingEntity target, MobEffectInstance original) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        if (!dragon.level().isClientSide && !DragonForms.isHumanoid(dragon)
                && (original.getEffect() == MobEffects.DAMAGE_BOOST || original.getEffect() == MobEffects.WEAKNESS)
                && DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.ROAR_MAJESTY)) {
            original = new MobEffectInstance(original.getEffect(), Math.round(original.getDuration() * 1.25F), 1,
                    original.isAmbient(), original.isVisible(), original.showIcon());
        }
        return target.addEffect(original);
    }
}
