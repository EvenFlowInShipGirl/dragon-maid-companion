package com.example.dragonmaid.mixin;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.MiniatureForm;
import com.example.dragonmaid.combat.DragonCombatAccessories;
import com.example.dragonmaid.combat.NativeTailReach;
import com.example.dragonmaid.combat.FrostyTailParticles;
import com.example.dragonmaid.combat.LivingSealCombat;
import com.example.dragonmaid.combat.MiniatureMelee;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.entity.IafDragonLogic;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = IafDragonLogic.class, remap = false)
public abstract class DragonLogicMixin {
    @Shadow @Final private EntityDragonBase dragon;

    @Inject(method = "updateDragonAttack", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$attacks(CallbackInfo ci) {
        if (DragonForms.isHumanoid(dragon) || com.example.dragonmaid.combat.BondRescueGoal.sweeping(dragon)) {
            ci.cancel();
        } else if (dragon.level() instanceof ServerLevel level
                && dragon.getAnimation() == EntityDragonBase.ANIMATION_TAILWHACK
                && dragon.getAnimationTick() == 21 && NativeTailReach.enhanced(dragon)) {
            FrostyTailParticles.nativeSweep(level, dragon, NativeTailReach.radius(dragon));
        }
    }

    // IAF shares one distance check across attacks. Extend the selected bite or cold tail only.
    @Redirect(method = "updateDragonAttack", remap = false, at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;distanceTo(Lnet/minecraft/world/entity/Entity;)F", remap = true))
    private float dragonmaid$nativeMeleeReach(EntityDragonBase source, Entity target) {
        var animation = source.getAnimation();
        double multiplier = 1.0;
        if (animation == EntityDragonBase.ANIMATION_TAILWHACK && NativeTailReach.enhanced(source)) {
            multiplier = NativeTailReach.MULTIPLIER;
        } else if (animation == EntityDragonBase.ANIMATION_BITE) {
            multiplier = DragonCombatAccessories.clawRadius(source, 1.0);
        }
        if (MiniatureForm.hasDragonEffect(source)) {
            return MiniatureMelee.inReach(source, target, .65 * multiplier) ? 0F : Float.POSITIVE_INFINITY;
        }
        return (float) (source.distanceTo(target) / multiplier);
    }

    // Slow the time budget spent on sustained lightning breath, like the humanoid hunger cost.
    @Redirect(method = "updateDragonServer", at = @At(value = "FIELD",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;fireTicks:I",
            opcode = Opcodes.GETFIELD))
    private int dragonmaid$lightningBreathBudget(EntityDragonBase source) {
        int ticks = DragonForms.state(source).dragonmaid$getNativeBreathTicks();
        return source instanceof EntityLightningDragon && !DragonForms.isHumanoid(source)
                && DragonAccessories.enhancesBreath(source) ? (int) (ticks * 90L / 100) : ticks;
    }

    // Both autonomous and ridden native attacks use this method. Its vanilla
    // entity hurt invocations remain mapped even though IAF's method is not.
    @Redirect(method = "attackTarget", remap = false, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true))
    private boolean dragonmaid$nativeMelee(Entity victim, DamageSource source, float amount) {
        return LivingSealCombat.hit(dragon, LivingSealCombat.nativeMelee(dragon),
                () -> DragonCombatAccessories.melee(dragon, victim, source, amount,
                        dragon.getAnimation() == EntityDragonBase.ANIMATION_TAILWHACK));
    }
}
