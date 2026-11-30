package com.example.dragonmaid.network;

import java.util.Optional;
import com.example.dragonmaid.DragonMaid;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public record OldWorldEnderActivation(ItemStack stack) {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(DragonMaid.MODID, "old_world_ender"), () -> "1",
            NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));

    static void register() {
        CHANNEL.registerMessage(0, OldWorldEnderActivation.class,
                (message, buffer) -> buffer.writeItem(message.stack), buffer -> new OldWorldEnderActivation(buffer.readItem()),
                (message, supplier) -> {
                    var context = supplier.get();
                    context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                            net.minecraft.client.Minecraft.getInstance().gameRenderer.displayItemActivation(message.stack)));
                    context.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void send(ServerPlayer player, ItemStack stack) {
        if (player.connection != null && player.connection.connection.channel() != null
                && CHANNEL.isRemotePresent(player.connection.connection)) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new OldWorldEnderActivation(stack.copy()));
        }
    }
}
