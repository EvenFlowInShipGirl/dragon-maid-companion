package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.item.BoneSealAnvil;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.world.entity.player.Abilities;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(AnvilScreen.class)
abstract class BoneSealAnvilScreenMixin {
    @Redirect(method = "renderLabels", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/entity/player/Abilities;instabuild:Z"))
    private boolean dragonmaid$showBoneSealCapInCreative(Abilities abilities) {
        var menu = ((AnvilScreen)(Object)this).getMenu();
        return abilities.instabuild && !BoneSealAnvil.capped(menu.getSlot(0).getItem(), menu.getSlot(1).getItem());
    }
}
