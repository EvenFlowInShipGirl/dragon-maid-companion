package com.example.dragonmaid.combat;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.misc.IafSoundRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/** One server broadcast per actual shot/contact; no client-side echo or tick loop. */
final class MiniatureBreathSounds {
    private MiniatureBreathSounds() {}

    static void launch(EntityDragonBase dragon, Vec3 mouth) {
        if (!(dragon.level() instanceof ServerLevel level) || dragon.isSilent()) return;
        level.playSound(null, mouth.x, mouth.y, mouth.z,
                dragon instanceof EntityLightningDragon ? IafSoundRegistry.LIGHTNINGDRAGON_BREATH
                        : dragon instanceof EntityIceDragon ? IafSoundRegistry.ICEDRAGON_BREATH
                        : IafSoundRegistry.FIREDRAGON_BREATH,
                dragon.getSoundSource(), 1.5F, 1.2F);
        // Same launch accent as humanoid fire/ice shots in BreathAnimationSync.
        if (!(dragon instanceof EntityLightningDragon))
            level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.BLAZE_SHOOT,
                    dragon.getSoundSource(), 1.5F, 0.95F + dragon.getRandom().nextFloat() * 0.1F);
    }

    static void impact(EntityDragonBase dragon, Vec3 point, float volume) {
        if (!(dragon.level() instanceof ServerLevel level) || dragon.isSilent()) return;
        // Reuse the humanoid elemental charge's contact sound, at miniature volume.
        level.playSound(null, point.x, point.y, point.z, SoundEvents.GENERIC_EXPLODE,
                dragon.getSoundSource(), volume, 1.35F);
    }
}
