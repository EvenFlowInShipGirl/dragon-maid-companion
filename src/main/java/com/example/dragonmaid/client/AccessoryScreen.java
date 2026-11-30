package com.example.dragonmaid.client;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.menu.AccessoryMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class AccessoryScreen extends AbstractContainerScreen<AccessoryMenu> {
    private static final String[] PICKUP_KEYS = {"all", "off", "matching"};
    private Button knowledge, transform, pickup;
    public AccessoryScreen(AccessoryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title); imageWidth = 252; imageHeight = 232;
    }
    @Override protected void init() {
        super.init();
        leftPos = Math.max(0, (width - imageWidth - DragonScreenTabs.WIDTH - 2) / 2);
        topPos = Math.max(0, (height - imageHeight) / 2);
        int x = DragonScreenTabs.x(leftPos, imageWidth);
        addRenderableWidget(DragonScreenTabs.button(x, topPos + 8, "button.dragonmaid.equipment",
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 1)));
        knowledge = addRenderableWidget(DragonScreenTabs.button(x, topPos + 32, "button.dragonmaid.knowledge",
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 2)));
        addRenderableWidget(DragonScreenTabs.currentPage(x, topPos + 56, "button.dragonmaid.accessories"));
        transform = addRenderableWidget(DragonScreenTabs.button(x, topPos + 96, "button.dragonmaid.to_human",
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 3)));
        pickup = addRenderableWidget(DragonScreenTabs.button(leftPos + 176, topPos + 40, "button.dragonmaid.pickup.off",
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, AccessoryMenu.CYCLE_PICKUP)));
        updateButtons();
    }
    private void updateButtons() {
        knowledge.active = minecraft != null && DragonForms.canManage(menu.dragon(), minecraft.player);
        knowledge.setTooltip(knowledge.active ? null : Tooltip.create(Component.translatable("message.dragonmaid.cannot_manage")));
        DragonScreenTabs.updateTransform(transform, menu.dragon());
        pickup.active = menu.storageSlots() > 0;
        int mode = menu.pickupMode();
        pickup.setMessage(Component.translatable("button.dragonmaid.pickup."
                + PICKUP_KEYS[mode >= 0 && mode < PICKUP_KEYS.length ? mode : 1]));
    }
    @Override protected void containerTick() {
        super.containerTick();
        updateButtons();
    }
    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        DragonPanel.background(g, leftPos, topPos, imageWidth, imageHeight);
        g.fill(leftPos + 7, topPos + 17, leftPos + 73, topPos + 128, 0xFF373737);
        g.fill(leftPos + 8, topPos + 18, leftPos + 72, topPos + 127, 0xFF171717);
        var dragon = menu.dragon();
        if (dragon != null) {
            g.enableScissor(leftPos + 8, topPos + 18, leftPos + 72, topPos + 127);
            int size = DragonForms.isHumanoid(dragon) ? 31 : Math.max(1, (int) (17 * 0.4F / Math.max(0.4F, dragon.getScale())));
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, leftPos + 40, topPos + 122, size,
                    leftPos + 40 - mouseX, topPos + 70 - mouseY, dragon);
            g.disableScissor();
        }
        // IAF's empty gear silhouettes use an immediate texture blit. Keep these
        // separate from the buffered fills below so their layering stays intact.
        for (int index = AccessoryMenu.GEAR_START; index < AccessoryMenu.GEAR_END; index++) {
            var slot = menu.slots.get(index);
            int x = leftPos + slot.x, y = topPos + slot.y;
            DragonPanel.gearSlot(g, x, y, index, !slot.hasItem());
        }
        // All remaining slot artwork consists of ordered GUI fills. A locked slot
        // has ten fills, so batch these rather than flushing after every rectangle.
        g.drawManaged(() -> {
            for (int index = AccessoryMenu.ACCESSORY_START; index < AccessoryMenu.STORAGE_END; index++) {
                var slot = menu.slots.get(index);
                int x = leftPos + slot.x, y = topPos + slot.y;
                if (!slot.isActive()) DragonPanel.lockedSlot(g, x, y);
                else if (index < AccessoryMenu.ACCESSORY_END) DragonPanel.accessorySlot(g, x, y, !slot.hasItem());
                else DragonPanel.slot(g, x, y);
            }
            for (int index = AccessoryMenu.PLAYER_START; index < AccessoryMenu.PLAYER_END; index++) {
                var slot = menu.getSlot(index);
                DragonPanel.slot(g, leftPos + slot.x, topPos + slot.y);
            }
            for (int index = AccessoryMenu.HAND_START; index < AccessoryMenu.HAND_END; index++) {
                var slot = menu.getSlot(index);
                int x = leftPos + slot.x, y = topPos + slot.y;
                if (!slot.isActive()) DragonPanel.lockedSlot(g, x, y);
                else {
                    DragonPanel.slot(g, x, y);
                    if (!slot.hasItem()) drawHandOutline(g, x, y, index == AccessoryMenu.HAND_START);
                }
            }
        });
    }
    private static void drawHandOutline(GuiGraphics g, int x, int y, boolean main) {
        int shade = 0xFF626262;
        if (main) {
            for (int i = 2; i <= 12; i++) g.fill(x + i, y + 14 - i, x + i + 2, y + 16 - i, shade);
            g.fill(x + 3, y + 8, x + 5, y + 10, shade);
            g.fill(x + 7, y + 12, x + 9, y + 14, shade);
        } else {
            g.fill(x + 3, y + 2, x + 13, y + 4, shade);
            g.fill(x + 3, y + 4, x + 5, y + 10, shade);
            g.fill(x + 11, y + 4, x + 13, y + 10, shade);
            g.fill(x + 5, y + 10, x + 7, y + 12, shade);
            g.fill(x + 9, y + 10, x + 11, y + 12, shade);
            g.fill(x + 7, y + 12, x + 9, y + 14, shade);
        }
    }
    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 6, 0x404040, false);
        Component inventoryName = Component.translatable("label.dragonmaid.dragon_storage")
                .append(" · " + menu.storageSlots() + " / 27");
        DragonPanel.centered(g, font, inventoryName, 162, 63, 160, 0x404040);
        g.drawString(font, playerInventoryTitle, 82, 138, 0x404040, false);
        DragonPanel.centered(g, font, Component.translatable("label.dragonmaid.accessory_knowledge", menu.knowledgeLevel()),
                40, 141, 64, 0x404040);
    }
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g); super.render(g, mouseX, mouseY, partial); renderTooltip(g, mouseX, mouseY);
        for (int i = menu.unlockedSlots(); i < AccessoryMenu.ACCESSORY_SLOTS; i++) {
            var slot = menu.getSlot(AccessoryMenu.ACCESSORY_START + i);
            if (DragonPanel.hovering(mouseX, mouseY, leftPos + slot.x, topPos + slot.y))
                g.renderTooltip(font, Component.translatable("label.dragonmaid.accessory_locked"), mouseX, mouseY);
        }
        for (int i = menu.storageSlots(); i < AccessoryMenu.STORAGE_END - AccessoryMenu.STORAGE_START; i++) {
            var slot = menu.getSlot(AccessoryMenu.STORAGE_START + i);
            if (DragonPanel.hovering(mouseX, mouseY, leftPos + slot.x, topPos + slot.y))
                g.renderTooltip(font, Component.translatable("label.dragonmaid.storage_locked"), mouseX, mouseY);
        }
        for (int i = AccessoryMenu.HAND_START; i < AccessoryMenu.HAND_END; i++) {
            var slot = menu.getSlot(i);
            if (!slot.hasItem() && DragonPanel.hovering(mouseX, mouseY, leftPos + slot.x, topPos + slot.y)) {
                var hint = Component.translatable(i == AccessoryMenu.HAND_START ? "label.dragonmaid.hand_weapon" : "label.dragonmaid.hand_shield");
                if (!slot.isActive()) hint.append(" · ").append(Component.translatable("label.dragonmaid.hands_locked"));
                g.renderTooltip(font, hint, mouseX, mouseY);
            }
        }
    }
}
