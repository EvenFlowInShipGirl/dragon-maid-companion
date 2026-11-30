package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.client.MountedDragonInventoryInput;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.util.ICustomMoveController;
import com.github.alexthe666.iceandfire.event.ClientEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ClientEvents.class, remap = false)
public abstract class HumanoidMountClientMixin {
    @Inject(method = "shouldCancelRender", at = @At("HEAD"), cancellable = true)
    private static void dragonmaid$drawGroundRider(LivingEntity rider, CallbackInfoReturnable<Boolean> cir) {
        if (!DragonForms.isHumanoid(rider.getVehicle())) return;
        var minecraft = Minecraft.getInstance();
        cir.setReturnValue(rider == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson());
    }

    @Inject(method = "onCameraSetup", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$keepGroundMountCamera(ViewportEvent.ComputeCameraAngles event, CallbackInfo ci) {
        Player player = Minecraft.getInstance().player;
        if (player != null && player.getVehicle() instanceof EntityDragonBase dragon && DragonForms.isHumanoid(dragon)) {
            ci.cancel();
        }
    }

    @Inject(method = "onEntityMount", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$keepSelectedPerspective(EntityMountEvent event, CallbackInfo ci) {
        if (event.getEntityBeingMounted() instanceof EntityDragonBase dragon && DragonForms.isHumanoid(dragon)) {
            ci.cancel();
        }
    }

    @Redirect(method = "onLivingUpdate", at = @At(value = "INVOKE", ordinal = 0, remap = true,
            target = "Lnet/minecraft/world/entity/player/Player;getVehicle()Lnet/minecraft/world/entity/Entity;"))
    private Entity dragonmaid$skipDragonFlightControls(Player player) {
        Entity mount = player.getVehicle();
        return mount instanceof EntityDragonBase dragon && DragonForms.isHumanoid(dragon) ? null : mount;
    }

    @Redirect(method = "onLivingUpdate", at = @At(value = "INVOKE", ordinal = 1, remap = false,
            target = "Lcom/github/alexthe666/iceandfire/entity/util/ICustomMoveController;dismount(Z)V"))
    private void dragonmaid$reserveRidingSneakForInventory(ICustomMoveController controller, boolean dismount) {
        controller.dismount(MountedDragonInventoryInput.nativeDismount(controller, dismount));
    }
}
