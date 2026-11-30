package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.egg.FireEggHatching;
import com.github.alexthe666.iceandfire.client.model.ModelDragonEgg;
import com.github.alexthe666.iceandfire.entity.EntityDragonEgg;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ModelDragonEgg.class)
abstract class FireEggModelMixin {
    // IAF's LivingEntity overload keeps this name in the production JAR.
    @Redirect(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", remap = false, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;isBurning(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Z",
            remap = false))
    private boolean dragonmaid$shakeInIncubationFire(BlockState state, BlockGetter level, BlockPos pos,
            LivingEntity entity, float limbSwing, float limbSwingAmount, float age, float yaw, float pitch) {
        return entity instanceof EntityDragonEgg egg ? FireEggHatching.isHeated(egg, state, level, pos)
                : state.isBurning(level, pos);
    }
}
