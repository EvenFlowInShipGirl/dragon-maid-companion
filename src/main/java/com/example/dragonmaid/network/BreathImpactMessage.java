package com.example.dragonmaid.network;

import com.example.dragonmaid.client.ClientBreathWaves;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** At most six successful hit positions per wave/tick, never individual particle packets. */
public record BreathImpactMessage(ResourceLocation dimension, long waveId, long gameTime, boolean ice, List<Vec3> points) {
    public BreathImpactMessage { points = List.copyOf(points); if (points.size() > 6) throw new IllegalArgumentException("Too many impact points"); }
    public static void encode(BreathImpactMessage m, FriendlyByteBuf b) {
        b.writeResourceLocation(m.dimension); b.writeLong(m.waveId); b.writeLong(m.gameTime); b.writeBoolean(m.ice);
        b.writeVarInt(m.points.size()); for(var p:m.points) {b.writeDouble(p.x);b.writeDouble(p.y);b.writeDouble(p.z);}
    }
    public static BreathImpactMessage decode(FriendlyByteBuf b) {
        var dimension=b.readResourceLocation();long id=b.readLong(),time=b.readLong();boolean ice=b.readBoolean();
        int count=b.readVarInt();if(count<0||count>6)throw new IllegalArgumentException("Invalid impact count");
        List<Vec3> points=new ArrayList<>(count);
        for(int i=0;i<count;i++)points.add(new Vec3(b.readDouble(),b.readDouble(),b.readDouble()));
        return new BreathImpactMessage(dimension,id,time,ice,points);
    }
    public static void handle(BreathImpactMessage m,Supplier<NetworkEvent.Context> supplier) {
        var context=supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientBreathWaves.impact(m)));
        context.setPacketHandled(true);
    }
}
