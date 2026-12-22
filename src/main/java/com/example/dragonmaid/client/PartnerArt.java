package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.menu.DragonDetailsMenu;
import com.github.alexthe666.iceandfire.entity.DragonType;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.inventory.ContainerDragon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** UI8 surfaces are native GUI pixels. Never resize a menu to fit the artwork. */
public enum PartnerArt {
    FIRE("fire", 0), ICE("ice", 1), LIGHTNING("lightning", 2);

    static final int INK = 0x253243, JADE = 0x115E49;
    static final ResourceLocation TAB = asset("tab"), STAGE = asset("stage"),
            STUDY = asset("study"), PICKUP = asset("pickup");
    final ResourceLocation knowledge, gear, companion, silhouette, filled;
    private final ResourceLocation details, crest;
    private final String speciesKey;

    PartnerArt(String key, int id) {
        speciesKey = "starter.dragonmaid.species." + id;
        knowledge = asset("knowledge_" + key);
        gear = asset("gear_" + key);
        companion = asset("companion_" + key);
        details = asset("details_" + key);
        silhouette = asset("knowledge_silhouette_" + key);
        filled = asset("knowledge_silhouette_" + key + "_filled");
        crest = asset(key + "_crest");
    }

    static PartnerArt of(EntityDragonBase dragon) {
        if (dragon != null && dragon.dragonType == DragonType.FIRE) return FIRE;
        if (dragon != null && dragon.dragonType == DragonType.LIGHTNING) return LIGHTNING;
        return ICE;
    }

    static ResourceLocation asset(String key) {
        return new ResourceLocation(DragonMaid.MODID, "textures/gui/partner/" + key + ".png");
    }

    static void image(GuiGraphics g, ResourceLocation texture, int x, int y, int w, int h) {
        g.blit(texture, x, y, 0, 0, w, h, w, h);
    }

    static void row(GuiGraphics g, ResourceLocation texture, int x, int y, int w, int h, int index, int rows) {
        g.blit(texture, x, y, 0, index * h, w, h, w, rows * h);
    }

    static void heading(GuiGraphics g, Font font, int left, int top, int width,
                        Component title, ItemStack icon, EntityDragonBase dragon) {
        PartnerArt art = of(dragon);
        g.pose().pushPose();
        g.pose().translate(left + 7, top + 4, 0);
        g.pose().scale(0.85F, 0.85F, 1);
        g.renderFakeItem(icon, 0, 0);
        g.pose().popPose();
        int titleWidth = Math.min(78, font.width(title));
        DragonPanel.centered(g, font, title, left + 24 + titleWidth / 2, top + 7, titleWidth, INK);
        int end = left + width - 9;
        int crestMin = left + 29 + titleWidth;
        if (dragon != null) {
            Component form = Component.translatable("label.dragonmaid.knowledge_ui."
                    + (DragonForms.isHumanoid(dragon) ? "human" : "dragon"));
            String info = Component.translatable("label.dragonmaid.partner.identity",
                    dragon.getDragonStage(), Component.translatable(art.speciesKey), form).getString();
            String name = dragon.hasCustomName() ? dragon.getName().getString() : "";
            int max = end - crestMin - 28;
            if (!name.isBlank()) {
                int room = max - font.width(" · " + info);
                if (font.width(name) > room) name = font.plainSubstrByWidth(name, Math.max(0, room - font.width("…"))) + "…";
                if (room > font.width("…")) info = name + " · " + info;
            }
            int size = Math.min(max, font.width(info));
            DragonPanel.centered(g, font, Component.literal(info), end - size / 2, top + 7, size, INK);
            end -= size;
        }
        int crestX = Math.max(crestMin, Math.min(left + 102, end - 28));
        image(g, art.crest, crestX, top + 3, 23, 16);
    }

    static Button pickup(int x, int y, Component label, Button.OnPress action) {
        return new Button(x, y, 68, 18, label, action, supplier -> supplier.get()) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                actionFace(g, this, PICKUP);
            }
        };
    }

    static void actionFace(GuiGraphics g, Button b, ResourceLocation sprite) {
        int w = b.getWidth(), h = b.getHeight();
        row(g, sprite, b.getX(), b.getY(), w, h, !b.active ? 2 : b.isHoveredOrFocused() ? 1 : 0, 3);
        Font font = Minecraft.getInstance().font;
        if (b.active) DragonPanel.centered(g, font, b.getMessage(), b.getX() + w / 2, b.getY() + 6, w - 6, 0x0D5533);
        DragonPanel.centered(g, font, b.getMessage(), b.getX() + w / 2, b.getY() + 5, w - 6,
                b.active ? 0xFFFFFF : 0x52535E);
    }

    /** Draw below IAF's live model and its native translated stat lines. */
    public static void details(GuiGraphics g, int left, int top, ContainerDragon menu, DragonDetailsMenu extra) {
        PartnerArt art = of(extra.dragonmaid$viewDragon());
        image(g, art.details, left, top, 176, 214);
        image(g, art.crest, left + 142, top, 23, 16);
        g.drawString(Minecraft.getInstance().font, Component.translatable("button.dragonmaid.equipment"),
                left + 10, top + 5, INK, false);
        for (int i = 0; i < DragonDetailsMenu.ACCESSORY_START; ++i) {
            var slot = menu.getSlot(i);
            if (i < 5) DragonPanel.gearSlot(g, left + slot.x, top + slot.y, i, !slot.hasItem());
            else DragonPanel.slot(g, left + slot.x, top + slot.y);
        }
    }
}
