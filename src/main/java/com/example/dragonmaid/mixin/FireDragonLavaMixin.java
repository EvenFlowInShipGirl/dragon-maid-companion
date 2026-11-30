package com.example.dragonmaid.mixin;

import com.example.dragonmaid.combat.KnowledgeSupport;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.DragonType;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityFireDragon.class)
public abstract class FireDragonLavaMixin extends EntityDragonBase implements KnowledgeSupport.FireRiderAccess {
    // The fire dragon has no IAF-only data slots. Append here to preserve all existing indices.
    @Unique private static final EntityDataAccessor<Boolean> DRAGONMAID_FIRE_RIDER_PROTECTION =
            SynchedEntityData.defineId(EntityFireDragon.class, EntityDataSerializers.BOOLEAN);

    protected FireDragonLavaMixin(EntityType<?> type, Level level) {
        super(type, level, DragonType.FIRE, 0, 0, 0, 0, 0, 0);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DRAGONMAID_FIRE_RIDER_PROTECTION, false);
    }

    @Override public boolean dragonmaid$hasFireRiderProtection() {
        return entityData.get(DRAGONMAID_FIRE_RIDER_PROTECTION);
    }

    @Override public void dragonmaid$setFireRiderProtection(boolean learned) {
        entityData.set(DRAGONMAID_FIRE_RIDER_PROTECTION, learned);
    }

    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$riddenLavaTravel(Vec3 movement, CallbackInfo ci) {
        if (!HumanoidFlight.swimsInLava(this)) return;
        HumanoidFlight.of(this).travel(movement);
        ci.cancel();
    }
}
