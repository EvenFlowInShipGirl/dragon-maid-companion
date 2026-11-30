package com.example.dragonmaid.network;

import com.example.dragonmaid.item.TrinityDragonGemItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record GemModeMessage(int menuId, int slot, ItemStack expected) {
    public static void encode(GemModeMessage m, FriendlyByteBuf b) {
        b.writeVarInt(m.menuId); b.writeVarInt(m.slot); b.writeItem(m.expected);
    }
    public static GemModeMessage decode(FriendlyByteBuf b) {
        return new GemModeMessage(b.readVarInt(), b.readVarInt(), b.readItem());
    }
    public boolean apply(ServerPlayer player) {
        if (player == null || player.isSpectator()) return false;
        var menu = player.containerMenu;
        if (menu.containerId != menuId || !menu.stillValid(player)) return false;
        if(slot==-1) {
            var carried=menu.getCarried();
            if(!(carried.getItem() instanceof TrinityDragonGemItem)||!ItemStack.isSameItemSameTags(carried,expected)
                    ||carried.getCount()!=expected.getCount())return false;
            TrinityDragonGemItem.clearDeadBinding(carried,player.serverLevel());
            TrinityDragonGemItem.toggleMode(carried);menu.setCarried(carried);menu.broadcastChanges();return true;
        }
        if(slot < 0 || slot >= menu.slots.size()) return false;
        var target = menu.getSlot(slot);
        var stack = target.getItem();
        if (!target.isActive() || !target.mayPickup(player) || !(stack.getItem() instanceof TrinityDragonGemItem)
                || !ItemStack.isSameItemSameTags(stack, expected) || stack.getCount() != expected.getCount()) return false;
        TrinityDragonGemItem.clearDeadBinding(stack, player.serverLevel());
        TrinityDragonGemItem.toggleMode(stack);
        target.setChanged();
        menu.broadcastChanges();
        return true;
    }
    public static void handle(GemModeMessage m, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> m.apply(context.getSender()));
        context.setPacketHandled(true);
    }
}
