package com.example.dragonmaid.compat;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

public final class MiracleRoadSouls {
    private MiracleRoadSouls() {}

    public static Entity recipient(DamageSource source) {
        Entity attacker = source.getEntity();
        if (attacker instanceof EntityDragonBase dragon && dragon.isTame()
                && dragon.getOwner() instanceof ServerPlayer owner
                && owner.level() == dragon.level() && !owner.isSpectator()) {
            return owner;
        }
        return attacker;
    }
}
