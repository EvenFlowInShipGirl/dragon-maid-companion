package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.DragonPanel;
import com.example.dragonmaid.client.PartnerArt;
import com.example.dragonmaid.menu.DragonDetailsMenu;
import com.github.alexthe666.iceandfire.CommonProxy;
import com.github.alexthe666.iceandfire.client.gui.GuiDragon;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.inventory.ContainerDragon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiDragon.class)
public abstract class DragonDetailsScreenMixin extends AbstractContainerScreen<ContainerDragon> {
    protected DragonDetailsScreenMixin(ContainerDragon menu, Inventory inventory, Component title) { super(menu, inventory, title); }

    @Redirect(method = "renderBg", at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/CommonProxy;getReferencedMob()Lnet/minecraft/world/entity/Entity;",
            remap = false))
    private Entity dragonmaid$clientDragonForPreview(CommonProxy proxy) {
        Entity reference = proxy.getReferencedMob();
        var level = Minecraft.getInstance().level;
        if (!(reference instanceof EntityDragonBase) || level == null) return null;

        // In an integrated game the shared proxy may refer to the server-side
        // dragon, which has no client animation buffers. Resolve the same dragon
        // in the current client world; a stale ID alone must never select another.
        Entity client = level.getEntity(reference.getId());
        return client instanceof EntityDragonBase && !client.isRemoved()
                && client.getUUID().equals(reference.getUUID()) ? client : null;
    }

    @Inject(method = "renderBg", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIII)V"))
    private void dragonmaid$frame(GuiGraphics graphics, float partial, int mouseX, int mouseY, CallbackInfo ci) {
        if ((Object) menu instanceof DragonDetailsMenu details) {
            PartnerArt.details(graphics, leftPos, topPos, menu, details);
        }
    }

    @Inject(method = "renderBg", at = @At("TAIL"))
    private void dragonmaid$drawAccessorySlots(GuiGraphics graphics, float partial, int mouseX, int mouseY, CallbackInfo ci) {
        if (!((Object) menu instanceof DragonDetailsMenu)) return;
        // These slot backgrounds use only GUI fills; submit them together
        // after IAF's background and before the container draws the item icons.
        graphics.drawManaged(() -> {
            for (int index = DragonDetailsMenu.ACCESSORY_START; index < DragonDetailsMenu.ACCESSORY_END; index++) {
                var slot = menu.getSlot(index);
                int x = leftPos + slot.x, y = topPos + slot.y;
                if (slot.isActive()) DragonPanel.accessorySlot(graphics, x, y, !slot.hasItem());
                else DragonPanel.lockedSlot(graphics, x, y);
            }
        });
    }
}
