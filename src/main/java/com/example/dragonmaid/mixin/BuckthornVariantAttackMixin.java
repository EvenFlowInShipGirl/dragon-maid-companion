package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.BuckthornLure;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin({EntityFireDragon.class, EntityIceDragon.class, EntityLightningDragon.class})
abstract class BuckthornVariantAttackMixin {
    // The species attack loop would otherwise replace the eating animation with its ordinary bite.
    @ModifyVariable(method = "aiStep", at = @At(value = "STORE", ordinal = 0), ordinal = 0)
    private LivingEntity dragonmaid$leaveRoomForBaitApproach(LivingEntity target) {
        return BuckthornLure.approachOverridesAttack((EntityDragonBase)(Object)this, target) ? null : target;
    }
}
