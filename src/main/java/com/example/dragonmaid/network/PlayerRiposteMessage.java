package com.example.dragonmaid.network;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.client.PlayerBladeAnimation;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** The owner's first-person animation can be omitted by clients that predate it. */
public record PlayerRiposteMessage(int slot, int itemId, int useSequence, int recoveryTicks) {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(DragonMaid.MODID, "player_riposte"), () -> "1",
            NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));

    static void register() {
        CHANNEL.registerMessage(0, PlayerRiposteMessage.class, (message, buffer) -> {
            buffer.writeByte(message.slot);
            buffer.writeVarInt(message.itemId);
            buffer.writeVarInt(message.useSequence);
            buffer.writeVarInt(message.recoveryTicks);
        }, buffer -> new PlayerRiposteMessage(buffer.readUnsignedByte(), buffer.readVarInt(),
                buffer.isReadable() ? buffer.readVarInt() : -1,
                buffer.isReadable() ? buffer.readVarInt() : 0), (message, supplier) -> {
            var context = supplier.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> PlayerBladeAnimation.riposte(message.slot, message.itemId, message.useSequence,
                            message.recoveryTicks)));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void send(ServerPlayer player, Item item, int useSequence, int recoveryTicks) {
        if (player.connection != null && player.connection.connection.channel() != null
                && CHANNEL.isRemotePresent(player.connection.connection)) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new PlayerRiposteMessage(player.getInventory().selected, Item.getId(item), useSequence, recoveryTicks));
        }
    }
}
