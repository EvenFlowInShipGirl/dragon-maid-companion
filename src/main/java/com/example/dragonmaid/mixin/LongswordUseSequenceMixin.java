package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.LongswordParry;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class LongswordUseSequenceMixin implements LongswordParry.UseSequence {
    @Unique private int dragonmaid$handlingUseSequence = -1;

    @Inject(method = "handleUseItem", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ServerPlayerGameMode;useItem(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;"))
    private void dragonmaid$beginItemUse(ServerboundUseItemPacket packet, CallbackInfo ci) {
        dragonmaid$handlingUseSequence = packet.getSequence();
    }

    @Inject(method = "handleUseItem", at = @At("RETURN"))
    private void dragonmaid$finishItemUse(ServerboundUseItemPacket packet, CallbackInfo ci) {
        dragonmaid$handlingUseSequence = -1;
    }

    @Override public int dragonmaid$useItemSequence() { return dragonmaid$handlingUseSequence; }
}
