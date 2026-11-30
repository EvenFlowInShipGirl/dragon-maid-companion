package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.BladeMotion;
import com.example.dragonmaid.combat.LongswordParry;
import com.example.dragonmaid.combat.SpecialWeapons;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.mixin.client.ClientPredictionAccessor;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class LongswordParryOverlay {
    private static final int CLOSE_DISPLAY_TICKS = 10;
    private static final int BAR_GAP = 11;
    private static final int BAR_HEIGHT = 15;
    private static final int SUCCESS_COLOR = 0xffa037;
    private static final LongswordParryFeedback PLAYER_FEEDBACK = new LongswordParryFeedback();
    private static LocalPlayer feedbackOwner;

    private LongswordParryOverlay() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beginUse(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof LocalPlayer player) || player != Minecraft.getInstance().player
                || event.getDuration() <= 0 || !SpecialWeapons.isLongsword(event.getItem())) return;
        selectPlayer(player);
        var prediction = ((ClientPredictionAccessor) (ClientLevel) player.level()).dragonmaid$predictionHandler();
        PLAYER_FEEDBACK.start(prediction.isPredicting() ? prediction.currentSequence() : -1);
        PlayerBladeAnimation.startLongswordGuard(player);
    }

    static boolean playerRiposte(LocalPlayer player, int useSequence) {
        selectPlayer(player);
        return PLAYER_FEEDBACK.succeed(useSequence, player.tickCount);
    }

    private static void selectPlayer(LocalPlayer player) {
        if (feedbackOwner == player) return;
        feedbackOwner = player;
        PLAYER_FEEDBACK.start(-1);
    }

    @SubscribeEvent
    public static void render(RenderGuiOverlayEvent.Post event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())) return;
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        selectPlayer(player);
        if (player == null || player.isSpectator() || !player.isAlive() || minecraft.screen != null
                || minecraft.getCameraEntity() != player || minecraft.options.hideGui) return;

        var gui = event.getGuiGraphics();
        float partialTick = event.getPartialTick();
        int age = playerGuardAge(player);
        if (age < 0 && player.getVehicle() instanceof EntityDragonBase dragon
                && HumanoidFlight.validRider(dragon, player)) {
            int action = DragonForms.state(dragon).dragonmaid$getAction();
            if (action == BladeMotion.LONG_RIPOSTE) {
                drawSuccess(gui, BladeMotion.age(dragon) + partialTick);
                return;
            }
            if (dragon.isUsingItem() && dragon.getUsedItemHand() == InteractionHand.MAIN_HAND
                    && SpecialWeapons.isLongsword(dragon.getUseItem())) {
                drawWindow(gui, dragon.getUseItem(), dragon.getTicksUsingItem(), partialTick);
                return;
            }
        }
        if (PLAYER_FEEDBACK.spent()) drawSuccess(gui, PLAYER_FEEDBACK.successAge(player.tickCount, partialTick));
        else if (age >= 0) drawWindow(gui, player.getUseItem(), age, partialTick);
    }

    private static void drawWindow(GuiGraphics gui, ItemStack blade, int age, float partialTick) {
        int window = LongswordParry.windowTicks(blade);
        int windup = LongswordParry.windupTicks();
        int activeTicks = age - windup;
        if (activeTicks >= window + CLOSE_DISPLAY_TICKS) return;

        float fill = LongswordParryFeedback.windowFill(age, partialTick, windup, window);
        int fade = activeTicks < 0 ? 120 : activeTicks < window ? 255
                : 220 - 16 * Math.min(CLOSE_DISPLAY_TICKS, activeTicks - window);
        int border = fade << 24 | (fill > 0 ? 0x517582 : 0x95a2ab);
        draw(gui, Mth.ceil(BAR_HEIGHT * fill), border, activeTicks < 0 ? 0xff6d9ba6 : 0xffa6f8ff);
    }

    private static void drawSuccess(GuiGraphics gui, float age) {
        int alpha = LongswordParryFeedback.fadeAlpha(age);
        if (alpha > 0) draw(gui, BAR_HEIGHT, alpha << 24 | SUCCESS_COLOR, alpha << 24 | SUCCESS_COLOR);
    }

    private static int playerGuardAge(LocalPlayer player) {
        return player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND
                && SpecialWeapons.isLongsword(player.getUseItem()) ? player.getTicksUsingItem() : -1;
    }

    private static void draw(GuiGraphics gui, int filled, int border, int color) {
        int x = gui.guiWidth() / 2;
        int y = gui.guiHeight() / 2;
        int top = y - BAR_HEIGHT / 2;
        int bottom = top + BAR_HEIGHT;
        for (int side = -1; side <= 1; side += 2) {
            int center = x + side * BAR_GAP;
            gui.fill(center - 2, top - 1, center + 3, bottom + 1, border);
            gui.fill(center - 1, top, center + 2, bottom, (border & 0xff000000) | 0x172129);
            if (filled > 0) gui.fill(center - 1, bottom - filled, center + 2, bottom, color);
        }
    }
}
