package com.example.dragonmaid.mixin;

import com.example.dragonmaid.accessory.MiniatureForm;
import com.example.dragonmaid.combat.MiniatureShoulder;
import com.example.dragonmaid.movement.MiniaturePerch;
import com.example.dragonmaid.movement.PerchFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityDragonBase.class)
abstract class DragonShoulderMixin extends TamableAnimal implements MiniatureShoulder.AimHolder {
    protected DragonShoulderMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    @Unique private int dragonmaid$perchTarget = -1;
    @Override public int dragonmaid$shoulderAim() { return dragonmaid$perchTarget; }
    @Override public void dragonmaid$shoulderAim(int id) { dragonmaid$perchTarget = id; }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        EntityDragonBase dragon = (EntityDragonBase) (Object) this;
        // The carrier's landing forwards its fall distance to each passenger.
        if (dragon.getVehicle() instanceof Player owner && MiniaturePerch.isCarriedBy(owner, dragon)) return false;
        return super.causeFallDamage(distance, multiplier, source);
    }

    // IAF's rideTick runs the dragon's full tick before positioning it. Clear old attack state
    // before even the first carried tick can advance an attack inherited from the ground.
    @Inject(method = "rideTick", at = @At("HEAD"))
    private void dragonmaid$endGroundAttack(CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        if (!(dragon.getVehicle() instanceof Player owner) || !PerchFlight.isCarrierDragon(owner, dragon)) return;
        var attack = dragon.getAnimation();
        if (attack == EntityDragonBase.ANIMATION_BITE || attack == EntityDragonBase.ANIMATION_SHAKEPREY
                || attack == EntityDragonBase.ANIMATION_WINGBLAST || attack == EntityDragonBase.ANIMATION_TAILWHACK) {
            dragon.setAnimation(EntityDragonBase.NO_ANIMATION);
            dragon.setAnimationTick(0);
        }
        if (dragon.isTackling()) dragon.setTackling(false);
        if (dragon.isHovering()) dragon.setHovering(false);
        if (dragon.isFlying()) dragon.setFlying(false);
    }

    // Native mouth positioning can restart SHAKEPREY and directly damage the passenger even
    // after the old animation was cleared. This method is only called for a victim, not a rider.
    @Inject(method = "updatePreyInMouth", at = @At("HEAD"), cancellable = true, remap = false)
    private void dragonmaid$releaseCarriedPrey(Entity prey, CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        if (dragon.getVehicle() instanceof Player owner && PerchFlight.isCarrierDragon(owner, dragon)) {
            if (!dragon.level().isClientSide && prey.getVehicle() == dragon) prey.stopRiding();
            ci.cancel();
        }
    }

    // Beta 5 positions the passenger first, then ejects it on held sneak or elytra flight.
    // Keep that positioning; our server input releases the entire group on a ground press.
    @Inject(method = "updateRiding", remap = false, cancellable = true,
            at = @At(value = "INVOKE", target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;getControlState()B"))
    private void dragonmaid$keepFlightPassengers(Entity vehicle, CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        if (vehicle instanceof Player player && PerchFlight.controlsDismount(player, dragon)) {
            MiniaturePerch.position(player, dragon);
            if (dragonmaid$perchTarget >= 0) MiniatureShoulder.faceTarget(dragon);
            ci.cancel();
        }
    }

    @Inject(method = "updateRiding", at = @At("TAIL"), remap = false)
    private void dragonmaid$aimWhenCarried(Entity vehicle, CallbackInfo ci) {
        if (dragonmaid$perchTarget >= 0) MiniatureShoulder.faceTarget((EntityDragonBase)(Object)this);
    }
    // In beta 5 this one stage check chooses shoulder carry vs mounting the adult
    // in the owner's empty-hand branch. Keep its native three-passenger limit and packets.
    @Redirect(method = "mobInteract", at = @At(value = "INVOKE", remap = false,
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;getDragonStage()I"), require = 1, allow = 1)
    private int dragonmaid$shoulderSize(EntityDragonBase dragon) {
        return MiniatureForm.isShoulderMini(dragon) ? 1 : dragon.getDragonStage();
    }
}
