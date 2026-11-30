package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.item.TrinityDragonGemItem;
import com.example.dragonmaid.network.DragonNetwork;
import com.example.dragonmaid.network.GemModeMessage;
import com.example.dragonmaid.mixin.client.CreativeGemSlotAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class GemModeInput {
    private static Screen consumed;
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void click(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() != 1 || !Screen.hasShiftDown()
                || !(event.getScreen() instanceof AbstractContainerScreen<?> screen)) return;
        if (toggle(screen,event.getMouseX(),event.getMouseY())) {
            consumed=screen;
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void release(ScreenEvent.MouseButtonReleased.Pre event) {
        if(event.getButton()==1&&consumed!=null) {
            if(event.getScreen()==consumed)event.setCanceled(true);
            consumed=null;
        }
    }

    /** Shared by the real input event and the isolated client integration fixture. */
    public static boolean toggle(AbstractContainerScreen<?> screen,double x,double y) {
        var player=Minecraft.getInstance().player;
        if(player==null||player.isSpectator())return false;
        var menu=screen.getMenu();
        if(menu.getCarried().getItem() instanceof TrinityDragonGemItem) {
            if(screen instanceof CreativeModeInventoryScreen) {
                // The creative cursor is client-owned, like the vanilla creative picker.
                // Its exact NBT is sent through vanilla creative-slot packets when placed.
                TrinityDragonGemItem.toggleMode(menu.getCarried());
            } else DragonNetwork.CHANNEL.sendToServer(new GemModeMessage(menu.containerId,-1,menu.getCarried().copy()));
            return true;
        }
        net.minecraft.world.inventory.Slot slot=null;
        // Resolve from this click's position; hoveredSlot may still describe the previous render.
        for(var candidate:menu.slots)if(candidate.isActive()
                &&x>=screen.getGuiLeft()+candidate.x-1&&x<screen.getGuiLeft()+candidate.x+17
                &&y>=screen.getGuiTop()+candidate.y-1&&y<screen.getGuiTop()+candidate.y+17) {
            slot=candidate;break;
        }
        if(slot==null||!(slot.getItem().getItem() instanceof TrinityDragonGemItem))return false;
        int id = slot.index;
        int menuId=menu.containerId;
        if (screen instanceof CreativeModeInventoryScreen) {
            var real=slot instanceof CreativeGemSlotAccessor wrapper?wrapper.dragonmaid$realGemSlot():slot;
            if(real.container!=player.getInventory()) {
                // Creative catalog entries are previews, not server-owned inventory.
                // Replace only this displayed copy; vanilla preserves its NBT when taken.
                var preview=slot.getItem().copy();
                TrinityDragonGemItem.toggleMode(preview);slot.set(preview);return true;
            }
            id = -1;
            for (var actual : player.inventoryMenu.slots)
                if (actual.container == real.container && actual.getContainerSlot() == real.getContainerSlot()) {
                    id = actual.index; break;
                }
            if (id < 0) return false;
            menuId=player.inventoryMenu.containerId;
        }
        DragonNetwork.CHANNEL.sendToServer(new GemModeMessage(menuId, id, slot.getItem().copy()));
        return true;
    }
}
