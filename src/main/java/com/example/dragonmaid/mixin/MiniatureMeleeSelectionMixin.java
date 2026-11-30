package com.example.dragonmaid.mixin;

import com.example.dragonmaid.accessory.MiniatureForm;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafDragonAttacks.Ground;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityDragonBase.class)
abstract class MiniatureMeleeSelectionMixin {
    @Inject(method = "randomizeAttacks", remap = false, at = @At("RETURN"))
    private void dragonmaid$preferWingsOnGround(CallbackInfo ci) {
        EntityDragonBase dragon = (EntityDragonBase)(Object)this;
        // IAF also rolls an attack in its constructor, before dragon data has been initialized.
        if (!dragon.onGround() || dragon.level().isClientSide || !MiniatureForm.isMatureMini(dragon)
                || dragon.isPassenger() || dragon.isFlying() || dragon.isHovering()
                || dragon.getControllingPassenger() != null) return;
        // IAF rolls five equally likely ground attacks. Keep bite, half the tails and
        // half the grabs; the close-range breath slot becomes a wing attack as well.
        Ground choice = dragon.groundAttack;
        if (choice == Ground.FIRE || ((choice == Ground.TAIL_WHIP || choice == Ground.SHAKE_PREY)
                && dragon.getRandom().nextBoolean())) {
            dragon.groundAttack = Ground.WING_BLAST;
        }
    }
}
