package com.example.dragonmaid.mixin;

import com.example.dragonmaid.data.DragonForms;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class MountedDragonInventoryMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "handlePlayerCommand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V", shift = At.Shift.AFTER),
            cancellable = true)
    private void dragonmaid$openRiddenDragonInventory(ServerboundPlayerCommandPacket packet, CallbackInfo ci) {
        if (packet.getAction() != ServerboundPlayerCommandPacket.Action.OPEN_INVENTORY
                || player.containerMenu != player.inventoryMenu) return;
        var dragon = DragonForms.managedMount(player);
        if (dragon == null) return;
        // An earlier input packet can still be holding sneak while the mount is in the air.
        player.setShiftKeyDown(false);
        dragon.openInventory(player);
        ci.cancel();
    }
}
