package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.movement.MiniaturePerch;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonPart;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(GameRenderer.class)
abstract class PerchedDragonPickMixin {
    @Shadow @Final private Minecraft minecraft;

    @ModifyArg(method = "pick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;"), index = 4)
    private Predicate<Entity> dragonmaid$ignoreCarriedDragons(Predicate<Entity> eligible) {
        Player player = minecraft.player;
        if (player == null || minecraft.getCameraEntity() != player || !player.isVehicle()) return eligible;
        return entity -> eligible.test(entity) && !dragonmaid$isCarriedDragonOrPart(player, entity);
    }

    @Unique
    private static boolean dragonmaid$isCarriedDragonOrPart(Player player, Entity entity) {
        if (entity instanceof EntityDragonBase dragon) return MiniaturePerch.isCarriedBy(player, dragon);
        if (entity instanceof EntityDragonPart part) {
            // Match the synchronized parent UUID against the local riders without a world search.
            var parentId = part.getParentId();
            if (parentId == null) return false;
            for (Entity passenger : player.getPassengers()) {
                if (passenger instanceof EntityDragonBase dragon && parentId.equals(dragon.getUUID())
                        && MiniaturePerch.isCarriedBy(player, dragon)) return true;
            }
        }
        return false;
    }
}
