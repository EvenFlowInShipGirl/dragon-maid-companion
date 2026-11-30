package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.ClientMouthEffects;
import com.example.dragonmaid.client.HumanoidWallOcclusion;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public abstract class HumanoidDragonCullingMixin {
    @Inject(method = "shouldRender", at = @At("RETURN"), cancellable = true)
    private void dragonmaid$cullHumanoid(Entity entity, Frustum frustum, double x, double y, double z,
            CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValue() || !(entity instanceof EntityDragonBase dragon)
                || !DragonForms.isHumanoid(dragon) || dragon.isVehicle() || dragon.isPassenger()
                || dragon.isLeashed() || ClientMouthEffects.isGuiPreview()) return;

        // The native giant dragon opts out of frustum culling. Pad the human box
        // for fully extended wings, tail, weapons and animation translation.
        double padding = DragonForms.modelScale(dragon) * 2.5;
        var bounds = dragon.getBoundingBox().inflate(padding);
        if (frustum.isVisible(bounds)) {
            if ((DragonForms.isSeated(dragon) || dragon.isSleeping())
                    && dragon.getDeltaMovement().horizontalDistanceSqr() < .0025
                    && DragonForms.state(dragon).dragonmaid$getAction() == 0
                    && !dragon.isCustomNameVisible() && !Minecraft.getInstance().shouldEntityAppearGlowing(dragon)
                    && !(dragon instanceof EntityLightningDragon lightning && lightning.hasLightningTarget())
                    && HumanoidWallOcclusion.hidden(bounds, x, y, z)) callback.setReturnValue(false);
            return;
        }
        if (dragon instanceof EntityLightningDragon lightning && lightning.hasLightningTarget()) {
            var end = new Vec3(lightning.getLightningTargetX(), lightning.getLightningTargetY(), lightning.getLightningTargetZ());
            if (frustum.isVisible(new AABB(dragon.getEyePosition(), end).inflate(2))) return;
        }
        callback.setReturnValue(false);
    }
}
