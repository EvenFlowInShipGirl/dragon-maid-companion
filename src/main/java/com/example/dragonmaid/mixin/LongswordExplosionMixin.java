package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.BladeCombat;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Explosion.class)
public abstract class LongswordExplosionMixin {
    @Redirect(method = "explode", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean dragonmaid$guardFromBlastCenter(Entity entity, DamageSource source, float amount) {
        Vec3 center = ((Explosion) (Object) this).getPosition();
        return BladeCombat.hurtFromExplosion(entity, source, amount, center);
    }
}
