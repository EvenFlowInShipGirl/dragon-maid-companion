package com.example.dragonmaid.client;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.menu.AccessoryMenu;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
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
        addRenderableWidget(DragonScreenTabs.button(x, topPos + DragonScreenTabs.DETAILS, "button.dragonmaid.equipment",
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 1)));
        knowledge = addRenderableWidget(DragonScreenTabs.button(x, topPos + DragonScreenTabs.KNOWLEDGE, "button.dragonmaid.knowledge",
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 2)));
        addRenderableWidget(DragonScreenTabs.currentPage(x, topPos + DragonScreenTabs.EQUIPMENT, "button.dragonmaid.accessories"));
        addRenderableWidget(DragonScreenTabs.relationship(x, topPos + DragonScreenTabs.RELATIONSHIP,
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId,
                        com.example.dragonmaid.menu.RelationshipMenu.OPEN)));
        addRenderableWidget(DragonScreenTabs.battle(x, topPos + DragonScreenTabs.BATTLE, menu::dragon));
        transform = addRenderableWidget(DragonScreenTabs.button(x, topPos + DragonScreenTabs.TRANSFORM, "button.dragonmaid.to_human",
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 3)));
        pickup = addRenderableWidget(PartnerArt.pickup(leftPos + 176, topPos + 57,
                Component.translatable("button.dragonmaid.pickup.off"),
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
        var dragon = menu.dragon();
        PartnerArt.image(g, PartnerArt.of(dragon).gear, leftPos, topPos, imageWidth, imageHeight);
        if (dragon != null) {
            g.enableScissor(leftPos + 8, topPos + 23, leftPos + 72, topPos + 104);
            boolean human = DragonForms.isHumanoid(dragon);
            // Native wings scale with render size, while the collision scale caps at 7.
            // Use a fractional scale to avoid shrinking an entire stage to one GUI unit.
            float scale = human ? 1F : 38F / (27F * Math.max(1F, dragon.getRenderSize()));
            g.pose().pushPose();
            // Keep the wings behind the body in front of the panel at all ages.
            g.pose().translate(leftPos + 40, topPos + (human ? 100 : 73), human ? 0 : 75);
            g.pose().scale(scale, scale, scale);
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, 0, 0, 27,
                    leftPos + 40 - mouseX, topPos + 60 - mouseY, dragon);
            g.pose().popPose();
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
        var dragon = menu.dragon();
        PartnerArt.heading(g, font, 0, 0, imageWidth, title, IafItemRegistry.DRAGONARMOR_IRON_2.get().getDefaultInstance(), dragon);
        if (dragon != null) {
            gauge(g, "health", 163, (int) Math.ceil(dragon.getHealth()), (int) Math.ceil(dragon.getMaxHealth()), 0xFFB75859);
            gauge(g, "hunger", 188, dragon.getHunger(), 100, 0xFFAE7633);
        }
        g.drawString(font, Component.translatable("label.dragonmaid.equipment.armor"), 82, 21, PartnerArt.INK, false);
        g.drawString(font, Component.translatable("label.dragonmaid.equipment.accessories"), 82, 49, PartnerArt.INK, false);
        g.drawString(font, Component.translatable("label.dragonmaid.equipment.pickup"), 176, 47, PartnerArt.INK, false);
        DragonPanel.centered(g, font, Component.translatable("label.dragonmaid.equipment.hands"),
                40, 110, 64, PartnerArt.INK);
        g.drawString(font, Component.translatable("label.dragonmaid.dragon_storage"), 82, 77, PartnerArt.INK, false);
        String capacity = menu.storageSlots() + " / " + (AccessoryMenu.STORAGE_END - AccessoryMenu.STORAGE_START);
        g.drawString(font, capacity, 242 - font.width(capacity), 77, 0x536257, false);
        g.drawString(font, playerInventoryTitle, 82, 145, PartnerArt.INK, false);
        DragonPanel.centered(g, font, Component.translatable("label.dragonmaid.accessory_knowledge", menu.knowledgeLevel()),
                40, 141, 64, 0x404040);
    }
    private void gauge(GuiGraphics g, String key, int y, int value, int max, int color) {
        DragonPanel.centered(g, font, Component.translatable("label.dragonmaid.partner." + key, value, max),
                40, y, 62, PartnerArt.INK);
        int amount = Math.max(0, Math.min(58, value * 58 / Math.max(1, max)));
        g.fill(10, y + 11, 70, y + 16, 0xFF748292);
        g.fill(11, y + 12, 69, y + 15, 0xFFE7F0F7);
        g.fill(11, y + 12, 11 + amount, y + 15, color);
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
