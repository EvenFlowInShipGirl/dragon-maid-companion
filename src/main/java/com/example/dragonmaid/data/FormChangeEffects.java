package com.example.dragonmaid.data;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;

/** A finite cosmetic burst, sent only after an explicit successful form change. */
final class FormChangeEffects {
    private FormChangeEffects() {}

    static void emit(EntityDragonBase dragon) {
        if (!(dragon.level() instanceof ServerLevel level)) return;
        boolean fire = dragon instanceof EntityFireDragon, ice = dragon instanceof EntityIceDragon;
        // Bound the cloud for large dragons; counts stay fixed at every growth stage.
        double height = Mth.clamp(dragon.getBbHeight(), 1.2F, 4F);
        double radius = Mth.clamp(dragon.getBbWidth() * .45F, .45F, 1.8F);
        SimpleParticleType main = fire ? ParticleTypes.FLAME : ice ? ParticleTypes.SNOWFLAKE : ParticleTypes.ELECTRIC_SPARK;
        SimpleParticleType accent = fire ? ParticleTypes.LAVA : ParticleTypes.END_ROD;
        SimpleParticleType haze = fire ? ParticleTypes.SMOKE : ice ? ParticleTypes.CLOUD : ParticleTypes.ELECTRIC_SPARK;
        level.sendParticles(main, dragon.getX(), dragon.getY() + height * .5, dragon.getZ(),
                32, radius, height * .3, radius, .045);
        level.sendParticles(accent, dragon.getX(), dragon.getY() + height * .45, dragon.getZ(),
                10, radius * .75, height * .25, radius * .75, .025);
        level.sendParticles(haze, dragon.getX(), dragon.getY() + height * .4, dragon.getZ(),
                6, radius * .8, height * .2, radius * .8, .015);
    }
}
