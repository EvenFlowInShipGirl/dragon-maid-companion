package com.example.dragonmaid.compat.jei;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.client.AccessoryScreen;
import com.example.dragonmaid.client.DragonScreenTabs;
import com.example.dragonmaid.client.KnowledgeScreen;
import com.github.alexthe666.iceandfire.client.gui.GuiDragon;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;

/** Discovered by JEI only when installed; no normal client or server code loads this class. */
@JeiPlugin
public final class DragonMaidJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = new ResourceLocation(DragonMaid.MODID, "dragon_sidebar");

    @Override public ResourceLocation getPluginUid() { return UID; }

    @Override public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiContainerHandler(GuiDragon.class, new SidebarHandler<>());
        registration.addGuiContainerHandler(KnowledgeScreen.class, new SidebarHandler<>());
        registration.addGuiContainerHandler(AccessoryScreen.class, new SidebarHandler<>());
    }

    /** Use actual widget bounds, including disabled tabs, after each initialization or resize. */
    private static final class SidebarHandler<T extends AbstractContainerScreen<?>> implements IGuiContainerHandler<T> {
        @Override public List<Rect2i> getGuiExtraAreas(T screen) {
            int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = Integer.MIN_VALUE, bottom = Integer.MIN_VALUE;
            for (var child : screen.children()) {
                if (!(child instanceof DragonScreenTabs.PageButton button) || !button.visible) continue;
                left = Math.min(left, button.getX());
                top = Math.min(top, button.getY());
                right = Math.max(right, button.getX() + button.getWidth());
                bottom = Math.max(bottom, button.getY() + button.getHeight());
            }
            if (left == Integer.MAX_VALUE) return List.of();
            return List.of(new Rect2i(left, top, right - left, bottom - top));
        }
    }
}
