package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.menu.DragonDetailsMenu;
import net.minecraft.client.gui.GuiGraphics;
import com.example.dragonmaid.network.AccessoryMenuAction;
import com.example.dragonmaid.network.DragonNetwork;
import com.github.alexthe666.iceandfire.IceAndFire;
import com.github.alexthe666.iceandfire.client.gui.GuiDragon;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    @SubscribeEvent public static void motion(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.END) {
            var minecraft = Minecraft.getInstance();
            HumanoidMotion.endTick(minecraft.level);
            ClientBreathAnimations.tick();
            ClientTailSweepAnimations.tick();
            ServiceDragonArmorTextures.tick();
            // Screen controls change with client ticks, not with every rendered frame.
            // Client ticks continue while the integrated server is paused.
            if (minecraft.screen instanceof GuiDragon screen) {
                for (var child : screen.children()) if (child instanceof DragonButton button) button.update();
            }
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearWorldState();
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clearWorldState();
    }

    private static void clearWorldState() {
        var minecraft = Minecraft.getInstance();
        if (!minecraft.isSameThread()) {
            minecraft.execute(ClientEvents::clearWorldState);
            return;
        }
        ClientTailSweepAnimations.clear();
        ClientRegistration.clearWorldState();
        ServiceDragonArmorTextures.clearCache();
    }

    @SubscribeEvent public static void renderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            ServiceDragonArmorTextures.beginFrame();
            HumanoidStatueMaterials.beginFrame();
        } else {
            ServiceDragonArmorTextures.endFrame();
            HumanoidStatueMaterials.endFrame();
        }
    }
    /** IAF's client ContainerDragon has no dragon; use its proxy only as a client hint.
     * The server independently validates its real menu, entity ID and UUID. */
    private static EntityDragonBase referencedClientDragon(GuiDragon screen) {
        var level = Minecraft.getInstance().level;
        if (level == null || !(IceAndFire.PROXY.getReferencedMob() instanceof EntityDragonBase reference)) return null;
        var entity = level.getEntity(reference.getId());
        return entity instanceof EntityDragonBase dragon && dragon.getUUID().equals(reference.getUUID()) ? dragon : null;
    }

    @SubscribeEvent public static void screen(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof GuiDragon screen)) return;
        int left = (screen.width - 176) / 2;
        int top = (screen.height - 214) / 2;
        int tabsX = DragonScreenTabs.x(left, 176);
        event.addListener(DragonScreenTabs.currentPage(tabsX, top + DragonScreenTabs.DETAILS, "button.dragonmaid.equipment"));
        event.addListener(new DragonButton(screen, tabsX, top + DragonScreenTabs.KNOWLEDGE, DragonPage.KNOWLEDGE));
        event.addListener(new DragonButton(screen, tabsX, top + DragonScreenTabs.EQUIPMENT, DragonPage.ACCESSORIES));
        event.addListener(new DragonButton(screen, tabsX, top + DragonScreenTabs.RELATIONSHIP, DragonPage.RELATIONSHIP));
        event.addListener(new DragonButton(screen, tabsX, top + DragonScreenTabs.TRANSFORM, DragonPage.TRANSFORM));
        event.addListener(DragonScreenTabs.battle(tabsX, top + DragonScreenTabs.BATTLE, () -> referencedClientDragon(screen)));
    }

    @SubscribeEvent
    public static void hideCombatSettingsParent(ScreenEvent.Render.Pre event) {
        if (Minecraft.getInstance().screen instanceof CombatSettingsScreen battle && battle.parent == event.getScreen()) {
            event.setCanceled(true);
        }
    }

    /** Called at the tail of the original GuiDragon background, before native slot items. */
    public static void renderDetailsSlots(GuiGraphics graphics, GuiDragon screen, int left, int top) {
        if (!((Object) screen.getMenu() instanceof DragonDetailsMenu details)) return;
        for (int slot = 0; slot < com.example.dragonmaid.accessory.DragonAccessories.MAX_SLOTS; slot++) {
            int x = left + DragonDetailsMenu.accessoryX(slot), y = top + DragonDetailsMenu.accessoryY(slot);
            if (slot < details.dragonmaid$unlockedSlots()) DragonPanel.slot(graphics, x, y);
            else DragonPanel.lockedSlot(graphics, x, y);
        }
    }
    @SubscribeEvent public static void detailsTooltip(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof GuiDragon screen)
                || !((Object) screen.getMenu() instanceof DragonDetailsMenu details)) return;
        int left = (screen.width - 176) / 2, top = (screen.height - 214) / 2;
        for (int slot = details.dragonmaid$unlockedSlots(); slot < com.example.dragonmaid.accessory.DragonAccessories.MAX_SLOTS; slot++) {
            if (DragonPanel.hovering(event.getMouseX(), event.getMouseY(),
                    left + DragonDetailsMenu.accessoryX(slot), top + DragonDetailsMenu.accessoryY(slot)))
                event.getGuiGraphics().renderTooltip(Minecraft.getInstance().font,
                        Component.translatable("label.dragonmaid.accessory_locked"), event.getMouseX(), event.getMouseY());
        }
    }

    @SubscribeEvent public static void render(RenderLivingEvent.Pre<?, ?> event) {
        if (!(event.getEntity() instanceof EntityDragonBase dragon) || !DragonForms.isHumanoid(dragon)
                || event.getRenderer() instanceof HumanoidDragonRenderer || ClientRegistration.dragonRenderers.isEmpty()) return;
        // Replace only the living model. RenderLightningDragon still renders its native
        // lightning beam after this canceled super.render call returns.
        event.setCanceled(true);
        ((com.example.dragonmaid.mixin.client.RendererAccessor) event.getRenderer()).dragonmaid$setShadowRadius(0.4F);
        int stage = FemaleDragonAssets.stageIndex(com.example.dragonmaid.accessory.MiniatureForm.humanoidModelStage(dragon));
        var renderer = ClientRegistration.dragonRenderers.get(FemaleDragonAssets.of(dragon))[stage];
        renderer
                .render(dragon, dragon.getYRot(), event.getPartialTick(),
                event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
    }

    private enum DragonPage { KNOWLEDGE, ACCESSORIES, RELATIONSHIP, TRANSFORM }

    private static final class DragonButton extends DragonScreenTabs.PageButton {
        private final GuiDragon screen;
        private final DragonPage target;
        private DragonButton(GuiDragon screen, int x, int y, DragonPage target) {
            super(x, y, Component.empty(), button -> {
                EntityDragonBase dragon = referencedClientDragon(screen);
                if (dragon != null) {
                    if (target == DragonPage.ACCESSORIES || target == DragonPage.RELATIONSHIP) {
                        DragonNetwork.CHANNEL.sendToServer(new AccessoryMenuAction(screen.getMenu().containerId,
                                dragon.getId(), dragon.getUUID(), target == DragonPage.RELATIONSHIP));
                    } else {
                        DragonNetwork.CHANNEL.sendToServer(new DragonNetwork.Action(screen.getMenu().containerId,
                                dragon.getId(), dragon.getUUID(), target == DragonPage.KNOWLEDGE));
                    }
                }
            });
            this.screen = screen;
            this.target = target;
            icon(switch (target) {
                case KNOWLEDGE -> com.example.dragonmaid.item.ModItems.DRAGON_MAID_GUIDE.get();
                case ACCESSORIES -> com.github.alexthe666.iceandfire.item.IafItemRegistry.DRAGONARMOR_IRON_2.get();
                case RELATIONSHIP -> com.github.alexthe666.iceandfire.item.IafItemRegistry.DRAGON_MEAL.get();
                case TRANSFORM -> com.github.alexthe666.iceandfire.item.IafItemRegistry.DRAGON_HORN.get();
            });
            update();
        }
        private void update() {
            EntityDragonBase dragon = referencedClientDragon(screen);
            String fixedLabel = switch (target) {
                case ACCESSORIES -> "button.dragonmaid.accessories";
                case KNOWLEDGE -> "button.dragonmaid.knowledge";
                case RELATIONSHIP -> "menu.dragonmaid.relationship";
                case TRANSFORM -> null;
            };
            if (dragon == null || Minecraft.getInstance().player == null) {
                active = false;
                setMessage(Component.translatable(fixedLabel == null ? "button.dragonmaid.to_human" : fixedLabel));
                setTooltip(Tooltip.create(Component.translatable("message.dragonmaid.wait_for_dragon")));
                return;
            }
            boolean human = DragonForms.isHumanoid(dragon);
            setMessage(Component.translatable(fixedLabel != null ? fixedLabel
                    : human ? "button.dragonmaid.to_dragon" : "button.dragonmaid.to_human"));
            boolean canManage = target == DragonPage.ACCESSORIES
                    ? DragonAccessories.canManage(dragon, Minecraft.getInstance().player)
                    : DragonForms.canManage(dragon, Minecraft.getInstance().player);
            active = canManage
                    && (target != DragonPage.TRANSFORM || human || DragonForms.unlocked(dragon));
            setTooltip(!canManage ? Tooltip.create(Component.translatable("message.dragonmaid.cannot_manage"))
                    : target == DragonPage.TRANSFORM && !human && !DragonForms.unlocked(dragon)
                    ? Tooltip.create(Component.translatable("message.dragonmaid.locked")) : null);
        }
    }
}
