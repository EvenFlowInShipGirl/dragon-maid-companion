package com.example.dragonmaid.network;

import com.example.dragonmaid.accessory.MiniatureForm;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public record MiniatureSizeMessage(ResourceLocation dimension, int id, UUID uuid, boolean small, boolean worn) {
    public static MiniatureSizeMessage of(EntityDragonBase dragon) {
        return new MiniatureSizeMessage(dragon.level().dimension().location(), dragon.getId(), dragon.getUUID(),
                MiniatureForm.isSmall(dragon), ((MiniatureForm.Holder)dragon).dragonmaid$miniWorn());
    }
    public static void encode(MiniatureSizeMessage m, FriendlyByteBuf out) {
        out.writeResourceLocation(m.dimension); out.writeVarInt(m.id); out.writeUUID(m.uuid);
        out.writeBoolean(m.small); out.writeBoolean(m.worn);
    }
    public static MiniatureSizeMessage decode(FriendlyByteBuf in) {
        return new MiniatureSizeMessage(in.readResourceLocation(), in.readVarInt(), in.readUUID(), in.readBoolean(), in.readBoolean());
    }
    public static void handle(MiniatureSizeMessage m, Supplier<NetworkEvent.Context> ctx) {
        var context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> Client.accept(m)));
        context.setPacketHandled(true);
    }
    private static final class Client {
        static void accept(MiniatureSizeMessage m) {
            var level = net.minecraft.client.Minecraft.getInstance().level;
            if (level != null && level.dimension().location().equals(m.dimension)
                    && level.getEntity(m.id) instanceof EntityDragonBase dragon && dragon.getUUID().equals(m.uuid))
                MiniatureForm.setState(dragon, m.small, m.worn);
        }
    }
}
