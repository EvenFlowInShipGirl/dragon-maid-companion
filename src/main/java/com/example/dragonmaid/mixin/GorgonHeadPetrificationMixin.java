package com.example.dragonmaid.mixin;

import com.example.dragonmaid.petrification.DragonPetrification;
import com.github.alexthe666.iceandfire.entity.EntityStoneStatue;
import com.github.alexthe666.iceandfire.item.ItemGorgonHead;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The head normally removes its victim before saving it; retain the dragon until transfer succeeds. */
@Mixin(ItemGorgonHead.class)
public abstract class GorgonHeadPetrificationMixin {
    @Redirect(method = "releaseUsing", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V"))
    private void dragonmaid$deferDragonRemoval(Entity target, Entity.RemovalReason reason) {
        if (!DragonPetrification.protects(target)) target.remove(reason);
    }

    @Redirect(method = "releaseUsing", at = @At(value = "INVOKE", remap = false,
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityStoneStatue;buildStatueEntity(Lnet/minecraft/world/entity/LivingEntity;)Lcom/github/alexthe666/iceandfire/entity/EntityStoneStatue;"))
    private EntityStoneStatue dragonmaid$preserveDragonSnapshot(LivingEntity target) {
        return DragonPetrification.buildStatue(target);
    }

    @Redirect(method = "releaseUsing", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean dragonmaid$commitDragonStatue(Level level, Entity statue) {
        return DragonPetrification.addStatue(level, statue);
    }
}
