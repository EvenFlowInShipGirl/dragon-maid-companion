package com.example.dragonmaid.mixin;

import com.example.dragonmaid.data.HumanoidGroundMount;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PlayerList.class)
public abstract class DragonMountRelogMixin {
    @Redirect(method = "placeNewPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;startRiding(Lnet/minecraft/world/entity/Entity;Z)Z"),
            require = 2)
    private boolean dragonmaid$restoreRider(ServerPlayer player, Entity vehicle, boolean force) {
        return HumanoidGroundMount.restoreRider(player, vehicle, force);
    }

    @Redirect(method = "placeNewPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;discard()V"), require = 2)
    private void dragonmaid$keepOwnedDragonIfSeatUnavailable(Entity vehicle) {
        // The entity already passed addWithUUID. A stale seat or another mod can still reject reattachment.
        if (!(vehicle instanceof EntityDragonBase dragon) || !dragon.isTame() || dragon.getOwnerUUID() == null)
            vehicle.discard();
    }
}
