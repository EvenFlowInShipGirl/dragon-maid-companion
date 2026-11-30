package com.example.dragonmaid.mixin.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vazkii.patchouli.client.book.gui.GuiBook;
import vazkii.patchouli.client.book.gui.button.GuiButtonEntry;

/** Leave space for the icon and unread mark in this guide's entry list. */
@Pseudo
@Mixin(value = GuiButtonEntry.class, remap = false)
public abstract class PatchouliEntryTitleMixin {
    private static final ResourceLocation DRAGON_MAID_GUIDE = new ResourceLocation("dragonmaid", "dragon_maid_guide");
    private static final float MAX_ENTRY_WIDTH = 96.0F;

    @Shadow @Final private GuiBook parent;

    @Redirect(method = "renderWidget", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I",
            remap = true), require = 0, remap = true)
    private int dragonmaid$fitEntryTitle(GuiGraphics graphics, Font font, Component text,
                                         int x, int y, int color, boolean shadow) {
        int width = font.width(text);
        if (!DRAGON_MAID_GUIDE.equals(parent.book.id) || width <= MAX_ENTRY_WIDTH) {
            return graphics.drawString(font, text, x, y, color, shadow);
        }
        float scale = MAX_ENTRY_WIDTH / width;
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(x, y, 0);
            graphics.pose().scale(scale, scale, 1.0F);
            return graphics.drawString(font, text, 0, 0, color, shadow);
        } finally {
            graphics.pose().popPose();
        }
    }
}
