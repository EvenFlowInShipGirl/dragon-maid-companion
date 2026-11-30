package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.DragonCombatAccessories;
import com.example.dragonmaid.combat.NativeTailReach;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafDragonAttacks;
import com.github.alexthe666.iceandfire.entity.ai.DragonAIAttackMelee;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adjust the existing IAF melee goal for dragon-form combat accessories. */
@Mixin(value = DragonAIAttackMelee.class, remap = false)
public abstract class DragonFrostyTailGoalMixin {
    @Shadow protected EntityDragonBase dragon;

    @Inject(method = "getAttackReachSqr", at = @At("RETURN"), cancellable = true)
    private void dragonmaid$nativeMeleeStartReach(LivingEntity target, CallbackInfoReturnable<Double> cir) {
        if (DragonForms.isHumanoid(dragon)) return;
        double multiplier = switch (dragon.groundAttack) {
            case TAIL_WHIP -> NativeTailReach.enhanced(dragon) ? NativeTailReach.MULTIPLIER : 1.0;
            case BITE -> DragonCombatAccessories.clawRadius(dragon, 1.0);
            default -> 1.0;
        };
        if (multiplier == 1.0) return;
        double original = cir.getReturnValue();
        double strikeRadius = NativeTailReach.baseStrikeRadius(dragon) * multiplier;
        // Do not reduce vanilla reach or start the added range beyond the strike radius.
        double extended = Math.min(original * multiplier * multiplier,
                Math.max(original, strikeRadius * strikeRadius));
        cir.setReturnValue(extended);
    }

    @ModifyConstant(method = "tick", constant = @Constant(intValue = 20), remap = true)
    private int dragonmaid$wildAttackInterval(int ticks) {
        return !DragonForms.isHumanoid(dragon) && DragonCombatAccessories.wild(dragon) ? 17 : ticks;
    }

}
