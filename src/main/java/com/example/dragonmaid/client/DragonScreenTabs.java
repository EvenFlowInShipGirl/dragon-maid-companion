package com.example.dragonmaid.client;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraftforge.client.ForgeHooksClient;

/** Stable sidebar placement on the companion pages, with fitted bilingual button captions. */
public final class DragonScreenTabs {
    public static final int WIDTH = 66;
    public static final int DETAILS = 8, KNOWLEDGE = 32, EQUIPMENT = 56, TRANSFORM = 80, RELATIONSHIP = 104, BATTLE = 128;
    public static final String DEVELOPMENT = "message.dragonmaid.in_development";
    static final String COMBAT_TITLE = "menu.dragonmaid.combat_list";
    private DragonScreenTabs() {}
    public static int x(int panelLeft, int panelWidth) { return panelLeft + panelWidth + 2; }
    public static PageButton button(int x, int y, String label, Button.OnPress action) {
        return new PageButton(x, y, Component.translatable(label), action).icon(switch (label) {
            case "button.dragonmaid.equipment" -> IafItemRegistry.DRAGONARMOR_IRON_0.get();
            case "button.dragonmaid.knowledge" -> ModItems.DRAGON_MAID_GUIDE.get();
            case "button.dragonmaid.accessories" -> IafItemRegistry.DRAGONARMOR_IRON_2.get();
            case "button.dragonmaid.to_human", "button.dragonmaid.to_dragon" -> IafItemRegistry.DRAGON_HORN.get();
            case COMBAT_TITLE -> Items.IRON_SWORD;
            case "menu.dragonmaid.relationship" -> IafItemRegistry.DRAGON_MEAL.get();
            default -> null;
        });
    }
    public static PageButton currentPage(int x, int y, String label) {
        return button(x, y, label, ignored -> {}).current();
    }
    public static PageButton relationship(int x, int y, Button.OnPress action) {
        return button(x, y, "menu.dragonmaid.relationship", action);
    }
    public static PageButton battle(int x, int y, Supplier<EntityDragonBase> dragon) {
        return button(x, y, COMBAT_TITLE, ignored -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen != null) ForgeHooksClient.pushGuiLayer(mc, new CombatSettingsScreen(mc.screen, dragon));
        });
    }
    public static void updateTransform(Button button, EntityDragonBase dragon) {
        Minecraft mc = Minecraft.getInstance();
        boolean human = dragon != null && DragonForms.isHumanoid(dragon);
        button.setMessage(Component.translatable(human ? "button.dragonmaid.to_dragon" : "button.dragonmaid.to_human"));
        boolean valid = DragonForms.canManage(dragon, mc.player);
        boolean unlocked = human || dragon != null && DragonForms.unlocked(dragon);
        button.active = valid && unlocked;
        button.setTooltip(!valid ? Tooltip.create(Component.translatable("message.dragonmaid.cannot_manage"))
                : !unlocked ? Tooltip.create(Component.translatable("message.dragonmaid.locked")) : null);
    }
    public static class PageButton extends Button {
        private ItemStack icon = ItemStack.EMPTY;
        private boolean selected, locked;

        public PageButton(int x, int y, Component label, OnPress action) { super(x, y, WIDTH, 20, label, action, DEFAULT_NARRATION); }
        public PageButton icon(ItemLike item) {
            icon = item == null ? ItemStack.EMPTY : new ItemStack(item);
            return this;
        }
        public PageButton current() {
            selected = true;
            active = false;
            return this;
        }
        public PageButton locked() {
            locked = true;
            setTooltip(Tooltip.create(Component.translatable(DEVELOPMENT)));
            return this;
        }
        PageButton copyForNavigation(int x, int y, Runnable returnToParent) {
            PageButton copy = new PageButton(x, y, getMessage(), ignored -> {
                returnToParent.run();
                if (active) onPress();
            });
            copy.active = active || selected;
            copy.visible = visible;
            copy.icon = icon;
            copy.locked = locked;
            copy.setTooltip(getTooltip());
            return copy;
        }
        // The original message remains the narration and navigation identity, even on the overlay.
        private Component caption() {
            if (!(getMessage().getContents() instanceof TranslatableContents t)) return getMessage();
            String tab = switch (t.getKey()) {
                case "button.dragonmaid.equipment" -> "details";
                case "button.dragonmaid.knowledge" -> "knowledge";
                case "button.dragonmaid.accessories" -> "gear";
                case "menu.dragonmaid.relationship" -> "bond";
                case COMBAT_TITLE -> "combat";
                default -> null;
            };
            return tab == null ? getMessage() : Component.translatable("label.dragonmaid.partner.tab." + tab);
        }
        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX(), y = getY();
            int state = selected ? 2 : active && isHoveredOrFocused() ? 1 : locked || !active ? 3 : 0;
            PartnerArt.row(g, PartnerArt.TAB, x, y, width, height, state, 4);
            if (!icon.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(x + 3, y + 3, 0);
                g.pose().scale(0.875F, 0.875F, 1);
                g.renderFakeItem(icon, 0, 0);
                g.pose().popPose();
            }
            if (locked) {
                g.pose().pushPose();
                g.pose().translate(x + 50, y + 4, 0);
                g.pose().scale(0.75F, 0.75F, 1);
                DragonPanel.lock(g, 0, 0);
                g.pose().popPose();
            }
            Font font = Minecraft.getInstance().font;
            DragonPanel.centered(g, font, caption(), x + (locked ? 34 : 40), y + 6,
                    locked ? 32 : 42, selected ? PartnerArt.JADE : state == 3 ? 0x424755 : PartnerArt.INK);
        }
    }
}
