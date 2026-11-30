package com.example.dragonmaid.network;

import com.example.dragonmaid.client.ClientBreathWaves;
import com.example.dragonmaid.combat.BreathFan;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;
import java.util.UUID;

/** One server-to-client message per front, not per particle. */
public record BreathWaveMessage(ResourceLocation dimension, BreathFan fan, boolean ice, long gameTime,
                                int sourceId, UUID sourceUuid) {
    public BreathWaveMessage(ResourceLocation dimension, BreathFan fan, boolean ice, long gameTime) {
        this(dimension, fan, ice, gameTime, -1, null);
    }
    public static void encode(BreathWaveMessage message, FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(message.dimension);
        writeVector(buffer, message.fan.origin());
        writeVector(buffer, message.fan.forward());
        buffer.writeDouble(message.fan.range());
        buffer.writeDouble(message.fan.halfAngle());
        buffer.writeDouble(message.fan.speed());
        buffer.writeBoolean(message.ice);
        buffer.writeLong(message.gameTime);
        buffer.writeBoolean(message.sourceUuid != null);
        if (message.sourceUuid != null) { buffer.writeVarInt(message.sourceId); buffer.writeUUID(message.sourceUuid); }
    }
    public static BreathWaveMessage decode(FriendlyByteBuf buffer) {
        var dimension = buffer.readResourceLocation();
        var fan = new BreathFan(readVector(buffer), readVector(buffer), buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
        boolean ice = buffer.readBoolean();
        long time = buffer.readLong();
        // Historical replays ended immediately after gameTime.
        if (!buffer.isReadable() || !buffer.readBoolean()) return new BreathWaveMessage(dimension, fan, ice, time);
        return new BreathWaveMessage(dimension, fan, ice, time, buffer.readVarInt(), buffer.readUUID());
    }
    private static void writeVector(FriendlyByteBuf buffer, Vec3 vector) {
        buffer.writeDouble(vector.x); buffer.writeDouble(vector.y); buffer.writeDouble(vector.z);
    }
    private static Vec3 readVector(FriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }
    public static void handle(BreathWaveMessage message, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientBreathWaves.accept(message)));
        context.setPacketHandled(true);
    }
}
