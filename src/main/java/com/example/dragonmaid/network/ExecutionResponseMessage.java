package com.example.dragonmaid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

public record ExecutionResponseMessage(UUID token, boolean confirmed) {
    public static void encode(ExecutionResponseMessage message, FriendlyByteBuf buffer) {
        buffer.writeUUID(message.token);
        buffer.writeBoolean(message.confirmed);
    }
    public static ExecutionResponseMessage decode(FriendlyByteBuf buffer) {
        return new ExecutionResponseMessage(buffer.readUUID(), buffer.readBoolean());
    }
    public static void handle(ExecutionResponseMessage message, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> {
            if (context.getSender() != null)
                ExecutionConfirmation.respond(context.getSender(), message.token, message.confirmed);
        });
        context.setPacketHandled(true);
    }
}
