package com.example.dragonmaid.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vazkii.patchouli.client.book.gui.GuiBook;
import vazkii.patchouli.client.book.gui.GuiBookEntry;
import vazkii.patchouli.client.book.gui.GuiBookEntryList;
import vazkii.patchouli.common.book.Book;

/** Fit only our guide's page and category headings, without changing their text. */
@Pseudo
@Mixin(value = GuiBook.class, remap = false)
public abstract class PatchouliBookTitleMixin {
    private static final ResourceLocation DRAGON_MAID_GUIDE = new ResourceLocation("dragonmaid", "dragon_maid_guide");
    private static final float MAX_TITLE_WIDTH = 112.0F;

    @Shadow @Final public Book book;

    private boolean dragonmaid$isHeading(int x, int y) {
        if (!DRAGON_MAID_GUIDE.equals(book.id)) return false;
        Object screen = this;
        if (screen instanceof GuiBookEntry) {
            // Native page headings are centred at x=58; template headers translate
            // to their own centre and use x=0. Exclude the small debug ID at x=116.
            return (x == 58 && (y == 0 || y == -3 || y == -6)) || (x == 0 && y == 0);
        }
        return screen instanceof GuiBookEntryList && y == 18 && (x == 73 || x == 199);
    }

    @Inject(method = "drawCenteredStringNoShadow(Lnet/minecraft/client/gui/GuiGraphics;Ljava/lang/String;III)V",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void dragonmaid$fitString(GuiGraphics graphics, String text, int x, int y, int color, CallbackInfo ci) {
        Font font = Minecraft.getInstance().font;
        int width = font.width(text);
        if (!dragonmaid$isHeading(x, y) || width <= MAX_TITLE_WIDTH) return;
        float scale = MAX_TITLE_WIDTH / width;
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(x, y, 0);
            graphics.pose().scale(scale, scale, 1.0F);
            graphics.drawString(font, text, -width / 2, 0, color, false);
        } finally {
            graphics.pose().popPose();
        }
        ci.cancel();
    }

    @Inject(method = "drawCenteredStringNoShadow(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/util/FormattedCharSequence;III)V",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void dragonmaid$fitFormatted(GuiGraphics graphics, FormattedCharSequence text, int x, int y, int color, CallbackInfo ci) {
        Font font = Minecraft.getInstance().font;
        int width = font.width(text);
        if (!dragonmaid$isHeading(x, y) || width <= MAX_TITLE_WIDTH) return;
        float scale = MAX_TITLE_WIDTH / width;
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(x, y, 0);
            graphics.pose().scale(scale, scale, 1.0F);
            graphics.drawString(font, text, -width / 2, 0, color, false);
        } finally {
            graphics.pose().popPose();
        }
        ci.cancel();
    }
}
