package com.example.dragonmaid.client;

import com.example.dragonmaid.data.CompanionAffinity;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.menu.RelationshipMenu;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import java.text.NumberFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class RelationshipScreen extends AbstractContainerScreen<RelationshipMenu> {
    private Button transform;
    private NumberFormat scoreFormat;

    public RelationshipScreen(RelationshipMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 250;
        imageHeight = 202;
    }

    @Override protected void init() {
        super.init();
        leftPos = Math.max(0, (width - imageWidth - DragonScreenTabs.WIDTH - 2) / 2);
        scoreFormat = NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag(minecraft.getLanguageManager().getSelected().replace('_', '-')));
        scoreFormat.setMaximumFractionDigits(2);
        int x = DragonScreenTabs.x(leftPos, imageWidth);
        addRenderableWidget(DragonScreenTabs.button(x, topPos + DragonScreenTabs.DETAILS, "button.dragonmaid.equipment", b -> send(1)));
        addRenderableWidget(DragonScreenTabs.button(x, topPos + DragonScreenTabs.KNOWLEDGE, "button.dragonmaid.knowledge", b -> send(2)));
        addRenderableWidget(DragonScreenTabs.button(x, topPos + DragonScreenTabs.EQUIPMENT, "button.dragonmaid.accessories", b -> send(3)));
        addRenderableWidget(DragonScreenTabs.relationship(x, topPos + DragonScreenTabs.RELATIONSHIP, b -> {}).current());
        addRenderableWidget(DragonScreenTabs.battle(x, topPos + DragonScreenTabs.BATTLE, menu::dragon));
        transform = addRenderableWidget(DragonScreenTabs.button(x, topPos + DragonScreenTabs.TRANSFORM,
                "button.dragonmaid.to_human", b -> send(4)));
        DragonScreenTabs.updateTransform(transform, menu.dragon());
    }

    private void send(int button) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
    }

    @Override protected void containerTick() {
        super.containerTick();
        DragonScreenTabs.updateTransform(transform, menu.dragon());
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        if (mouseX >= leftPos + 10 && mouseX < leftPos + imageWidth - 10
                && mouseY >= topPos + 153 && mouseY < topPos + 182) {
            graphics.renderTooltip(font, Component.translatable("text.dragonmaid.relationship.meal"), mouseX, mouseY);
        }
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        PartnerArt.image(graphics, PartnerArt.of(menu.dragon()).companion, leftPos, topPos, imageWidth, imageHeight);
        var charm = ModItems.MINIATURE_CHARM.get().getDefaultInstance();
        PartnerArt.heading(graphics, font, leftPos, topPos, imageWidth, title, charm, menu.dragon());
        graphics.pose().pushPose();
        graphics.pose().translate(leftPos + 10, topPos + 30, 0);
        graphics.pose().scale(1.6F, 1.6F, 1);
        graphics.renderFakeItem(charm, 0, 0);
        graphics.pose().popPose();

        int start = leftPos + 12;
        int end = leftPos + imageWidth - 12;
        int y = topPos + 61;
        graphics.fill(start - 1, y - 1, end + 1, y + 6, 0xFF59625B);
        graphics.fill(start, y, end, y + 5, 0xFF9EACB8);
        int score = menu.hundredths();
        if (score >= 0) {
            int filled = (end - start) * score / (CompanionAffinity.MAX * 100);
            if (filled > 0) graphics.fill(start, y, start + filled, y + 5, 0xFF228065);
        }
        int middle = (start + end) / 2;
        graphics.fill(start, y + 5, start + 1, y + 10, 0xFF59625B);
        graphics.fill(middle, y + 5, middle + 1, y + 10, 0xFF59625B);
        graphics.fill(end - 1, y + 5, end, y + 10, 0xFF59625B);

        graphics.fill(leftPos + 10, topPos + 138, leftPos + 12, topPos + 150, 0xFF228065);
        graphics.renderFakeItem(IafItemRegistry.DRAGON_MEAL.get().getDefaultInstance(), leftPos + 11, topPos + 159);
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        int center = imageWidth / 2;
        int value = menu.hundredths();
        Component score = Component.translatable("text.dragonmaid.relationship.score",
                value >= 0 ? scoreFormat.format(value / 100.0) : "—", CompanionAffinity.MAX);
        graphics.drawString(font, score, 238 - font.width(score), 40, 0x303D35, false);
        graphics.drawString(font, Component.translatable("text.dragonmaid.relationship.current"), 42, 40, 0x404A45, false);
        graphics.drawString(font, Component.literal("0"), 12, 74, 0x536257, false);
        DragonPanel.centered(graphics, font, Component.literal("100"), center, 74, 32, 0x536257);
        String max = Integer.toString(CompanionAffinity.MAX);
        graphics.drawString(font, max, 238 - font.width(max), 74, 0x536257, false);
        var lines = font.split(Component.translatable("text.dragonmaid.relationship.meal"), 220);
        int lineY = 110 - (lines.size() - 1) * (font.lineHeight + 1) / 2;
        for (var line : lines) {
            graphics.drawString(font, line, center - font.width(line) / 2, lineY, PartnerArt.INK, false);
            lineY += font.lineHeight + 1;
        }
        graphics.drawString(font, Component.translatable("text.dragonmaid.relationship.care"), 16, 140, PartnerArt.JADE, false);
        graphics.drawString(font, IafItemRegistry.DRAGON_MEAL.get().getDescription(), 34, 156, 0x303D35, false);
        graphics.drawString(font, Component.translatable("text.dragonmaid.relationship.meal_progress"), 34, 168, 0x536257, false);
    }
}
