package com.example.dragonmaid.network;

import com.example.dragonmaid.accessory.DragonHands;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

public record DragonHandsMessage(ResourceLocation dimension, int entityId, UUID uuid, ItemStack main, ItemStack off, boolean tridentAway) {
    public DragonHandsMessage(ResourceLocation dimension, int entityId, UUID uuid, ItemStack main, ItemStack off) {
        this(dimension, entityId, uuid, main, off, false);
    }

    public static DragonHandsMessage of(EntityDragonBase dragon) {
        return new DragonHandsMessage(dragon.level().dimension().location(), dragon.getId(), dragon.getUUID(),
                DragonHands.mainHand(dragon).copy(), DragonHands.offHand(dragon).copy(), DragonHands.inventory(dragon).tridentAway());
    }
    public static void encode(DragonHandsMessage message, FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(message.dimension);
        buffer.writeVarInt(message.entityId);
        buffer.writeUUID(message.uuid);
        buffer.writeItem(message.main);
        buffer.writeItem(message.off);
        // The old hands payload still decodes as a normal, visible main hand.
        if (message.tridentAway) buffer.writeBoolean(true);
    }
    public static DragonHandsMessage decode(FriendlyByteBuf buffer) {
        return new DragonHandsMessage(buffer.readResourceLocation(), buffer.readVarInt(), buffer.readUUID(),
                buffer.readItem(), buffer.readItem(), buffer.isReadable() && buffer.readBoolean());
    }
    public static void handle(DragonHandsMessage message, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> Client.accept(message)));
        context.setPacketHandled(true);
    }
    private static final class Client {
        static void accept(DragonHandsMessage message) {
            var level = Minecraft.getInstance().level;
            if (level == null || !level.dimension().location().equals(message.dimension)
                    || !(level.getEntity(message.entityId) instanceof EntityDragonBase dragon)
                    || !dragon.getUUID().equals(message.uuid)) return;
            var hands = DragonHands.inventory(dragon);
            hands.setItem(DragonHands.MAIN, message.main);
            hands.setItem(DragonHands.OFF, message.off);
            hands.applyFlightView(message.tridentAway);
        }
    }
}
