package com.example.dragonmaid.network;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.mixin.DragonMenuAccessor;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.inventory.ContainerDragon;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public final class DragonNetwork {
    // The combat list editor requires both sides to understand the edit and snapshot packets.
    private static final String VERSION = com.example.dragonmaid.BuildFeatures.RECALL
            ? "26-combat-lists" : "26-base-combat-lists";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(DragonMaid.MODID, "main"), () -> VERSION, VERSION::equals, VERSION::equals);
    private DragonNetwork() {}

    /** Allows local replay tooling to use the same protocol as the live channel. */
    public static String protocolVersion() { return VERSION; }

    public static void register() {
        WardrobeMessages.register();
        CombatListMessages.register();
        PlayerRiposteMessage.register();
        PlayerKatanaDrawMessage.register();
        OldWorldEnderActivation.register();
        CHANNEL.registerMessage(17, HumanoidFlightInputMessage.class, HumanoidFlightInputMessage::encode,
                HumanoidFlightInputMessage::decode, HumanoidFlightInputMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(16, GemModeMessage.class, GemModeMessage::encode,
                GemModeMessage::decode, GemModeMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(15, PerchFlightInputMessage.class, PerchFlightInputMessage::encode,
                PerchFlightInputMessage::decode, PerchFlightInputMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(14, MiniatureAimMessage.class, MiniatureAimMessage::encode, MiniatureAimMessage::decode,
                MiniatureAimMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(13, MiniatureSizeMessage.class, MiniatureSizeMessage::encode,
                MiniatureSizeMessage::decode, MiniatureSizeMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(12, DragonHandsMessage.class, DragonHandsMessage::encode,
                DragonHandsMessage::decode, DragonHandsMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        if (com.example.dragonmaid.BuildFeatures.RECALL) com.example.dragonmaid.recall.RecallContent.network();
        CHANNEL.registerMessage(9, TailSweepMessage.class, TailSweepMessage::encode,
                TailSweepMessage::decode, TailSweepMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(8, AccessoryMenuAction.class, AccessoryMenuAction::encode,
                AccessoryMenuAction::decode, AccessoryMenuAction::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(7, FeedingEffectMessage.class, FeedingEffectMessage::encode,
                FeedingEffectMessage::decode, FeedingEffectMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(6, BreathImpactMessage.class, BreathImpactMessage::encode,
                BreathImpactMessage::decode, BreathImpactMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(5, BreathForecastMessage.class, BreathForecastMessage::encode,
                BreathForecastMessage::decode, BreathForecastMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, BreathAnimationMessage.class, BreathAnimationMessage::encode,
                BreathAnimationMessage::decode, BreathAnimationMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(0, Action.class, Action::encode, Action::decode, Action::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, BreathWaveMessage.class, BreathWaveMessage::encode,
                BreathWaveMessage::decode, BreathWaveMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, ExecutionPromptMessage.class, ExecutionPromptMessage::encode,
                ExecutionPromptMessage::decode, ExecutionPromptMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, ExecutionResponseMessage.class, ExecutionResponseMessage::encode,
                ExecutionResponseMessage::decode, ExecutionResponseMessage::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public record Action(int menuId, int entityId, UUID uuid, boolean learn) {
        private static void encode(Action message, FriendlyByteBuf buffer) {
            buffer.writeVarInt(message.menuId);
            buffer.writeVarInt(message.entityId);
            buffer.writeUUID(message.uuid);
            buffer.writeBoolean(message.learn);
        }
        private static Action decode(FriendlyByteBuf buffer) {
            return new Action(buffer.readVarInt(), buffer.readVarInt(), buffer.readUUID(), buffer.readBoolean());
        }
        private static void handle(Action message, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> message.applyFor(context.getSender()));
            context.setPacketHandled(true);
        }

        /** The packet and integration tests share the exact same validation path. */
        public boolean applyFor(ServerPlayer player) {
            if (player == null || player.isSpectator() || player.containerMenu.containerId != menuId
                    || !(player.containerMenu instanceof ContainerDragon)) return false;
            EntityDragonBase dragon = ((DragonMenuAccessor) player.containerMenu).dragonmaid$getDragon();
            if (!DragonForms.canManage(dragon, player) || dragon.getId() != entityId
                    || !dragon.getUUID().equals(uuid) || !player.containerMenu.stillValid(player)) return false;
            return learn ? AccessoryMenuAction.openKnowledge(player, dragon)
                    : AccessoryMenuAction.transform(player, dragon);
        }
    }
}
