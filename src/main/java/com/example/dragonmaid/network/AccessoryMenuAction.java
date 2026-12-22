package com.example.dragonmaid.network;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.menu.AccessoryMenu;
import com.example.dragonmaid.menu.KnowledgeMenu;
import com.example.dragonmaid.menu.RelationshipMenu;
import com.example.dragonmaid.mixin.DragonMenuAccessor;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.inventory.ContainerDragon;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkHooks;

import java.util.UUID;
import java.util.function.Supplier;

/** Page selection from the exact native dragon inventory the sender has open. */
public record AccessoryMenuAction(int menuId, int entityId, UUID uuid, boolean relationship) {
    public AccessoryMenuAction(int menuId, int entityId, UUID uuid) {
        this(menuId, entityId, uuid, false);
    }

    public static void encode(AccessoryMenuAction message, FriendlyByteBuf buffer) {
        buffer.writeVarInt(message.menuId);
        buffer.writeVarInt(message.entityId);
        buffer.writeUUID(message.uuid);
        buffer.writeBoolean(message.relationship);
    }

    public static AccessoryMenuAction decode(FriendlyByteBuf buffer) {
        return new AccessoryMenuAction(buffer.readVarInt(), buffer.readVarInt(), buffer.readUUID(), buffer.readBoolean());
    }

    public static void handle(AccessoryMenuAction message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> message.openFor(context.getSender()));
        context.setPacketHandled(true);
    }

    /** Also used by integration tests; this is the same validation path as the packet handler. */
    public boolean openFor(ServerPlayer player) {
        if (player == null || player.containerMenu.containerId != menuId
                || !(player.containerMenu instanceof ContainerDragon)) return false;
        EntityDragonBase dragon = ((DragonMenuAccessor) player.containerMenu).dragonmaid$getDragon();
        if (!DragonAccessories.canManage(dragon, player) || dragon.getId() != entityId
                || !dragon.getUUID().equals(uuid) || !player.containerMenu.stillValid(player)) return false;
        return relationship ? openRelationship(player, dragon) : open(player, dragon);
    }

    public static boolean open(ServerPlayer player, EntityDragonBase dragon) {
        if (!DragonAccessories.canManage(dragon, player)) return false;
        NetworkHooks.openScreen(player, new SimpleMenuProvider(
                (id, inventory, p) -> new AccessoryMenu(id, inventory, dragon),
                Component.translatable("menu.dragonmaid.accessories")), buffer -> {
            buffer.writeVarInt(dragon.getId());
            buffer.writeUUID(dragon.getUUID());
        });
        return player.containerMenu instanceof AccessoryMenu menu && menu.dragon() == dragon;
    }

    public static boolean openKnowledge(ServerPlayer player, EntityDragonBase dragon) {
        if (!DragonForms.canManage(dragon, player)) return false;
        NetworkHooks.openScreen(player, new SimpleMenuProvider(
                (id, inventory, p) -> new KnowledgeMenu(id, inventory, dragon),
                Component.translatable("menu.dragonmaid.knowledge")), buffer -> {
            buffer.writeVarInt(dragon.getId());
            buffer.writeUUID(dragon.getUUID());
        });
        return player.containerMenu instanceof KnowledgeMenu menu && menu.dragon() == dragon;
    }

    public static boolean openRelationship(ServerPlayer player, EntityDragonBase dragon) {
        if (!DragonForms.canManage(dragon, player)) return false;
        NetworkHooks.openScreen(player, new SimpleMenuProvider(
                (id, inventory, p) -> new RelationshipMenu(id, inventory, dragon),
                Component.translatable("menu.dragonmaid.relationship")), buffer -> {
            buffer.writeVarInt(dragon.getId());
            buffer.writeUUID(dragon.getUUID());
        });
        return player.containerMenu instanceof RelationshipMenu menu && menu.dragon() == dragon;
    }

    /** The companion pages share owner, distance and current-container checks. */
    public static boolean transform(ServerPlayer player, EntityDragonBase dragon) {
        if (player == null || !DragonForms.canManage(dragon, player)
                || !player.containerMenu.stillValid(player)) return false;
        var current = player.containerMenu;
        EntityDragonBase viewed = current instanceof ContainerDragon
                ? ((DragonMenuAccessor) current).dragonmaid$getDragon()
                : current instanceof AccessoryMenu menu ? menu.dragon()
                : current instanceof KnowledgeMenu menu ? menu.dragon()
                : current instanceof RelationshipMenu menu ? menu.dragon() : null;
        if (viewed != dragon || !DragonForms.toggle(dragon, player)) return false;
        player.closeContainer();
        return true;
    }
}
