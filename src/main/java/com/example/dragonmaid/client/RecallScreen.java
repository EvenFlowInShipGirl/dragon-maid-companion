package com.example.dragonmaid.client;

import com.example.dragonmaid.menu.RecallMenu;
import com.example.dragonmaid.network.DragonNetwork;
import com.example.dragonmaid.network.RecallRequestMessage;
import com.example.dragonmaid.network.RecallRosterMessage;
import com.example.dragonmaid.recall.RecallQuote;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class RecallScreen extends AbstractContainerScreen<RecallMenu> {
    private final List<Button> rows = new ArrayList<>();
    private Button previous, next, recall;
    private UUID selected;
    private int confirmedCost = -1;
    public RecallScreen(RecallMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 320; imageHeight = 234;
    }
    public static void receive(RecallRosterMessage message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.containerMenu instanceof RecallMenu menu && menu.containerId == message.menuId()) {
            menu.roster = message;
            if (mc.screen instanceof RecallScreen screen && screen.menu == menu) screen.updateRows();
        }
    }
    @Override protected void init() {
        super.init(); rows.clear();
        for (int i = 0; i < RecallMenu.PAGE_SIZE; i++) {
            final int index = i;
            rows.add(addRenderableWidget(Button.builder(Component.empty(), b -> {
                if (menu.roster != null && index < menu.roster.rows().size()) {
                    selected = menu.roster.rows().get(index).id(); confirmedCost = -1; updateRows();
                }
            }).bounds(leftPos + 8, topPos + 28 + i * 25, 120, 22).build()));
        }
        previous = addRenderableWidget(Button.builder(Component.literal("<"), b -> page(0))
                .bounds(leftPos + 8, topPos + 182, 22, 20).build());
        next = addRenderableWidget(Button.builder(Component.literal(">"), b -> page(1))
                .bounds(leftPos + 106, topPos + 182, 22, 20).build());
        addRenderableWidget(Button.builder(tr("refresh"), b -> page(2))
                .bounds(leftPos + 8, topPos + 207, 120, 20).build());
        recall = addRenderableWidget(Button.builder(tr("recall"), b -> confirm())
                .bounds(leftPos + 140, topPos + 182, 172, 20).build());
        updateRows();
    }
    private void page(int action) {
        confirmedCost = -1;
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
    }
    private RecallRosterMessage.Row selectedRow() {
        if (menu.roster == null) return null;
        return menu.roster.rows().stream().filter(row -> row.id().equals(selected)).findFirst().orElse(null);
    }
    private void confirm() {
        var row = selectedRow();
        if (row == null || row.cost() < 0 || menu.roster.pending()) return;
        if (confirmedCost != row.cost()) { confirmedCost = row.cost(); updateRows(); return; }
        DragonNetwork.CHANNEL.sendToServer(new RecallRequestMessage(menu.containerId, row.id(), confirmedCost));
        confirmedCost = -1; recall.active = false;
    }
    private void updateRows() {
        if (rows.isEmpty()) return;
        var roster = menu.roster;
        if (roster != null && selectedRow() == null) {
            selected = roster.rows().isEmpty() ? null : roster.rows().get(0).id(); confirmedCost = -1;
        }
        for (int i = 0; i < rows.size(); i++) {
            Button b = rows.get(i);
            b.visible = roster != null && i < roster.rows().size();
            if (b.visible) {
                var row = roster.rows().get(i);
                b.setMessage(Component.literal((row.id().equals(selected) ? "› " : "") + font.plainSubstrByWidth(displayName(row), 100)));
                b.setTooltip(Tooltip.create(Component.literal(displayName(row))));
            }
        }
        previous.active = roster != null && roster.page() > 0;
        next.active = roster != null && roster.page() + 1 < roster.pages();
        var row = selectedRow();
        if (row != null && row.cost() != confirmedCost) confirmedCost = -1;
        recall.active = row != null && row.cost() >= 0 && !roster.pending();
        recall.setMessage(row != null && confirmedCost >= 0
                ? tr("confirm", font.plainSubstrByWidth(displayName(row), 100)) : tr("recall"));
    }
    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos - 2, topPos - 2, leftPos + imageWidth + 2, topPos + imageHeight + 2, 0xFF272B31);
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFFD5D1C5);
        graphics.fill(leftPos + 133, topPos + 26, leftPos + 135, topPos + 202, 0xFF8B8982);
    }
    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 9, 9, 0x30363D, false);
        var roster = menu.roster;
        if (roster == null || roster.rows().isEmpty()) {
            g.drawWordWrap(font, tr("empty"), 12, 38, 120, 0x555555);
        }
        if (roster != null) g.drawCenteredString(font, tr("page", roster.page() + 1, roster.pages()), 68, 188, 0xEEEEEE);
        var row = selectedRow();
        if (row != null) {
            g.drawString(font, font.plainSubstrByWidth(displayName(row), 170), 142, 29, 0x222222, false);
            String entityKey = "entity." + row.type().replace(':', '.');
            g.drawString(font, Component.translatable(entityKey), 142, 45, 0x444444, false);
            line(g, tr(row.male() ? "male" : "female").append(" · ").append(tr(row.humanoid() ? "humanoid" : "dragon")), 59);
            line(g, tr("state." + row.state().name().toLowerCase(java.util.Locale.ROOT))
                    .append(row.injured() ? Component.literal(" · ").append(tr("state.injured")) : Component.empty()), 73);
            line(g, tr("age", row.ageTicks() / 24000), 91);
            line(g, tr("knowledge", row.knowledgeLevel(), row.knowledge()), 105);
            g.drawString(font, "UID", 142, 118, 0x777777, false);
            String uuid = row.id().toString();
            g.drawString(font, uuid.substring(0, 18), 142, 128, 0x777777, false);
            g.drawString(font, uuid.substring(18), 142, 138, 0x777777, false);
            if (row.cost() >= 0) line(g, tr("cost", row.cost()), 153);
            line(g, distance(row), 165);
        } else line(g, tr("select"), 40);
        if (roster != null) g.drawWordWrap(font, roster.pending() ? tr("pending") : roster.status(), 142, 209, 170, 0x555555);
    }
    private static String displayName(RecallRosterMessage.Row row) {
        return row.name().isBlank() ? tr("unnamed").getString() : row.name();
    }
    private static Component distance(RecallRosterMessage.Row row) {
        if (row.distance() == RecallQuote.CROSS_DIMENSION)
            return tr(row.lastKnown() ? "distance_recorded_dimension" : "distance_dimension");
        if (row.distance() < 0) return tr("distance_unknown");
        return tr(row.lastKnown() ? "distance_recorded" : "distance_current", row.distance());
    }
    private void line(GuiGraphics graphics, Component text, int y) {
        graphics.drawString(font, font.plainSubstrByWidth(text.getString(), 170), 142, y, 0x444444, false);
    }
    @Override public void render(GuiGraphics graphics, int x, int y, float partialTick) {
        renderBackground(graphics); super.render(graphics, x, y, partialTick); renderTooltip(graphics, x, y);
    }
    private static net.minecraft.network.chat.MutableComponent tr(String suffix, Object... args) { return Component.translatable("screen.dragonmaid.recall." + suffix, args); }
}
