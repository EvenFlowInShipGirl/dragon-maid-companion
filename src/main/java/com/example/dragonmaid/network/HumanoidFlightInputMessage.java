package com.example.dragonmaid.network;

import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public record HumanoidFlightInputMessage(int vehicle, boolean descend, boolean breathe, boolean strike, boolean guard) {
    public HumanoidFlightInputMessage(int vehicle, boolean descend, boolean breathe, boolean strike) {
        this(vehicle, descend, breathe, strike, false);
    }

    static void encode(HumanoidFlightInputMessage message, FriendlyByteBuf buffer) {
        buffer.writeVarInt(message.vehicle);
        buffer.writeByte((message.descend ? 1 : 0) | (message.breathe ? 2 : 0) | (message.strike ? 4 : 0)
                | (message.guard ? 8 : 0));
    }

    static HumanoidFlightInputMessage decode(FriendlyByteBuf buffer) {
        int vehicle = buffer.readVarInt();
        int flags = buffer.readUnsignedByte();
        return new HumanoidFlightInputMessage(vehicle, (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0, (flags & 8) != 0);
    }

    static void handle(HumanoidFlightInputMessage message, Supplier<NetworkEvent.Context> context) {
        var event = context.get();
        event.enqueueWork(() -> message.applyFor(event.getSender()));
        event.setPacketHandled(true);
    }

    public boolean applyFor(ServerPlayer player) {
        if (player == null || !(player.getVehicle() instanceof EntityDragonBase dragon)
                || dragon.getId() != vehicle || !HumanoidFlight.validRider(dragon, player)) return false;
        var flight = HumanoidFlight.of(dragon);
        boolean descending = descend && HumanoidFlight.validPilot(dragon, player);
        flight.setDescend(descending);
        flight.setRiderAttacks(breathe, strike);
        boolean guarding = guard && HumanoidFlight.emptyHands(player);
        flight.setRiderGuard(guarding);
        return guard ? guarding : !descend || descending || breathe || strike;
    }
}
