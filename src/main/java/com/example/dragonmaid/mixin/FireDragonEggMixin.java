package com.example.dragonmaid.mixin;

import com.example.dragonmaid.egg.FireEggHatching;
import com.github.alexthe666.iceandfire.entity.DragonType;
import com.github.alexthe666.iceandfire.entity.EntityDragonEgg;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EntityDragonEgg.class)
abstract class FireDragonEggMixin {
    // Fire and lightning share this method. Only the hatchling, never the lightning bolt.
    @ModifyArg(method = "updateEggCondition", remap = false, index = 0, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private net.minecraft.world.entity.Entity dragonmaid$hatchAppearance(net.minecraft.world.entity.Entity entity) {
        if (entity instanceof com.github.alexthe666.iceandfire.entity.EntityDragonBase dragon)
            com.example.dragonmaid.appearance.Appearance.hatch(dragon);
        return entity;
    }

    // Exists only between clearing the hatch block and the immediately following setGender call.
    // Not NBT, synced data, an incubation-history cache, or a per-tick gender calculation.
    @Unique private FireEggHatching.ExpectedSex dragonmaid$hatchingSex;

    @Redirect(method = "updateEggCondition", remap = false, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;isBurning(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Z",
            remap = false))
    private boolean dragonmaid$useIncubationBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return FireEggHatching.isHeated((EntityDragonEgg) (Object) this, state, level, pos);
    }

    // beta-5 call 0 creates egg-in-ice; call 1 clears the hatch block for all species.
    @ModifyArg(method = "updateEggCondition", remap = false, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z",
            ordinal = 1, remap = true), index = 0)
    private BlockPos dragonmaid$clearIncubationBlock(BlockPos pos) {
        EntityDragonEgg egg = (EntityDragonEgg) (Object) this;
        if (egg.getEggType().dragonType != DragonType.FIRE) return pos;
        var level = egg.level();
        var flame = FireEggHatching.incubationPos(egg, level.getBlockState(pos), pos);
        dragonmaid$hatchingSex = FireEggHatching.expected(level.dimension(), level.getBlockState(flame).is(Blocks.SOUL_FIRE));
        return flame;
    }

    @ModifyArg(method = "updateEggCondition", remap = false, at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;setGender(Z)V", remap = false), index = 0)
    private boolean dragonmaid$hatchingGender(boolean vanillaRandom) {
        var expected = dragonmaid$hatchingSex;
        dragonmaid$hatchingSex = null;
        if (expected == FireEggHatching.ExpectedSex.MALE) return true;
        if (expected == FireEggHatching.ExpectedSex.FEMALE) return false;
        return vanillaRandom;
    }
}
