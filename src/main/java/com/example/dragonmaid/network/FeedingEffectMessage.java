package com.example.dragonmaid.network;

import com.example.dragonmaid.client.ClientMouthEffects;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import java.util.UUID;
import java.util.function.Supplier;

/** One feeding event replaces the native fifteen fixed-position particle packets. */
public record FeedingEffectMessage(ResourceLocation dimension, int entityId, UUID uuid, int itemId) {
    public static void send(EntityDragonBase dragon, Item item) {
        DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon),
                new FeedingEffectMessage(dragon.level().dimension().location(), dragon.getId(), dragon.getUUID(), Item.getId(item)));
    }
    public static void encode(FeedingEffectMessage message, FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(message.dimension); buffer.writeVarInt(message.entityId);
        buffer.writeUUID(message.uuid); buffer.writeVarInt(message.itemId);
    }
    public static FeedingEffectMessage decode(FriendlyByteBuf buffer) {
        return new FeedingEffectMessage(buffer.readResourceLocation(), buffer.readVarInt(), buffer.readUUID(), buffer.readVarInt());
    }
    public static void handle(FeedingEffectMessage message, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientMouthEffects.receive(message)));
        context.setPacketHandled(true);
    }
}
