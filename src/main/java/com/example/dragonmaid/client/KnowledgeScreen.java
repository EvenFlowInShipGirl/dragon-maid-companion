package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.learning.Knowledge;
import com.example.dragonmaid.menu.KnowledgeMenu;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class KnowledgeScreen extends AbstractContainerScreen<KnowledgeMenu> {
    private static final ResourceLocation SILHOUETTE =
            new ResourceLocation(DragonMaid.MODID, "textures/gui/knowledge_silhouette.png");
    private static final ResourceLocation FILLED_SILHOUETTE =
            new ResourceLocation(DragonMaid.MODID, "textures/gui/knowledge_silhouette_filled.png");
    private static final ResourceLocation EMPTY_BOOK =
            new ResourceLocation(DragonMaid.MODID, "textures/gui/knowledge_empty_book.png");
    private static final int INK_WIDTH = 69, INK_HEIGHT = 66;
    private static final int TEXT = 0x404A45, GREEN = 0x285F4E;
    private static final String[] RANKS = {"0", "Ⅰ", "Ⅱ", "Ⅲ", "Ⅳ", "Ⅴ"};

    private final ItemStack headingIcon = new ItemStack(ModItems.DRAGON_MAID_GUIDE.get());
    private final Button[] stages = new Button[4];
    private Button learn, upgrade, transform;

    public KnowledgeScreen(KnowledgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 250;
        imageHeight = 216;
        inventoryLabelX = 83;
        inventoryLabelY = 128;
    }

    @Override protected void init() {
        super.init();
        leftPos = (width - imageWidth - DragonScreenTabs.WIDTH - 2) / 2;
        learn = addRenderableWidget(new StudyButton(188, 41, 0));
        upgrade = addRenderableWidget(new StudyButton(188, 100, 4));
        for (int rank = 0; rank < stages.length; rank++) {
            stages[rank] = addRenderableWidget(new StageButton(rank));
        }
        int x = DragonScreenTabs.x(leftPos, imageWidth);
        addRenderableWidget(new KnowledgeTab(x, 8, "button.dragonmaid.equipment",
                IafItemRegistry.DRAGONARMOR_IRON_0.get(), 1));
        var currentPage = addRenderableWidget(new KnowledgeTab(x, 32, "button.dragonmaid.knowledge",
                ModItems.DRAGON_MAID_GUIDE.get(), -1));
        currentPage.active = false;
        addRenderableWidget(new KnowledgeTab(x, 56, "button.dragonmaid.accessories",
                IafItemRegistry.DRAGONARMOR_IRON_2.get(), 2));
        transform = addRenderableWidget(new KnowledgeTab(x, 96, "button.dragonmaid.to_human",
                IafItemRegistry.DRAGON_HORN.get(), 3));
        updateButtons();
    }

    private void sendAction(int action) {
        if (action >= 0 && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
        }
    }

    private void updateButtons() {
        boolean manage = minecraft != null && DragonForms.canManage(menu.dragon(), minecraft.player);
        learn.active = manage && menu.previewCount() > 0;
        learn.setMessage(Component.translatable(menu.learningWillUpgrade()
                ? "label.dragonmaid.knowledge_ui.learn_and_advance" : "button.dragonmaid.learn"));
        String learningHint = !menu.canLearn() ? "label.dragonmaid.learning_max"
                : menu.getSlot(KnowledgeMenu.MATERIAL_SLOT).hasItem() && menu.perItem() > 0 && menu.previewCount() == 0
                ? "label.dragonmaid.learning_no_room" : learningMaterialsHint();
        learn.setTooltip(Tooltip.create(Component.translatable(learningHint)));
        upgrade.visible = menu.knowledgeLevel() > 0 && menu.upgradeAvailable();
        upgrade.active = upgrade.visible && manage && (menu.upgradeReady() || menu.canLearnBooks());
        upgrade.setMessage(Component.translatable(menu.upgradeReady()
                ? "button.dragonmaid.upgrade" : "label.dragonmaid.knowledge_ui.read_books"));
        Component reason = menu.upgradeReady() ? null
                : menu.canLearnBooks() ? Component.translatable("label.dragonmaid.upgrade_save_books")
                : menu.knowledge() < menu.learningLimit()
                ? Component.translatable("label.dragonmaid.upgrade_missing_knowledge", menu.learningLimit() - menu.knowledge())
                : Component.translatable("label.dragonmaid.upgrade_missing_books");
        upgrade.setTooltip(reason == null ? null : Tooltip.create(reason));
        DragonScreenTabs.updateTransform(transform, menu.dragon());
    }

    private String learningMaterialsHint() {
        return menu.knowledgeLevel() >= 2 ? "label.dragonmaid.learning_materials_curse"
                : menu.knowledgeLevel() >= 1 ? "label.dragonmaid.learning_materials_enchanted"
                : "label.dragonmaid.learning_materials";
    }

    @Override protected void containerTick() {
        super.containerTick();
        updateButtons();
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        DragonPanel.background(g, leftPos, topPos, imageWidth, imageHeight);
        rule(g, 6, 22, 238);
        workArea(g, 26, 37);
        workArea(g, 66, 54);
        rule(g, 6, 124, 68);
        rule(g, 82, 124, 162);
        g.fill(leftPos + 129, topPos + 85, leftPos + 130, topPos + 112, 0xFF969D97);
        for (var slot : menu.slots) {
            if (slot.isActive()) DragonPanel.slot(g, leftPos + slot.x, topPos + slot.y);
            else DragonPanel.lockedSlot(g, leftPos + slot.x, topPos + slot.y);
        }
        for (int index = KnowledgeMenu.REGULAR_A_SLOT; index <= KnowledgeMenu.CURSE_SLOT; index++) {
            var slot = menu.getSlot(index);
            if (slot.isActive() && !slot.hasItem()) {
                g.blit(EMPTY_BOOK, leftPos + slot.x, topPos + slot.y, 0, 0, 16, 16, 16, 16);
            }
        }

        int limit = progressLimit();
        int x = leftPos + 7;
        int y = topPos + 26;
        g.blit(SILHOUETTE, x, y, 0, 0, INK_WIDTH, INK_HEIGHT, INK_WIDTH, INK_HEIGHT);
        int filled = (int) (INK_HEIGHT * Math.min(menu.knowledge(), limit) / (long) limit);
        if (filled > 0) {
            int unfilled = INK_HEIGHT - filled;
            g.blit(FILLED_SILHOUETTE, x, y + unfilled, 0, unfilled,
                    INK_WIDTH, filled, INK_WIDTH, INK_HEIGHT);
        }
        int current = (int) (66L * Math.min(menu.knowledge(), limit) / limit);
        int preview = (int) (66L * Math.min(menu.knowledge() + menu.previewExperience(), limit) / limit);
        g.fill(x, topPos + 113, x + 68, topPos + 117, 0xFF505953);
        g.fill(x + 1, topPos + 114, x + 67, topPos + 116, 0xFF8A918C);
        g.fill(x + 1, topPos + 114, x + 1 + current, topPos + 116, 0xFF357869);
        g.fill(x + 1 + current, topPos + 114, x + 1 + preview, topPos + 116, 0xFF9CCCB8);
    }

    private void rule(GuiGraphics g, int x, int y, int length) {
        g.fill(leftPos + x, topPos + y, leftPos + x + length, topPos + y + 1, 0xFF959C96);
        g.fill(leftPos + x, topPos + y + 1, leftPos + x + length, topPos + y + 2, 0xFFDEE0DB);
    }

    private void workArea(GuiGraphics g, int y, int height) {
        g.fill(leftPos + 82, topPos + y + 1, leftPos + 244, topPos + y + height, 0xFFBDBFBC);
        g.fill(leftPos + 82, topPos + y, leftPos + 244, topPos + y + 1, 0xFF939A94);
        g.fill(leftPos + 82, topPos + y + height - 1, leftPos + 244, topPos + y + height, 0xFFE1E4DF);
    }

    private int progressLimit() {
        return menu.upgradeAvailable() ? menu.learningLimit() : Knowledge.LEARNING_MAX;
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.renderFakeItem(headingIcon, 5, 6);
        g.drawString(font, title, 24, 9, TEXT, false);
        var dragon = menu.dragon();
        if (dragon != null) {
            Component identity = Component.translatable("label.dragonmaid.knowledge_ui.identity", dragon.getName(),
                    dragon.getDragonStage(), Component.translatable(DragonForms.isHumanoid(dragon)
                            ? "label.dragonmaid.knowledge_ui.human" : "label.dragonmaid.knowledge_ui.dragon"));
            fitLabel(g, identity, 244, 9, 124, TEXT, true);
        }

        int currentRank = menu.knowledgeLevel();
        Component rankLabel = currentRank < stages.length
                ? Component.translatable("label.dragonmaid.knowledge_ui.rank", rankNumber(currentRank), stageName(currentRank))
                : Component.translatable("label.dragonmaid.accessory_level", currentRank);
        DragonPanel.centered(g, font, rankLabel, 40, 94, 70, GREEN);
        DragonPanel.centered(g, font, Component.translatable("label.dragonmaid.knowledge_ui.experience",
                menu.knowledge(), progressLimit()), 40, 104, 70, TEXT);
        g.drawString(font, caption("abilities"), 6, 129, TEXT, false);
        int detail = Math.min(currentRank, stages.length - 1);
        for (int i = 0; i < stages.length; i++) {
            if (stages[i].isHoveredOrFocused()) detail = i;
        }
        var lines = font.split(caption("stage." + detail + ".brief"), 93);
        g.pose().pushPose();
        g.pose().translate(6, 188, 0);
        g.pose().scale(0.75F, 0.75F, 1);
        for (int i = 0; i < Math.min(4, lines.size()); i++) {
            g.drawString(font, lines.get(i), 0, i * 9, TEXT, false);
        }
        g.pose().popPose();

        g.drawString(font, caption("material"), 86, 30, TEXT, false);
        ItemStack material = menu.getSlot(KnowledgeMenu.MATERIAL_SLOT).getItem();
        fitLabel(g, material.isEmpty() ? caption("empty_material") : material.getHoverName(), 109, 42, 75, TEXT, false);
        Component preview = !menu.canLearn() ? caption("experience_full")
                : menu.previewCount() > 0 ? Component.translatable("label.dragonmaid.learning_preview",
                        menu.previewExperience(), menu.previewCount()) : caption("waiting_material");
        fitLabel(g, preview, 109, 52, 75, GREEN, false);

        g.drawString(font, caption("books"), 86, 71, TEXT, false);
        Component next = menu.upgradeAvailable()
                ? Component.translatable("label.dragonmaid.knowledge_ui.next", rankNumber(menu.nextLevel()))
                : caption("complete");
        fitLabel(g, next, 240, 71, 61, TEXT, true);
        drawBookProgress(g, false, 86, menu.regularLearned(), menu.regularRequired());
        drawBookProgress(g, true, 135, menu.curseLearned(), menu.curseRequired());
        if (menu.upgradeAvailable()) {
            Component bookHint = currentRank == 0 ? Component.translatable("label.dragonmaid.knowledge_first_step")
                    : menu.knowledge() >= menu.learningLimit() ? caption("enough_experience")
                    : Component.translatable("label.dragonmaid.knowledge_ui.experience_left",
                            menu.learningLimit() - menu.knowledge());
            fitLabel(g, bookHint, 240, 92, currentRank == 0 ? 84 : 78, TEXT, true);
        }
        g.drawString(font, caption("inventory"), inventoryLabelX, inventoryLabelY, TEXT, false);
    }

    private void drawBookProgress(GuiGraphics g, boolean cursed, int x, int read, int required) {
        Component value = Component.translatable("label.dragonmaid.knowledge_ui." + (cursed ? "cursed" : "regular"),
                read, required);
        fitLabel(g, value, x, 84, 46, required > 0 && read >= required ? GREEN : TEXT, false);
    }

    private void fitLabel(GuiGraphics g, Component value, int x, int y, int width, int color, boolean right) {
        int textWidth = font.width(value);
        float scale = Math.min(1F, (float) width / Math.max(1, textWidth));
        g.pose().pushPose();
        g.pose().translate(x, y + (1 - scale) * 4, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, value, right ? -textWidth : 0, 0, color, false);
        g.pose().popPose();
    }

    private static String rankNumber(int rank) {
        return rank >= 0 && rank < RANKS.length ? RANKS[rank] : Integer.toString(rank);
    }

    private static Component caption(String label) {
        return Component.translatable("label.dragonmaid.knowledge_ui." + label);
    }

    private static Component stageName(int rank) {
        return caption("stage." + rank);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
        for (int index = KnowledgeMenu.REGULAR_A_SLOT; index <= KnowledgeMenu.CURSE_SLOT; index++) {
            var slot = menu.getSlot(index);
            if (!slot.hasItem() && DragonPanel.hovering(mouseX, mouseY, leftPos + slot.x, topPos + slot.y)) {
                g.renderTooltip(font, Component.translatable(menu.knowledgeLevel() == 0 ? "label.dragonmaid.knowledge_first_step"
                        : !menu.upgradeAvailable() ? "label.dragonmaid.knowledge_max"
                        : !menu.bookSlotEnabled(index) ? "label.dragonmaid.upgrade_slot_locked"
                        : index == KnowledgeMenu.CURSE_SLOT ? "label.dragonmaid.upgrade_curse_slot"
                        : "label.dragonmaid.upgrade_regular_slot"), mouseX, mouseY);
            }
        }
        var material = menu.getSlot(KnowledgeMenu.MATERIAL_SLOT);
        if (!material.hasItem() && DragonPanel.hovering(mouseX, mouseY, leftPos + material.x, topPos + material.y)) {
            g.renderTooltip(font, Component.translatable(learningMaterialsHint()), mouseX, mouseY);
        }
    }

    private final class KnowledgeTab extends DragonScreenTabs.PageButton {
        private final ItemStack icon;
        private final boolean current;

        private KnowledgeTab(int x, int y, String label, Item item, int action) {
            super(x, topPos + y, Component.translatable(label), b -> sendAction(action));
            icon = new ItemStack(item);
            current = action < 0;
        }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX(), y = getY();
            int background = current ? 0xFFC6C6C6 : active && isHoveredOrFocused() ? 0xFFCCD5CF
                    : active ? 0xFFAAAAAA : 0xFF909090;
            g.fill(x, y, x + width, y + height, 0xFF292D2A);
            g.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFFDDDDE0);
            g.fill(x + 2, y + 2, x + width - 1, y + height - 1, background);
            if (current) g.fill(x + width - 3, y + 5, x + width - 1, y + height - 5, 0xFF397560);
            g.pose().pushPose();
            g.pose().translate(x + 4, y + 4, 0);
            g.pose().scale(0.75F, 0.75F, 1);
            g.renderFakeItem(icon, 0, 0);
            g.pose().popPose();
            renderString(g, font, current ? GREEN : TEXT);
        }

        @Override public void renderString(GuiGraphics g, Font font, int color) {
            fitLabel(g, getMessage(), getX() + 19, getY() + 6, getWidth() - 24, color, false);
        }
    }

    private final class StudyButton extends Button {
        private StudyButton(int x, int y, int action) {
            super(leftPos + x, topPos + y, 52, 17, Component.empty(), b -> sendAction(action), DEFAULT_NARRATION);
        }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX(), y = getY();
            g.fill(x, y, x + width, y + height, 0xFF292D2A);
            g.fill(x + 1, y + 1, x + width - 1, y + height - 1, active ? 0xFFA9BEB0 : 0xFFD3D3D3);
            g.fill(x + 2, y + 2, x + width - 1, y + height - 1,
                    !active ? 0xFFAAAAAA : isHoveredOrFocused() ? 0xFF769782 : 0xFF617E6C);
            DragonPanel.centered(g, font, getMessage(), x + width / 2, y + 5, width - 6,
                    active ? 0xFFFFFFFF : 0xFF555C57);
        }
    }

    private final class StageButton extends Button {
        private final int rank;

        private StageButton(int rank) {
            super(leftPos + 6, topPos + 142 + 11 * rank, 68, 11,
                    Component.translatable("label.dragonmaid.knowledge_ui.stage_row", rankNumber(rank), stageName(rank)),
                    b -> {}, DEFAULT_NARRATION);
            this.rank = rank;
            setTooltip(Tooltip.create(caption("stage." + rank + ".details")));
        }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX(), y = getY();
            boolean selected = rank == menu.knowledgeLevel();
            if (selected || isHoveredOrFocused()) {
                g.fill(x, y, x + width, y + height, selected ? 0xFFA7BAB0 : 0xFFB4C3B7);
            }
            if (selected) g.fill(x, y, x + 2, y + height, 0xFF397560);
            fitLabel(g, getMessage(), x + 4, y + 2, width - 7, selected ? GREEN : TEXT, false);
        }
    }
}
