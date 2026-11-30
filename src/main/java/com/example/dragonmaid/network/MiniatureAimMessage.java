package com.example.dragonmaid.network;

import com.example.dragonmaid.combat.MiniatureShoulder;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

/** Sent on target changes and initial tracking, never per rotation tick. */
public record MiniatureAimMessage(ResourceLocation dimension, int dragonId, UUID dragonUuid, int targetId) {
    public static MiniatureAimMessage of(EntityDragonBase dragon, int targetId) {
        return new MiniatureAimMessage(dragon.level().dimension().location(), dragon.getId(), dragon.getUUID(), targetId);
    }
    public static void encode(MiniatureAimMessage m, FriendlyByteBuf out) {
        out.writeResourceLocation(m.dimension); out.writeVarInt(m.dragonId); out.writeUUID(m.dragonUuid); out.writeVarInt(m.targetId);
    }
    public static MiniatureAimMessage decode(FriendlyByteBuf in) {
        return new MiniatureAimMessage(in.readResourceLocation(), in.readVarInt(), in.readUUID(), in.readVarInt());
    }
    public static void handle(MiniatureAimMessage m, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> Client.apply(m)));
        context.setPacketHandled(true);
    }
    private static final class Client {
        static void apply(MiniatureAimMessage m) {
            var world = net.minecraft.client.Minecraft.getInstance().level;
            if (world != null && world.dimension().location().equals(m.dimension)
                    && world.getEntity(m.dragonId) instanceof EntityDragonBase dragon && dragon.getUUID().equals(m.dragonUuid))
                ((MiniatureShoulder.AimHolder) dragon).dragonmaid$shoulderAim(m.targetId);
        }
    }
}
