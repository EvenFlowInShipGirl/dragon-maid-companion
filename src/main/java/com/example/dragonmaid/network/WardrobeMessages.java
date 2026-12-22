package com.example.dragonmaid.network;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.appearance.Appearance;
import com.example.dragonmaid.client.WardrobeScreen;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

@Mod.EventBusSubscriber(modid=DragonMaid.MODID)
public final class WardrobeMessages {
    private WardrobeMessages() {}
    private static final Map<ServerPlayer,Session> sessions = new WeakHashMap<>();
    private record Session(UUID token, UUID dragon, InteractionHand hand, ItemStack mirror, int damage,
                           Appearance initial, String target) {}
    public enum Mode { SYNC, OPEN, APPLIED, REJECTED }
    public record View(int id, UUID dragon, Appearance look, Mode mode, UUID token, int remaining) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(id).writeUUID(dragon);
            look.write(buf);
            buf.writeEnum(mode).writeUUID(token).writeVarInt(remaining);
        }
        static View decode(FriendlyByteBuf buf) {
            return new View(buf.readVarInt(),buf.readUUID(),Appearance.read(buf),buf.readEnum(Mode.class),
                    buf.readUUID(),buf.readVarInt());
        }
        void handle(Supplier<NetworkEvent.Context> context) {
            var ctx=context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> WardrobeScreen.receive(this)));
            ctx.setPacketHandled(true);
        }
    }
    public record Apply(UUID token, Appearance look) {
        void encode(FriendlyByteBuf buf) { buf.writeUUID(token); look.write(buf); }
        static Apply decode(FriendlyByteBuf buf) { return new Apply(buf.readUUID(),Appearance.read(buf)); }
        void handle(Supplier<NetworkEvent.Context> context) {
            var ctx=context.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player=ctx.getSender();
                if (player != null && !apply(player,this))
                    send(player,new View(-1,token,Appearance.DEFAULT,Mode.REJECTED,token,0));
            });
            ctx.setPacketHandled(true);
        }
    }
    static void register() {
        DragonNetwork.CHANNEL.registerMessage(18,View.class,View::encode,View::decode,View::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        DragonNetwork.CHANNEL.registerMessage(19,Apply.class,Apply::encode,Apply::decode,Apply::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    private static void send(ServerPlayer player,View message) {
        DragonNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),message);
    }
    private static View sync(EntityDragonBase dragon) {
        return new View(dragon.getId(),dragon.getUUID(),Appearance.of(dragon),Mode.SYNC,dragon.getUUID(),0);
    }
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof EntityDragonBase dragon
                && !Appearance.of(dragon).parts().isEmpty()) send(player,sync(dragon));
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sessions.remove(player);
    }
    private static boolean valid(ServerPlayer player, EntityDragonBase dragon, ItemStack mirror) {
        return player.containerMenu==player.inventoryMenu && mirror.is(ModItems.DRAGON_MIRROR.get())
                && mirror.getDamageValue()<mirror.getMaxDamage() && DragonForms.canManage(dragon,player)
                && !HumanoidLife.isInjured(dragon);
    }
    public static boolean open(ServerPlayer player,EntityDragonBase dragon,InteractionHand hand) {
        var mirror=player.getItemInHand(hand);
        if (!valid(player,dragon,mirror)) return false;
        respond(player,dragon,hand,mirror,Mode.OPEN);
        return true;
    }
    private static void respond(ServerPlayer player,EntityDragonBase dragon,InteractionHand hand,ItemStack mirror,Mode mode) {
        int remaining=mirror.isEmpty()?0:mirror.getMaxDamage()-mirror.getDamageValue();
        UUID token=UUID.randomUUID();
        if (remaining>0) sessions.put(player,new Session(token,dragon.getUUID(),hand,mirror,mirror.getDamageValue(),
                Appearance.of(dragon),Appearance.key(dragon)));
        send(player,new View(dragon.getId(),dragon.getUUID(),Appearance.of(dragon),mode,token,remaining));
    }
    /** One server-thread transaction. An old click can never spend a second charge. */
    static boolean apply(ServerPlayer player, Apply message) {
        var s=sessions.get(player);
        if (s==null || !s.token.equals(message.token)) return false;
        sessions.remove(player);
        if (!(player.serverLevel().getEntity(s.dragon) instanceof EntityDragonBase dragon)
                || player.getItemInHand(s.hand)!=s.mirror || s.damage!=s.mirror.getDamageValue()
                || !valid(player,dragon,s.mirror) || !s.initial.equals(Appearance.of(dragon))
                || !s.target.equals(Appearance.key(dragon)) || !message.look.permittedChange(s.initial,s.target)) return false;
        Appearance.set(dragon,message.look);
        if (s.damage+1>=s.mirror.getMaxDamage()) {
            player.broadcastBreakEvent(s.hand);
            s.mirror.shrink(1);
        } else s.mirror.setDamageValue(s.damage+1);
        player.inventoryMenu.broadcastChanges();
        if (com.example.dragonmaid.BuildFeatures.RECALL) com.example.dragonmaid.recall.RecallTracking.changed(dragon);
        DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon),sync(dragon));
        respond(player,dragon,s.hand,s.mirror,Mode.APPLIED);
        return true;
    }
}
