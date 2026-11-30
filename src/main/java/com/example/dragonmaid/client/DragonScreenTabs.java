package com.example.dragonmaid.client;

import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** Stable sidebar placement on all three pages, with fitted bilingual button captions. */
public final class DragonScreenTabs {
    public static final int WIDTH = 66;
    private DragonScreenTabs() {}
    public static int x(int panelLeft, int panelWidth) { return panelLeft + panelWidth + 2; }
    public static Button button(int x, int y, String label, Button.OnPress action) {
        return new PageButton(x, y, Component.translatable(label), action);
    }
    public static Button currentPage(int x, int y, String label) {
        Button button = button(x, y, label, ignored -> {}); button.active = false; return button;
    }
    public static void updateTransform(Button button, EntityDragonBase dragon) {
        Minecraft mc = Minecraft.getInstance();
        boolean human = dragon != null && DragonForms.isHumanoid(dragon);
        button.setMessage(Component.translatable(human ? "button.dragonmaid.to_dragon" : "button.dragonmaid.to_human"));
        boolean valid = DragonForms.canManage(dragon, mc.player);
        boolean unlocked = human || dragon != null && DragonForms.unlocked(dragon);
        button.active = valid && unlocked;
        button.setTooltip(!valid ? Tooltip.create(Component.translatable("message.dragonmaid.cannot_manage"))
                : !unlocked ? Tooltip.create(Component.translatable("message.dragonmaid.locked")) : null);
    }
    public static class PageButton extends Button {
        public PageButton(int x, int y, Component label, OnPress action) { super(x, y, WIDTH, 20, label, action, DEFAULT_NARRATION); }
        @Override public void renderString(GuiGraphics g, Font font, int color) {
            DragonPanel.centered(g, font, getMessage(), getX() + width / 2, getY() + 6, width - 8, color);
        }
    }
}
