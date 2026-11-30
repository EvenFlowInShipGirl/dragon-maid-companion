package com.example.dragonmaid.network;

import com.example.dragonmaid.menu.RecallMenu;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

public record RecallRequestMessage(int menuId, UUID dragon, int quotedCost) {
    public static void encode(RecallRequestMessage message, FriendlyByteBuf out) {
        out.writeVarInt(message.menuId); out.writeUUID(message.dragon); out.writeVarInt(message.quotedCost);
    }
    public static RecallRequestMessage decode(FriendlyByteBuf in) {
        return new RecallRequestMessage(in.readVarInt(), in.readUUID(), in.readVarInt());
    }
    public static void handle(RecallRequestMessage message, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> {
            var player = context.getSender();
            if (player != null && player.containerMenu instanceof RecallMenu menu && menu.containerId == message.menuId)
                menu.recall(player, message.dragon, message.quotedCost);
        });
        context.setPacketHandled(true);
    }
}
