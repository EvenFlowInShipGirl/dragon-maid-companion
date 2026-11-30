package com.example.dragonmaid.recall;

import com.example.dragonmaid.client.RecallScreen;
import com.example.dragonmaid.menu.ModMenus;
import com.example.dragonmaid.menu.RecallMenu;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.world.inventory.MenuType;

public final class RecallClientContent {
    private RecallClientContent() {}
    @SuppressWarnings("unchecked")
    public static void setup() {
        MenuScreens.register((MenuType<RecallMenu>)(MenuType<?>)ModMenus.RECALL.get(), RecallScreen::new);
    }
}
