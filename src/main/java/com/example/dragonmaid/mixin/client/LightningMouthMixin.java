package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.ClientMouthEffects;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.client.particle.LightningBoltData;
import com.github.alexthe666.iceandfire.client.render.entity.RenderLightningDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(RenderLightningDragon.class)
public abstract class LightningMouthMixin {
    @Unique private static final LightningBoltData.BoltRenderInfo dragonmaid$DISTANT_BOLT =
            new LightningBoltData.BoltRenderInfo(.5F, .25F, .06F, .10F,
                    new Vector4f(.7F, .45F, .89F, .8F), .8F);
    @Unique private static final LightningBoltData.SpawnFunction dragonmaid$DISTANT_SPAWN =
            LightningBoltData.SpawnFunction.delay(1);

    // IAF's EntityDragonBase overload is named render even in the production JAR;
    // only its synthetic vanilla Entity/Mob bridges are mapped to m_7392_.
    @Redirect(method = "render(Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            remap = false, at = @At(value = "INVOKE", target = "Lcom/github/alexthe666/iceandfire/entity/EntityLightningDragon;hasLightningTarget()Z"))
    private boolean dragonmaid$showWorldLightning(EntityLightningDragon dragon) {
        return dragon.hasLightningTarget() && !ClientMouthEffects.isGuiPreview();
    }

    @Redirect(method = "render(Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            remap = false, at = @At(value = "INVOKE", target = "Lcom/github/alexthe666/iceandfire/entity/EntityLightningDragon;getHeadPosition()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 dragonmaid$mouthOrigin(EntityLightningDragon dragon) {
        return ClientMouthEffects.lightningStart(dragon);
    }

    @Redirect(method = "render(Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            remap = false, at = @At(value = "NEW", target = "(Lcom/github/alexthe666/iceandfire/client/particle/LightningBoltData$BoltRenderInfo;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;I)Lcom/github/alexthe666/iceandfire/client/particle/LightningBoltData;"))
    private LightningBoltData dragonmaid$boltDetail(LightningBoltData.BoltRenderInfo style, Vec3 from, Vec3 to, int segments,
            EntityDragonBase dragon, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (dragonmaid$distantBolt(dragon, from, to))
            return new LightningBoltData(dragonmaid$DISTANT_BOLT, from, to, Math.min(segments, 9));
        return new LightningBoltData(style, from, to, segments);
    }

    @Redirect(method = "render(Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            remap = false, at = @At(value = "INVOKE", target = "Lcom/github/alexthe666/iceandfire/client/particle/LightningBoltData;spawn(Lcom/github/alexthe666/iceandfire/client/particle/LightningBoltData$SpawnFunction;)Lcom/github/alexthe666/iceandfire/client/particle/LightningBoltData;"))
    private LightningBoltData dragonmaid$boltDensity(LightningBoltData bolt, LightningBoltData.SpawnFunction spawn,
            EntityDragonBase dragon, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        var lightning = (EntityLightningDragon) dragon;
        var end = new Vec3(lightning.getLightningTargetX(), lightning.getLightningTargetY(), lightning.getLightningTargetZ());
        return bolt.spawn(dragonmaid$distantBolt(dragon, dragon.getEyePosition(), end) ? dragonmaid$DISTANT_SPAWN : spawn);
    }

    @Unique
    private static boolean dragonmaid$distantBolt(EntityDragonBase dragon, Vec3 from, Vec3 to) {
        if (!DragonForms.isHumanoid(dragon)) return false;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 segment = to.subtract(from);
        double length = segment.lengthSqr();
        double along = length < 1.0E-6 ? 0 : net.minecraft.util.Mth.clamp(camera.subtract(from).dot(segment) / length, 0, 1);
        return camera.distanceToSqr(from.add(segment.scale(along))) > 24 * 24;
    }
}
