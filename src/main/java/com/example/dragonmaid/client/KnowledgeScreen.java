package com.example.dragonmaid.client;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.learning.Knowledge;
import com.example.dragonmaid.menu.KnowledgeMenu;
import com.example.dragonmaid.learning.KnowledgeUpgrades;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class KnowledgeScreen extends AbstractContainerScreen<KnowledgeMenu> {
    private static final ResourceLocation PURE_SLOT = PartnerArt.asset("pure_slot"), CURSE_SLOT = PartnerArt.asset("curse_slot"),
            PURE = PartnerArt.asset("pure"), CURSE = PartnerArt.asset("curse");
    private static final int INK_WIDTH = 69, INK_HEIGHT = 66;
    private static final int TEXT = PartnerArt.INK, GREEN = PartnerArt.JADE;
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
        addRenderableWidget(DragonScreenTabs.button(x, topPos + DragonScreenTabs.DETAILS,
                "button.dragonmaid.equipment", b -> sendAction(1)));
        addRenderableWidget(DragonScreenTabs.currentPage(x, topPos + DragonScreenTabs.KNOWLEDGE,
                "button.dragonmaid.knowledge"));
        addRenderableWidget(DragonScreenTabs.button(x, topPos + DragonScreenTabs.EQUIPMENT,
                "button.dragonmaid.accessories", b -> sendAction(2)));
        transform = addRenderableWidget(DragonScreenTabs.button(x, topPos + DragonScreenTabs.TRANSFORM,
                "button.dragonmaid.to_human", b -> sendAction(3)));
        addRenderableWidget(DragonScreenTabs.relationship(x, topPos + DragonScreenTabs.RELATIONSHIP,
                b -> sendAction(com.example.dragonmaid.menu.RelationshipMenu.OPEN)));
        addRenderableWidget(DragonScreenTabs.battle(x, topPos + DragonScreenTabs.BATTLE, menu::dragon));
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
                ? "button.dragonmaid.upgrade" : "button.dragonmaid.learn"));
        String learningHint = !menu.canLearn() ? "label.dragonmaid.learning_max"
                : menu.getSlot(KnowledgeMenu.MATERIAL_SLOT).hasItem() && menu.perItem() > 0 && menu.previewCount() == 0
                ? "label.dragonmaid.learning_no_room" : learningMaterialsHint();
        learn.setTooltip(Tooltip.create(Component.translatable(learningHint)));
        upgrade.visible = menu.knowledgeLevel() > 0 && menu.upgradeAvailable();
        upgrade.active = upgrade.visible && manage && (menu.upgradeReady() || menu.canLearnBooks());
        upgrade.setMessage(menu.upgradeReady() || !menu.canLearnBooks()
                ? label("advance", rankNumber(menu.nextLevel())) : Component.translatable("button.dragonmaid.learn"));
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
        PartnerArt art = PartnerArt.of(menu.dragon());
        PartnerArt.image(g, art.knowledge, leftPos, topPos, imageWidth, imageHeight);
        for (int i = 0; i < menu.slots.size(); i++) {
            var slot = menu.getSlot(i);
            int x = leftPos + slot.x, y = topPos + slot.y;
            if (!slot.isActive() && !bookPaid(i)) {
                DragonPanel.lockedSlot(g, x, y);
                continue;
            }
            DragonPanel.slot(g, x, y);
            if (i > KnowledgeMenu.CURSE_SLOT) continue;
            if (bookPaid(i) && !slot.hasItem()) {
                g.fill(x, y, x + 16, y + 16, 0xFFD2EBDC);
                for (int j = 0; j < 3; j++) g.fill(x + 3 + j, y + 7 + j, x + 5 + j, y + 9 + j, 0xFF207154);
                for (int j = 0; j < 7; j++) g.fill(x + 6 + j, y + 10 - j, x + 8 + j, y + 12 - j, 0xFF207154);
            } else if (i != KnowledgeMenu.MATERIAL_SLOT && !slot.hasItem()) {
                PartnerArt.image(g, i == KnowledgeMenu.CURSE_SLOT ? CURSE_SLOT : PURE_SLOT, x, y, 16, 16);
            }
            if (slot.isActive() && !menu.getCarried().isEmpty() && slot.mayPlace(menu.getCarried())) {
                g.renderOutline(x - 1, y - 1, 18, 18, 0xFF1D9667);
            }
        }

        // Preview changes the thin bar only. The full-size silhouette represents earned XP.
        int limit = progressLimit();
        int x = leftPos + 7, y = topPos + 26;
        PartnerArt.image(g, art.silhouette, x, y, INK_WIDTH, INK_HEIGHT);
        long earned = Math.min(menu.knowledge(), limit);
        int filled = (int) (INK_HEIGHT * earned / limit);
        if (filled > 0) {
            int unfilled = INK_HEIGHT - filled;
            g.blit(art.filled, x, y + unfilled, 0, unfilled, INK_WIDTH, filled, INK_WIDTH, INK_HEIGHT);
        }
        int current = (int) (66L * earned / limit);
        int preview = (int) (66L * Math.min(earned + menu.previewExperience(), limit) / limit);
        g.fill(x, topPos + 113, x + 68, topPos + 117, 0xFF505953);
        g.fill(x + 1, topPos + 114, x + 67, topPos + 116, 0xFF9DA7AD);
        g.fill(x + 1, topPos + 114, x + 1 + current, topPos + 116, 0xFF357869);
        g.fill(x + 1 + current, topPos + 114, x + 1 + preview, topPos + 116, 0xFF9CCCB8);
    }

    // The menu consumes the last free regular slot first. A lock means "not required".
    private boolean bookPaid(int index) {
        if (!menu.upgradeAvailable() || menu.bookSlotEnabled(index)) return false;
        return switch (index) {
            case KnowledgeMenu.REGULAR_A_SLOT -> menu.regularRequired() > 0;
            case KnowledgeMenu.REGULAR_B_SLOT -> menu.regularRequired() > 1;
            case KnowledgeMenu.CURSE_SLOT -> menu.curseRequired() > 0;
            default -> false;
        };
    }

    private int progressLimit() {
        return Math.max(1, menu.upgradeAvailable() ? menu.learningLimit() : Knowledge.LEARNING_MAX);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        PartnerArt.heading(g, font, 0, 0, imageWidth, title, headingIcon, menu.dragon());
        int rank = menu.knowledgeLevel();
        DragonPanel.centered(g, font, label("level", rankNumber(rank)), 41, 94, 68, TEXT);
        DragonPanel.centered(g, font, Component.literal(number(menu.knowledge()) + " / " + number(progressLimit())),
                41, 104, 68, TEXT);
        fitLabel(g, caption("abilities"), 8, 129, 66, TEXT, false);
        int detail = Math.min(rank, stages.length - 1);
        for (int i = 0; i < stages.length; i++) {
            if (stages[i].isHoveredOrFocused()) detail = i;
        }
        DragonPanel.centered(g, font, stages[detail].getMessage(), 41, 162, 66, GREEN);
        var lines = font.split(caption("stage." + detail + ".brief"), 83);
        g.pose().pushPose();
        g.pose().translate(41, 175, 0);
        g.pose().scale(0.8F, 0.8F, 1);
        for (int i = 0; i < Math.min(4, lines.size()); i++) {
            g.drawString(font, lines.get(i), -font.width(lines.get(i)) / 2, i * 11, TEXT, false);
        }
        g.pose().popPose();

        fitLabel(g, label("gain"), 89, 29, 148, TEXT, false);
        if (menu.previewCount() > 0) {
            fitLabel(g, Component.literal("×" + menu.previewCount()), 107, 46, 20, TEXT, false);
            fitLabel(g, label("xp", number(menu.previewExperience())), 130, 46, 54, GREEN, false);
        } else {
            Component prompt = !menu.canLearn() ? caption("experience_full")
                    : menu.getSlot(KnowledgeMenu.MATERIAL_SLOT).hasItem() ? label("no_gain") : caption("empty_material");
            fitLabel(g, prompt, 108, 46, 75, TEXT, false);
        }
        fitLabel(g, label("books"), 89, 69, 89, TEXT, false);
        drawBookProgress(g, false, 86, menu.regularLearned(), menu.regularRequired());
        drawBookProgress(g, true, 134, menu.curseLearned(), menu.curseRequired());
        if (menu.upgradeAvailable()) {
            int missing = Math.max(0, menu.learningLimit() - menu.knowledge());
            DragonPanel.centered(g, font, label("gap"), 214, 72, 56, TEXT);
            DragonPanel.centered(g, font, missing == 0 ? caption("enough_experience") : Component.literal(number(missing)),
                    214, 86, 56, missing == 0 ? GREEN : TEXT);
            if (rank == 0) DragonPanel.centered(g, font, label("first"), 214, 103, 57, GREEN);
        } else {
            DragonPanel.centered(g, font, caption("complete"), 214, 89, 57, GREEN);
        }
        for (int i = 0; i < 3; i++) g.fill(83 + i, 129 + i, 88 - i, 130 + i, 0xFF27594D);
        fitLabel(g, label("inventory"), 91, inventoryLabelY, 31, TEXT, false);
        drawBookMarks(g);
    }

    private void drawBookMarks(GuiGraphics g) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 210);
        for (int i = KnowledgeMenu.PLAYER_START; i < KnowledgeMenu.PLAYER_END; i++) {
            var slot = menu.getSlot(i);
            var book = slot.getItem();
            if (!KnowledgeUpgrades.isBookCandidate(book)) continue;
            var mark = switch (KnowledgeUpgrades.bookKind(book)) {
                case REGULAR -> PURE;
                case CURSE -> CURSE;
                default -> null;
            };
            if (mark != null) PartnerArt.image(g, mark, slot.x + 9, slot.y + (book.getCount() == 1 ? 9 : 0), 7, 7);
        }
        g.pose().popPose();
    }

    private void drawBookProgress(GuiGraphics g, boolean cursed, int x, int read, int required) {
        Component value = label(cursed ? "curse" : "pure", read, required);
        int tint = required > 0 && read >= required ? GREEN : cursed ? 0x853758 : 0x765322;
        fitLabel(g, value, x, 82, 41, tint, false);
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("label.dragonmaid.partner." + key, args);
    }

    private final java.text.NumberFormat numbers = java.text.NumberFormat.getIntegerInstance(java.util.Locale.ROOT);
    private String number(int n) { return numbers.format(n); }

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
                        : bookPaid(index) ? "label.dragonmaid.partner.paid"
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

    private final class StudyButton extends Button {
        private StudyButton(int x, int y, int action) {
            super(leftPos + x, topPos + y, 52, 17, Component.empty(), b -> sendAction(action), DEFAULT_NARRATION);
        }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            PartnerArt.actionFace(g, this, PartnerArt.STUDY);
        }
    }

    private final class StageButton extends Button {
        private final int rank;

        private StageButton(int rank) {
            super(leftPos + 7 + 17 * rank, topPos + 141, 17, 14,
                    Component.translatable("label.dragonmaid.knowledge_ui.stage_row", rankNumber(rank), stageName(rank)),
                    b -> {}, DEFAULT_NARRATION);
            this.rank = rank;
            setTooltip(Tooltip.create(caption("stage." + rank + ".details")));
        }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            boolean selected = rank == menu.knowledgeLevel();
            PartnerArt.row(g, PartnerArt.STAGE, getX(), getY(), width, height,
                    selected ? 2 : isHoveredOrFocused() ? 1 : 0, 3);
            DragonPanel.centered(g, font, Component.literal(rankNumber(rank)), getX() + 8, getY() + 3,
                    width - 3, selected ? 0x093B28 : TEXT);
        }
    }
}
