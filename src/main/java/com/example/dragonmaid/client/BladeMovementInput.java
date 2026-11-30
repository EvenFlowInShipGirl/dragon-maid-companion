package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.SpecialWeapons;
import com.example.dragonmaid.item.BladeEnchantments;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class BladeMovementInput {
    private BladeMovementInput() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void move(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer player) || player.isPassenger()
                || !SpecialWeapons.isKatana(player.getMainHandItem())) return;
        boolean charging = charging(player);
        boolean windstepDraw = windstepDraw(player);
        boolean drawing = windstepDraw || !player.isUsingItem() && drawCoolingDown(player);
        if (!charging && !drawing) return;
        var input = event.getInput();
        float scale;
        if (charging) {
            // Undo vanilla's 0.2x use slowdown. The charge multiplier is applied after input normalization.
            scale = 5F;
        } else {
            scale = windstepDraw || player.isMovingSlowly() ? 1F
                    : Mth.clamp(0.3F + EnchantmentHelper.getSneakingSpeedBonus(player), 0, 1);
        }
        player.setSprinting(false);
        input.leftImpulse *= scale;
        input.forwardImpulse *= scale;
    }

    public static boolean charging(LocalPlayer player) {
        return !player.isPassenger() && player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND
                && SpecialWeapons.isKatana(player.getUseItem());
    }

    private static boolean drawCoolingDown(LocalPlayer player) {
        return player.getCooldowns().isOnCooldown(player.getMainHandItem().getItem());
    }

    public static boolean windstepDraw(LocalPlayer player) {
        return !player.isPassenger() && !player.isUsingItem() && SpecialWeapons.isKatana(player.getMainHandItem())
                && (drawCoolingDown(player) || PlayerBladeAnimation.isKatanaSwinging(player))
                && BladeEnchantments.hasWindstep(player.getMainHandItem());
    }
}
