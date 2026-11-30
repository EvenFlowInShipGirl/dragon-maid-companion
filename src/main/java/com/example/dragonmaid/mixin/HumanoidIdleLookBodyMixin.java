package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.HumanoidIdleLook;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps deliberate head and body angles through vanilla's body-turn pass. */
@Mixin(Mob.class)
public abstract class HumanoidIdleLookBodyMixin {
    @Inject(method = "tickHeadTurn", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$preserveAim(float bodyYaw, float movement,
                                      CallbackInfoReturnable<Float> callback) {
        if (!((Object) this instanceof EntityDragonBase dragon)) return;
        if (HumanoidFlight.autonomousInAir(dragon)) {
            float facing = dragon.getYRot();
            dragon.setYBodyRot(facing);
            dragon.setYHeadRot(Mth.rotateIfNecessary(dragon.getYHeadRot(), facing, dragon.getMaxHeadYRot()));
            callback.setReturnValue(movement);
        } else if (HumanoidIdleLook.seatedGlance(dragon)) {
            HumanoidIdleLook.limitSeatedHead(dragon);
            callback.setReturnValue(movement);
        }
    }
}
