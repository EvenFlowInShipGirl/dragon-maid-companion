package com.example.dragonmaid.mixin;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.data.InjuryRecovery;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityDragonBase.class)
public abstract class DragonInjuryMixin extends TamableAnimal {
    protected DragonInjuryMixin(EntityType<? extends TamableAnimal> type, Level level) { super(type, level); }

    @Inject(method = "die", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$fallInsteadOfDying(DamageSource source, CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        if (HumanoidLife.isInjured(dragon) || dragon.isTame() && !dragon.isModelDead()
                && !DragonForms.state(dragon).dragonmaid$isExecuted()) {
            boolean newlyInjured = !dragon.isModelDead();
            setHealth(0);
            dragon.setModelDead(true);
            if (newlyInjured && HumanoidLife.isInjured(dragon))
                com.example.dragonmaid.data.InjuryAnnouncement.notifyOwner(dragon);
            dragon.ejectPassengers();
            dragon.setTarget(null);
            dragon.getNavigation().stop();
            dead = false;
            deathTime = 0;
            ci.cancel(); // No death loot, kill credit or removal for a recoverable injury.
        }
    }

    @Inject(method = "tickDeath", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$preserveInjury(CallbackInfo ci) {
        if (HumanoidLife.isInjured((EntityDragonBase)(Object)this)) {
            deathTime = 0;
            ejectPassengers();
            ci.cancel(); // Includes young dragons whose native harvest threshold is zero.
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$zeroHealthProtection(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (HumanoidLife.isInjured((EntityDragonBase)(Object)this) && getHealth() <= 0) cir.setReturnValue(false);
    }

    @Redirect(method = {"hurt", "isAlliedTo"}, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;isModelDead()Z"))
    private boolean dragonmaid$damageHealingDragon(EntityDragonBase dragon) {
        // Keep native damage and owner/team rules; a healing dragon is not allied to every projectile shooter.
        return dragon.isModelDead() && !(HumanoidLife.isInjured(dragon) && getHealth() > 0);
    }

    @Override public void heal(float amount) {
        if (HumanoidLife.isInjured((EntityDragonBase)(Object)this)) {
            if (!level().isClientSide) {
                float accepted = ForgeEventFactory.onLivingHeal(this, amount);
                if (accepted > 0) setHealth(getHealth() + accepted);
            }
        } else super.heal(amount);
    }

    @Override public boolean canBeHitByProjectile() {
        return (!HumanoidLife.isInjured((EntityDragonBase)(Object)this) || getHealth() > 0)
                && super.canBeHitByProjectile();
    }

    @Inject(method = "growDragon", remap = false, at = @At("HEAD"), cancellable = true)
    private void dragonmaid$noGrowthWhileInjured(int days, CallbackInfo ci) {
        if (HumanoidLife.isInjured((EntityDragonBase)(Object)this)) ci.cancel();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void dragonmaid$recover(CallbackInfo ci) {
        if (!level().isClientSide) InjuryRecovery.tick((EntityDragonBase)(Object)this);
    }
}
