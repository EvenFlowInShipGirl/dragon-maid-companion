package com.example.dragonmaid.network;

import com.example.dragonmaid.animation.BreathState;
import com.example.dragonmaid.client.ClientBreathAnimations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

public record BreathAnimationMessage(ResourceLocation dimension, int entityId, UUID uuid, BreathState state) {
    public static void encode(BreathAnimationMessage m, FriendlyByteBuf b) {
        b.writeResourceLocation(m.dimension); b.writeVarInt(m.entityId); b.writeUUID(m.uuid);
        var s = m.state;
        b.writeLong(s.round()); b.writeVarInt(s.revision()); b.writeVarInt(s.phase()); b.writeBoolean(s.lightning());
        b.writeLong(s.prepareAt()); b.writeVarInt(s.prepareTicks()); b.writeLong(s.firstAt()); b.writeLong(s.shotAt());
        b.writeVarInt(s.sequence()); b.writeVarInt(s.shotType()); b.writeLong(s.endedAt());
    }
    public static BreathAnimationMessage decode(FriendlyByteBuf b) {
        return new BreathAnimationMessage(b.readResourceLocation(), b.readVarInt(), b.readUUID(),
                new BreathState(b.readLong(), b.readVarInt(), b.readVarInt(), b.readBoolean(),
                        b.readLong(), b.readVarInt(), b.readLong(), b.readLong(), b.readVarInt(), b.readVarInt(), b.readLong()));
    }
    public static void handle(BreathAnimationMessage message, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientBreathAnimations.accept(message)));
        context.setPacketHandled(true);
    }
}
