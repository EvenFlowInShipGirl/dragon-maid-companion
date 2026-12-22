package com.example.dragonmaid.client;

import com.example.dragonmaid.client.CombatCatalog.Group;
import com.example.dragonmaid.combat.CombatLists;
import com.example.dragonmaid.combat.CombatLists.Rule;
import com.example.dragonmaid.network.CombatListMessages.*;
import com.example.dragonmaid.network.DragonNetwork;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.client.ForgeHooksClient;

public final class CombatSettingsScreen extends Screen {
    private static final int PANEL_WIDTH = 250, PANEL_HEIGHT = 202, INK = PartnerArt.INK;
    private static final ResourceLocation ATLAS = PartnerArt.asset("combat_lists");
    private static final ItemStack TITLE_ICON = new ItemStack(Items.IRON_SWORD);
    private static final Rule[] TABS = {Rule.ATTACK, Rule.COUNTER, Rule.NEVER};
    private static final Group[] GROUPS = Group.values();
    private final Supplier<EntityDragonBase> dragon;
    final Screen parent;
    private final CombatLists lists = new CombatLists();
    private CombatCatalog catalog;
    private List<CombatCatalog.Entry> results = List.of();
    private int left, top, menuId, scroll, filter, menuScroll, modIndex, dragOffset = -1;
    private Rule tab = Rule.ATTACK;
    private Group category = Group.ALL;
    private boolean adding, requested, denied, draggingMenu;
    private EditBox search;
    private int mx, my;
    private List<Component> tip;

    CombatSettingsScreen(Screen parent, Supplier<EntityDragonBase> dragon) {
        super(Component.translatable(DragonScreenTabs.COMBAT_TITLE));
        this.parent = parent;
        this.dragon = dragon;
    }

    @Override protected void init() {
        left = (width - PANEL_WIDTH - DragonScreenTabs.WIDTH - 2) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        int tabsX = DragonScreenTabs.x(left, PANEL_WIDTH);
        var sourceTabs = parent.children().stream().filter(DragonScreenTabs.PageButton.class::isInstance)
                .map(DragonScreenTabs.PageButton.class::cast).toList();
        for (var source : sourceTabs) {
            if (!source.getMessage().equals(title)) continue;
            int sourceTop = source.getY() - DragonScreenTabs.BATTLE;
            for (var other : sourceTabs) {
                if (other.getX() == source.getX() && other != source)
                    addRenderableWidget(other.copyForNavigation(tabsX, top + other.getY() - sourceTop, this::onClose));
            }
            break;
        }
        addRenderableWidget(DragonScreenTabs.currentPage(tabsX, top + DragonScreenTabs.BATTLE, DragonScreenTabs.COMBAT_TITLE));
        String old = search == null ? "" : search.getValue();
        search = new EditBox(font, left + 26, top + 72, 194, 12, text("search"));
        search.setMaxLength(256);
        search.setBordered(false);
        search.setTextColor(0x405F75);
        search.setValue(old);
        search.setResponder(s -> refresh(true));
        addWidget(search);
        if (!requested && minecraft.player != null && dragon.get() != null) {
            requested = true;
            menuId = minecraft.player.containerMenu.containerId;
            send(Action.READ, null, null);
        }
    }

    public static void receive(View message) {
        if (!(Minecraft.getInstance().screen instanceof CombatSettingsScreen ui) || ui.menuId != message.menuId()
                || ui.dragon.get() == null || !message.uuid().equals(ui.dragon.get().getUUID())) return;
        ui.denied = !message.valid();
        if (ui.denied) { ui.catalog = null; ui.filter = 0; ui.dragOffset = -1; return; }
        ui.lists.load(message.data());
        ui.catalog = new CombatCatalog(ui.lists);
        ui.refresh(true);
    }

    private void send(Action action, ResourceLocation id, Rule rule) {
        DragonNetwork.CHANNEL.sendToServer(new Edit(menuId, dragon.get().getUUID(), action, id, rule));
    }

