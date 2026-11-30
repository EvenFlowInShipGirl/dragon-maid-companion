package com.example.dragonmaid.mixin;

import com.example.dragonmaid.menu.DragonPanelInteraction;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonPart;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerDragonPanelMixin {
    // TAIL is only the final, unhandled return. In particular it never overrides
    // a canceled Forge EntityInteract event, even if its cancellation result is PASS.
    @Inject(method = "interactOn", at = @At("TAIL"), cancellable = true)
    private void dragonmaid$handleCompanionClick(Entity entity, InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> result) {
        if (result.getReturnValue() != InteractionResult.PASS) return;
        Player player = (Player)(Object)this;
        if (entity instanceof EntityDragonBase dragon) {
            result.setReturnValue(DragonPanelInteraction.afterPass(dragon, player, InteractionResult.PASS));
        } else if (entity instanceof EntityDragonPart part && player.level().isClientSide() && player.isShiftKeyDown()
                && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()
                && DragonForms.multipartParent(part) instanceof EntityDragonBase dragon && !DragonForms.isHumanoid(dragon)) {
            // Match the server's parent interaction so the native detail screen has the correct client dragon.
            result.setReturnValue(DragonPanelInteraction.afterPass(dragon, player, InteractionResult.PASS));
        }
    }
}
