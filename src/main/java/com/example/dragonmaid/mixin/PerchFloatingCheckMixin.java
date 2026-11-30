package com.example.dragonmaid.mixin;

import com.example.dragonmaid.movement.PerchFlight;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.objectweb.asm.Opcodes;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class PerchFloatingCheckMixin {
    @Shadow public ServerPlayer player;
    @Shadow private double lastGoodY;
    @Shadow private boolean clientIsFloating;
    @Shadow private boolean clientVehicleIsFloating;

    // Let vanilla and other mods finish their flight checks first. Redirecting
    // isFlightAllowed competes with other legitimate flight implementations.
    @Inject(method = "handleMovePlayer", at = @At(value = "FIELD",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clientIsFloating:Z",
            opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER), require = 1, allow = 1)
    private void dragonmaid$allowCarriedMovement(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (clientIsFloating && player.isVehicle()
                && PerchFlight.allowsFloating(player, packet.getY(lastGoodY) - lastGoodY))
            clientIsFloating = false;
    }

    @Inject(method = "handleMoveVehicle", at = @At(value = "FIELD",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clientVehicleIsFloating:Z",
            opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER), require = 1, allow = 1)
    private void dragonmaid$allowHumanoidFlight(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
        if (clientVehicleIsFloating && player.getVehicle() instanceof EntityDragonBase dragon
                && HumanoidFlight.airborne(dragon) && HumanoidFlight.validPilot(dragon, player))
            clientVehicleIsFloating = false;
    }
}
