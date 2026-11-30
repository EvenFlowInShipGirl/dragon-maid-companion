package com.example.dragonmaid.network;

import com.example.dragonmaid.animation.TailSweepState;
import com.example.dragonmaid.client.ClientTailSweepAnimations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

public record TailSweepMessage(ResourceLocation dimension, int entityId, UUID uuid, TailSweepState state) {
    public static void encode(TailSweepMessage message, FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(message.dimension);
        buffer.writeVarInt(message.entityId);
        buffer.writeUUID(message.uuid);
        TailSweepState state = message.state;
        buffer.writeLong(state.round());
        buffer.writeVarInt(state.revision());
        buffer.writeLong(state.startedAt());
        buffer.writeFloat(state.yaw());
        buffer.writeLong(state.cancelledAt());
    }

    public static TailSweepMessage decode(FriendlyByteBuf buffer) {
        return new TailSweepMessage(buffer.readResourceLocation(), buffer.readVarInt(), buffer.readUUID(),
                new TailSweepState(buffer.readLong(), buffer.readVarInt(), buffer.readLong(),
                        buffer.readFloat(), buffer.readLong()));
    }

    public static void handle(TailSweepMessage message, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientTailSweepAnimations.accept(message)));
        context.setPacketHandled(true);
    }
}