    private int rows() { return adding ? 5 : 4; }
    private int limit() { return Math.max(0, results.size() - rows()); }
    private int menuLimit() { return filter == 2 ? Math.max(0, catalog.mods.size() + 1 - 6) : 0; }
    private void refresh(boolean reset) {
        if (catalog == null) return;
        results = catalog.search(search.getValue(), category, modIndex == 0 ? null : catalog.mods.get(modIndex - 1),
                lists, tab, adding);
        scroll = reset ? 0 : Math.min(scroll, limit());
    }

    private void page(boolean add) {
        adding = add;
        filter = 0;
        if (add) { category = Group.ALL; modIndex = 0; }
        search.setValue("");
        refresh(true);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { ForgeHooksClient.popGuiLayer(minecraft); }
    @Override public void tick() {
        search.tick();
        if (dragon.get() == null || minecraft.player == null || minecraft.player.containerMenu.containerId != menuId)
            onClose();
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("text.dragonmaid.combat." + key, args);
    }
    private static Component label(Rule rule) { return text(rule.name().toLowerCase(Locale.ROOT)); }
    private Component option(int menu, int index) {
        if (menu == 1) return text("group." + GROUPS[index].name().toLowerCase(Locale.ROOT));
        return index == 0 ? text("mods") : Component.literal(CombatCatalog.modName(catalog.mods.get(index - 1)));
    }
    private boolean over(int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
    private boolean hot(int x, int y, int w, int h) { return filter == 0 && over(x, y, w, h); }
    private void slice(GuiGraphics g, int x, int y, int u, int v, int w, int h) {
        g.blit(ATLAS, left + x, top + y, u, v, w, h, 256, 480);
    }
    private void center(GuiGraphics g, Component c, int x, int y, int width, int color) {
        DragonPanel.centered(g, font, c, left + x, top + y, width, color);
    }
    private void line(GuiGraphics g, String s, int x, int y, int width, int color) {
        if (font.width(s) > width) s = font.plainSubstrByWidth(s, width - font.width("…")) + "…";
        g.drawString(font, s, left + x, top + y, color, false);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        mx = mouseX - left;
        my = mouseY - top;
        tip = null;
        renderBackground(g);
        PartnerArt.image(g, PartnerArt.of(dragon.get()).companion, left, top, PANEL_WIDTH, PANEL_HEIGHT);
        PartnerArt.heading(g, font, left, top, PANEL_WIDTH, adding ? text("add") : title, TITLE_ICON, dragon.get());
        super.render(g, mouseX, mouseY, partial);
        if (catalog == null) {
            center(g, text(denied ? "denied" : "loading"), 125, 99, 225, INK);
            return;
        }
        if (adding) renderAdd(g); else renderTabs(g);
        slice(g, 9, 67, 0, search.isFocused() ? 178 : 157, 232, 19);
        slice(g, 224, 69, 234, search.getValue().isEmpty() ? 199 : hot(224,69,16,15) ? 178 : 157, 16, 15);
        if (search.getValue().isEmpty() && !search.isFocused())
            line(g, text("search").getString(), 26, 72, 194, 0x52697B);
        search.render(g, mouseX, mouseY, partial);
        slice(g, 8, 97, 0, 282, 234, 14);
        line(g, text("entity").getString(), 13, 100, 50, INK);
        line(g, text("id").getString(), 69, 100, 117, INK);
        center(g, text(adding ? "action" : "remove"), 212, 100, 42, INK);
        if (results.isEmpty()) center(g, text(!adding && search.getValue().isBlank() ? "empty" : "none"),
                125, adding ? 144 : 137, 220, INK);
        for (int i = 0; i < rows() && scroll + i < results.size(); i++) renderRow(g, i);
        if (limit() > 0) renderBar(g, 235, 111, rows() * 15, scroll, limit(), false);
        else if (!results.isEmpty() && !adding) slice(g, 235, 111, 251, 236, 5, 60);
        if (filter != 0) renderFilter(g);
        else if (tip != null) g.renderComponentTooltip(font, tip, mouseX, mouseY);
    }

    private void renderTabs(GuiGraphics g) {
        boolean hover = hot(10,28,230,15);
        slice(g, 11, 30, (lists.exclusive() ? 194 : 152) + (hover ? 14 : 0), 80, 12, 12);
        line(g, text("exclusive").getString(), 28, 32, 211, INK);
        if (hover) tip = List.of(text("exclusive.tip"));
        for (int i = 0; i < 3; i++) {
            int x = 8 + i * 57;
            boolean selected = tab == TABS[i], h = hot(x,45,54,18);
            slice(g, x, 45, (selected ? 112 : 0) + (h ? 56 : 0), i * 20, 54, 18);
            center(g, label(TABS[i]), x + 33, 50, 39, selected ? 0xFFFFFF : INK);
            if (h) tip = List.of(text(TABS[i].name().toLowerCase(Locale.ROOT) + ".tip"));
        }
        slice(g, 179, 45, hot(179,45,63,18) ? 65 : 0, 60, 63, 18);
        center(g, text("add"), 216, 50, 48, 0xFFFFFF);
        slice(g, 15, 174, 0, 451, 220, 2);
        int w = Math.min(202, font.width(text("safe")));
        slice(g, 125 - (w + 14) / 2, 179, 174, 236, 10, 10);
        center(g, text("safe"), 132, 180, 202, INK);
    }

    private void renderAdd(GuiGraphics g) {
        slice(g, 10, 28, hot(10,28,48,15) ? 50 : 0, 80, 48, 15);
        center(g, text("back"), 40, 31, 31, INK);
        Component title = text("to", label(tab));
        int w = Math.min(154, font.width(title));
        slice(g, 238 - w - 14, 30, 187 + 12 * (tab.ordinal() - 1), 236, 10, 10);
        center(g, title, 238 - w / 2, 31, 154, INK);
        for (int i = 1; i <= 2; i++) {
            int x = i == 1 ? 9 : 127;
            slice(g, x, 45, filter == i ? 116 : 0, over(x,45,114,18) ? 117 : 97, 114, 18);
            String name = option(i, i == 1 ? category.ordinal() : modIndex).getString();
            line(g, name, x + 7, 50, 87, filter == i ? 0xFFFFFF : INK);
            if (hot(x,45,114,18) && font.width(name) > 87) tip = List.of(Component.literal(name));
        }
    }

    private void renderRow(GuiGraphics g, int i) {
        int y = 111 + 15 * i;
        var e = results.get(scroll + i);
        Rule old = lists.entries().getOrDefault(e.id(), Rule.DEFAULT);
        boolean hover = hot(8,y,227,15);
        boolean move = adding && old != Rule.DEFAULT && old != tab;
        boolean action = hover && (move ? over(191,y+1,42,13) : over(203,y+1,18,13));
        slice(g, 8, y, 0, hover ? 332 : i % 2 == 0 ? 298 : 315, 234, 15);
        line(g, e.name(), 13, y+3, 48, INK);
        line(g, e.id().toString(), 69, y+3, 117, 0x41596F);
        if (move) {
            slice(g, 191, y+1, action ? 44 : 0, 236 + 15 * (old.ordinal()-1), 42, 13);
            center(g, text("move"), 218, y+3, 25, INK);
        } else {
            int u = !adding ? 62 : old == tab ? 164 : 0;
            slice(g, 203, y+1, u + (action && u != 164 ? 20 : 0), 221, 18, 13);
        }
        if (action) tip = List.of(!adding ? text("remove.tip") : move ? text("move.tip", label(old), label(tab))
                : old == tab ? text("already") : text("to", label(tab)));
        else if (hover) tip = List.of(Component.literal(e.name()), Component.literal(e.id().toString()), Component.literal(e.mod()));
    }

    private void renderBar(GuiGraphics g, int x, int y, int height, int pos, int max, boolean menu) {
        int h = Math.min(height, 75);
        slice(g, x, y, 243, 236, 6, h);
        if (height > h) slice(g, x, y+h, 243, 311-(height-h), 6, height-h);
        int offset = (height - 15) * pos / max;
        boolean glow = (filter != 0) == menu && over(x,y+offset,6,15);
        slice(g, x, y + offset, glow ? 153 : 145, 236, 6, 15);
    }

    private int filterX() { return filter == 1 ? 9 : 127; }
    private int optionCount() { return filter == 1 ? GROUPS.length : catalog.mods.size() + 1; }
    private void renderFilter(GuiGraphics g) {
        int x = filterX();
        slice(g, x, 63, 0, 349, 114, 100);
        for (int i=0; i<6 && menuScroll + i < optionCount(); i++) {
            int y = 65 + i * 16, index = i + menuScroll;
            boolean selected = index == (filter == 1 ? category.ordinal() : modIndex);
            boolean hover = over(x+2,y,102,16);
            slice(g, x+2, y, 118, selected ? 386 : hover ? 368 : 350, 109, 16);
            String label = option(filter, index).getString();
            line(g, label, x+7, y+4, 85, INK);
            if (hover && font.width(label)>85) tip = List.of(Component.literal(label));
        }
        if (menuLimit()>0) renderBar(g, x+104,66,92,menuScroll,menuLimit(),true);
        if (tip != null) g.renderComponentTooltip(font, tip, left + mx, top + my);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        mx = (int)x - left;
        my = (int)y - top;
        if (button != 0 || catalog == null) return super.mouseClicked(x,y,button);
        if (filter != 0) {
            if (menuLimit()>0 && over(filterX()+104,66,6,92)) return startDrag(true);
            if (over(filterX()+2,65,109,96)) {
                int index = (my - 65) / 16 + menuScroll;
                if (index < optionCount()) {
                    if (filter == 1) category = GROUPS[index]; else modIndex = index;
                    refresh(true);
                }
            }
            filter = 0;
            return true;
        }
        if (over(224,69,16,15)) { search.setValue(""); setFocused(search); return true; }
        if (over(9,67,232,19)) {
            setFocused(search);
            search.mouseClicked(x,y,button);
            return true;
        }
        setFocused(null);
        if (adding) {
            if (over(10,28,48,15)) { page(false); return true; }
            if (over(9,45,114,18) || over(127,45,114,18)) {
                filter = mx < 127 ? 1 : 2;
                menuScroll = filter == 1 ? 0 : Math.min(modIndex, menuLimit());
                return true;
            }
        } else {
            if (over(10,28,230,15)) {
                lists.exclusive(!lists.exclusive());
                send(lists.exclusive() ? Action.RESTRICT : Action.UNRESTRICT, null, null);
                return true;
            }
            if (over(179,45,63,18)) { page(true); return true; }
            for (int i=0; i<3; i++) if (over(8 + 57*i,45,54,18)) {
                tab = TABS[i]; refresh(true); return true;
            }
        }
        if (limit()>0 && over(235,111,6,rows()*15)) return startDrag(false);
        if (over(8,111,227,rows()*15)) {
            int i = (my - 111) / 15;
            if (scroll + i >= results.size()) return true;
            var id = results.get(scroll + i).id();
            Rule previous = lists.entries().getOrDefault(id, Rule.DEFAULT);
            if (adding && previous == tab) return true;
            boolean move = adding && previous != Rule.DEFAULT;
            if (over(move ? 191 : 203,112+i*15,move ? 42 : 18,13)) {
                Rule next = adding ? tab : Rule.DEFAULT;
                send(Action.SET, id, next);
                lists.set(id, next);
                refresh(false);
            }
            return true;
        }
        return super.mouseClicked(x,y,button);
    }

    private boolean startDrag(boolean menu) {
        draggingMenu = menu;
        int offset = menu ? my-66-77*menuScroll/menuLimit() : my-111-(rows()-1)*15*scroll/limit();
        dragOffset = offset >= 0 && offset < 15 ? offset : 7;
        drag(my);
        return true;
    }

    private void drag(int y) {
        if (draggingMenu) menuScroll = Mth.clamp(Math.round((y-66-dragOffset)*menuLimit()/77f),0,menuLimit());
        else scroll = Mth.clamp(Math.round((y-111-dragOffset)*limit()/((rows()-1)*15f)),0,limit());
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (dragOffset < 0) return super.mouseDragged(x,y,button,dx,dy);
        drag((int)y-top);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        dragOffset = -1;
        return super.mouseReleased(x,y,button);
    }

    @Override public boolean mouseScrolled(double x, double y, double delta) {
        int step = -(int)Math.signum(delta);
        if (filter != 0) menuScroll = Mth.clamp(menuScroll+step,0,menuLimit());
        else scroll = Mth.clamp(scroll+step,0,limit());
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == 256) {
            if (filter != 0) filter = 0;
            else if (adding) page(false);
            else onClose();
            return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }
}
