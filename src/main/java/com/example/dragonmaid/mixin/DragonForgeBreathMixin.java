package com.example.dragonmaid.mixin;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.combat.DragonCombatAccessories;
import com.example.dragonmaid.combat.CombatLists;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.example.dragonmaid.combat.NativeBreathAccessories;
import com.example.dragonmaid.compat.ForgeCooperation;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafDragonDestructionManager;
import com.github.alexthe666.iceandfire.entity.tile.TileEntityDragonforgeInput;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Capture the real dragon responsible for an actual native breath/input collision. */
@Mixin(value = IafDragonDestructionManager.class, remap = false)
public abstract class DragonForgeBreathMixin {
    // IAF applies fire/freeze/knockback even when hurt() returned false.
    @Inject(method = "applyDragonEffect", at = @At("HEAD"), cancellable = true, remap = false)
    private static void dragonmaid$skipEffect(LivingEntity target, EntityDragonBase dragon, int duration, CallbackInfo ci) {
        if (CombatLists.protectedFrom(dragon, target)) ci.cancel();
    }
    @Redirect(method = "lambda$destroyAreaBreath$0", remap = false,
            at = @At(value = "INVOKE", target = "Lcom/github/alexthe666/iceandfire/entity/tile/TileEntityDragonforgeInput;onHitWithFlame()V", remap = false))
    private static void dragonmaid$youngForgeHit(TileEntityDragonforgeInput input, Level level,
            boolean canBreakBlocks, EntityDragonBase dragon, BlockPos pos) {
        ForgeCooperation.fuelNative(input, dragon);
    }

    @Redirect(method = "lambda$destroyAreaBreath$1", remap = false,
            at = @At(value = "INVOKE", target = "Lcom/github/alexthe666/iceandfire/entity/tile/TileEntityDragonforgeInput;onHitWithFlame()V", remap = false))
    private static void dragonmaid$adultForgeHit(TileEntityDragonforgeInput input, Level level,
            boolean canBreakBlocks, BlockPos center, float radiusSquared, EntityDragonBase dragon, BlockPos pos) {
        ForgeCooperation.fuelNative(input, dragon);
    }

    // The Toxic Flame Heart's poison applies to the continuous breath hit.
    @Redirect(method = "lambda$destroyAreaBreath$2", remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true))
    private static boolean dragonmaid$nativeBreathPoison(LivingEntity victim, DamageSource source, float amount,
            EntityDragonBase dragon, DamageSource capturedSource, float capturedDamage, int duration, LivingEntity capturedTarget) {
        if (CombatLists.protectedFrom(dragon, victim)) return false;
        boolean hit = victim.hurt(source, amount * DragonAccessories.breathDamageMultiplier(dragon));
        if (hit && DragonCombatAccessories.fireFang(dragon)) DragonCombatAccessories.poison(victim, dragon);
        return hit;
    }

    @Redirect(method = "lambda$destroyAreaCharge$5", remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = true))
    private static boolean dragonmaid$nativeChargeBlast(LivingEntity victim, DamageSource source, float amount,
            EntityDragonBase dragon, DamageSource capturedSource, float capturedDamage, int duration, LivingEntity capturedTarget) {
        return !CombatLists.protectedFrom(dragon, victim)
                && victim.hurt(source, amount * NativeBreathAccessories.blastMultiplier(dragon));
    }
}
