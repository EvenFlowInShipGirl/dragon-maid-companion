package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.GuardEscort;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.block.IafBlockRegistry;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.tile.TileEntityDragonforgeInput;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TileEntityDragonforgeInput.class, remap = false)
public abstract class DragonForgeInputMixin {
    /** Use the actual input line of sight for every candidate, instead of selecting only the first dragon. */
    @Inject(method = "lureDragons", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$lureAllVisibleDragons(CallbackInfo ci) {
        TileEntityDragonforgeInput input = (TileEntityDragonforgeInput) (Object) this;
        Level level = input.getLevel();
        if (level == null) { ci.cancel(); return; }
        BlockPos pos = input.getBlockPos();
        var block = level.getBlockState(pos).getBlock();
        int type = block == IafBlockRegistry.DRAGONFORGE_FIRE_INPUT.get() ? 0
                : block == IafBlockRegistry.DRAGONFORGE_ICE_INPUT.get() ? 1
                : block == IafBlockRegistry.DRAGONFORGE_LIGHTNING_INPUT.get() ? 2 : -1;
        Vec3 target = Vec3.atCenterOf(pos);
        AABB search = new AABB(pos).inflate(50);
        for (EntityDragonBase dragon : level.getEntitiesOfClass(EntityDragonBase.class, search)) {
            if (DragonForms.isHumanoid(dragon)) continue;
            boolean boundHere = pos.equals(dragon.burningTarget);
            boolean eligible = type >= 0 && dragon.dragonType.getIntFromType() == type
                    && dragon.isAlive()
                    && !dragon.isModelDead() && !dragon.isSleeping() && !dragon.isBaby()
                    && !DragonForms.state(dragon).dragonmaid$isReturningToRest()
                    && dragon.distanceToSqr(target) < 115.0 * dragon.getDragonStage();
            // This IAF version's isChained() returns true for an empty chain list.
            if (eligible && !dragon.isTame()) eligible = GuardEscort.hasChain(dragon);
            if (eligible) {
                var hit = level.clip(new ClipContext(dragon.getEyePosition(), target,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, dragon));
                eligible = hit.getType() == HitResult.Type.MISS || pos.equals(hit.getBlockPos());
            }
            if (eligible && (dragon.burningTarget == null || boundHere)) {
                dragon.burningTarget = pos;
            } else if (!eligible && boundHere) {
                dragon.burningTarget = null;
                dragon.setBreathingFire(false);
            }
        }
        ci.cancel();
    }
}
