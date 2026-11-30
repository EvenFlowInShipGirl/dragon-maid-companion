package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.BladeMovementInput;
import com.example.dragonmaid.item.BladeEnchantments;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Entity.class)
abstract class KatanaMovementMixin {
    @ModifyVariable(method = "moveRelative", at = @At("HEAD"), argsOnly = true)
    private float dragonmaid$scaleKatanaMovement(float speed) {
        if ((Object) this instanceof LocalPlayer player) {
            if (BladeMovementInput.charging(player))
                return speed * BladeEnchantments.chargeMovement(player.getUseItem());
            if (BladeMovementInput.windstepDraw(player))
                return speed * BladeEnchantments.chargeMovement(player.getMainHandItem());
        }
        return speed;
    }
}
