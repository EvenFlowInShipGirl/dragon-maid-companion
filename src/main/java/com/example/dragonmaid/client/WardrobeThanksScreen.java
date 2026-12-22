package com.example.dragonmaid.client;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import static com.example.dragonmaid.client.WardrobeControls.icon;
import static com.example.dragonmaid.client.WardrobeControls.text;

/** A visit to the credits never submits or discards the wardrobe draft. */
final class WardrobeThanksScreen extends Screen {
    private static final ResourceLocation WINGS = icon("ice_wings");
    private static final int TOP = 47;
    private final Screen parent;
    private final Artist[] artists = {
            new Artist("彌亞", "miya.jpg", false, 0xffffb8c9),
            new Artist("发光的三极管", "triode.png", true, 0xffcbbaff)
    };
    private int left, right, bottom, portrait, cardWidth, cardHeight;
    private long lastFrame;

    WardrobeThanksScreen(Screen parent) {
        super(text("thanks"));
        this.parent = parent;
    }

    @Override protected void init() {
        left = Math.max(12, (width - 640) / 2);
        right = width - left;
        bottom = height - 41;
        portrait = Mth.clamp((bottom - TOP) / 3 / 8, 4, 8) * 8;
        cardWidth = Math.max(78, portrait + 14);
        cardHeight = portrait + 23;
        for (int i = 0; i < artists.length; i++) {
            Artist a = artists[i];
            a.x = left + (i + .5f) * (right - left) / artists.length - cardWidth / 2f;
            a.y = TOP + (bottom - TOP - cardHeight) * (i % 2 == 0 ? .2f : .8f);
            a.vx = (i % 2 == 0 ? 1 : -1) * (52 + i * 7);
            a.vy = (i % 2 == 0 ? 1 : -1) * (37 + i * 6);
        }
        lastFrame = Util.getMillis();
        addRenderableWidget(new WardrobeControls.PartButton(width / 2 - 58, height - 30, 116, 20,
                text("back"), null, b -> onClose()));
    }

    @Override public boolean isPauseScreen() { return parent.isPauseScreen(); }
    @Override public void onClose() { minecraft.setScreen(parent); }

    @Override public void tick() {
        // Keep the mirror's validity checks alive if the dragon leaves or the player dies.
        if (parent instanceof WardrobeScreen mirror) mirror.tick();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        long now = Util.getMillis();
        float seconds = Mth.clamp((now - lastFrame) / 1000f, 0f, .1f);
        lastFrame = now;
        for (Artist a : artists) a.move(seconds);

        g.fillGradient(0, 0, width, height, 0xff201e2a, 0xff131720);
        int mid = width / 2, gap = font.width(title) / 2 + 8;
        g.blit(WINGS, mid - gap - 28, 10, 0, 0, 28, 15, 28, 15);
        g.blit(WINGS, mid + gap, 10, 28, 15, 28, 0, -28, 15, 28, 15);
        g.drawCenteredString(font, title, mid, 14, 0xfff0cf88);
        DragonPanel.centered(g, font, text("thanks_note"), mid, 30, right - left, 0xffe9e3d8);
        g.fill(left - 2, TOP - 2, right + 2, bottom + 2, 0xff928061);
        g.fillGradient(left - 1, TOP - 1, right + 1, bottom + 1, 0xff121720, 0xff292439);
        for (Artist a : artists) a.draw(g);
        super.render(g, mx, my, partial);
    }

    private final class Artist {
        final Component name;
        final ResourceLocation image;
        final boolean skin;
        final int accent;
        float x, y, vx, vy;

        Artist(String name, String file, boolean skin, int accent) {
            this.name = Component.literal(name);
            image = new ResourceLocation("dragonmaid", "textures/gui/wardrobe/credits/" + file);
            this.skin = skin;
            this.accent = accent;
        }

        void move(float seconds) {
            x += vx * seconds;
            y += vy * seconds;
            if (x < left || x > right - cardWidth) vx = -vx;
            if (y < TOP || y > bottom - cardHeight) vy = -vy;
            x = Mth.clamp(x, left, right - cardWidth);
            y = Mth.clamp(y, TOP, bottom - cardHeight);
        }

        void draw(GuiGraphics g) {
            int cx = Math.round(x) + cardWidth / 2, top = Math.round(y);
            int px = cx - portrait / 2, py = top + 2;
            g.fill(px - 2, top, px + portrait + 2, py + portrait + 2, 0xff100f19);
            g.fill(px - 1, py - 1, px + portrait + 1, py + portrait + 1, accent);
            if (skin) {
                // Standard 64x64 Minecraft face and transparent hat layer.
                g.blit(image, px, py, portrait, portrait, 8, 8, 8, 8, 64, 64);
                g.blit(image, px, py, portrait, portrait, 40, 8, 8, 8, 64, 64);
            } else {
                g.blit(image, px, py, portrait, portrait, 0, 0, 64, 64, 64, 64);
            }
            int label = top + cardHeight - 16;
            g.fill(cx - cardWidth / 2, label, cx + cardWidth / 2, label + 16, 0xff100f19);
            g.fill(cx - cardWidth / 2, label, cx + cardWidth / 2, label + 1, accent);
            DragonPanel.centered(g, font, name, cx, label + 4, cardWidth - 6, 0xffffffff);
        }
    }
}
