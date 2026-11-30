package com.example.dragonmaid.mixin;

import com.example.dragonmaid.movement.PerchFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.message.MessageStartRidingMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** A delayed IAF release (e.g. before the client learns a dragon is miniaturized)
 * must not undo the server's flight controls. Only the original handler's baby-release branch is gated. */
@Mixin(value = MessageStartRidingMob.Handler.class, remap = false)
abstract class PerchReleaseMessageMixin {
    @Redirect(method = "lambda$handle$0", at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/entity/TamableAnimal;stopRiding()V"))
    private static void dragonmaid$ignoreHeldSneakRelease(TamableAnimal animal) {
        if (animal instanceof EntityDragonBase dragon && dragon.getVehicle() instanceof Player owner
                && PerchFlight.controlsDismount(owner, dragon)) return;
        animal.stopRiding();
    }
}
