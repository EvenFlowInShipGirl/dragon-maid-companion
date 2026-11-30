package com.example.dragonmaid.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Vanilla-style recessed slots and a small pixel lock drawn without another texture asset. */
public final class DragonPanel {
    private static final ResourceLocation DRAGON_GUI = new ResourceLocation("iceandfire", "textures/gui/dragon.png");
    // Native ContainerDragon indexes: banner, head, neck, body, tail.
    private static final int[][] GEAR_UV = {{8, 54}, {8, 18}, {8, 36}, {153, 18}, {153, 36}};
    private DragonPanel() {}
    public static void background(GuiGraphics g, int x, int y, int width, int height) {
        g.fill(x, y, x + width, y + height, 0xFF101010);
        g.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF555555);
        g.fill(x + 2, y + 2, x + width - 2, y + height - 2, 0xFFC6C6C6);
        g.fill(x + 2, y + 2, x + width - 2, y + 3, 0xFFFFFFFF);
        g.fill(x + 2, y + 2, x + 3, y + height - 2, 0xFFFFFFFF);
    }
    public static void slot(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, 0xFF373737);
        g.fill(x, y, x + 17, y + 17, 0xFFFFFFFF);
        g.fill(x, y, x + 16, y + 16, 0xFF8B8B8B);
    }
    /** Reuse the exact empty-slot silhouettes from Ice and Fire's original inventory. */
    public static void gearSlot(GuiGraphics g, int x, int y, int index, boolean empty) {
        slot(g, x, y);
        if (empty && index >= 0 && index < GEAR_UV.length) {
            int[] uv = GEAR_UV[index];
            g.blit(DRAGON_GUI, x, y, uv[0], uv[1], 16, 16, 256, 256);
        }
    }
    /** A neutral necklace silhouette; the actual equipped item's icon remains unobstructed. */
    public static void accessorySlot(GuiGraphics g, int x, int y, boolean empty) {
        slot(g, x, y);
        if (!empty) return;
        int dark = 0xFF626262, light = 0xFFADADAD;
        g.fill(x + 5, y + 2, x + 11, y + 3, dark);
        g.fill(x + 4, y + 3, x + 5, y + 7, dark);
        g.fill(x + 11, y + 3, x + 12, y + 7, dark);
        g.fill(x + 5, y + 7, x + 6, y + 9, dark);
        g.fill(x + 10, y + 7, x + 11, y + 9, dark);
        g.fill(x + 6, y + 9, x + 10, y + 10, dark);
        g.fill(x + 6, y + 10, x + 10, y + 13, dark);
        g.fill(x + 7, y + 13, x + 9, y + 14, dark);
        g.fill(x + 5, y + 3, x + 6, y + 6, light);
        g.fill(x + 10, y + 3, x + 11, y + 6, light);
        g.fill(x + 7, y + 11, x + 9, y + 12, light);
    }
    public static void lockedSlot(GuiGraphics g, int x, int y) {
        slot(g, x, y);
        g.fill(x, y, x + 16, y + 16, 0xCC737373);
        g.fill(x + 5, y + 3, x + 11, y + 5, 0xFFBBBBBB);
        g.fill(x + 4, y + 4, x + 6, y + 9, 0xFFBBBBBB);
        g.fill(x + 10, y + 4, x + 12, y + 9, 0xFFBBBBBB);
        g.fill(x + 3, y + 8, x + 13, y + 14, 0xFF555555);
        g.fill(x + 4, y + 8, x + 12, y + 13, 0xFFAAAAAA);
        g.fill(x + 7, y + 10, x + 9, y + 12, 0xFF555555);
    }
    public static void centered(GuiGraphics g, Font font, Component text, int centerX, int y, int maxWidth, int color) {
        float scale = Math.min(1F, (float) maxWidth / Math.max(1, font.width(text)));
        g.pose().pushPose(); g.pose().translate(centerX, y + (1 - scale) * 4, 0); g.pose().scale(scale, scale, 1);
        g.drawString(font, text, -font.width(text) / 2, 0, color, false); g.pose().popPose();
    }
    public static boolean hovering(int mouseX, int mouseY, int x, int y) {
        return mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16;
    }
}
