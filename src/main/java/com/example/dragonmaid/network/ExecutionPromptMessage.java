package com.example.dragonmaid.network;

import com.example.dragonmaid.client.ExecutionPrompt;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

public record ExecutionPromptMessage(UUID dragon, UUID token, Component name) {
    public static void encode(ExecutionPromptMessage message, FriendlyByteBuf buffer) {
        buffer.writeUUID(message.dragon);
        buffer.writeUUID(message.token);
        buffer.writeComponent(message.name);
    }
    public static ExecutionPromptMessage decode(FriendlyByteBuf buffer) {
        return new ExecutionPromptMessage(buffer.readUUID(), buffer.readUUID(), buffer.readComponent());
    }
    public static void handle(ExecutionPromptMessage message, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ExecutionPrompt.open(message)));
        context.setPacketHandled(true);
    }
}
