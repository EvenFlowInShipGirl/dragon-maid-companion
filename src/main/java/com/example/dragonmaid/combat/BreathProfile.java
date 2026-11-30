package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaidConfig;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Short human bursts: stage affects duration, reach and fan width, not dragon-form AI. */
public record BreathProfile(int stage, int duration, double range, double halfAngle, double speed) {
    public static final int EMIT_INTERVAL = 14;

    public static BreathProfile forDragon(EntityDragonBase dragon) {
        BreathProfile profile = forStage(dragon.getDragonStage());
        if (dragon instanceof EntityLightningDragon) return profile;
        return fireIceForStage(profile.stage);
    }

    public static BreathProfile fireIceForStage(int stage) {
        int tier = Mth.clamp(stage, 3, 5);
        // Emit at tick 0 (stage 3), or ticks 0 and 14 (stages 4/5). No extra waves.
        int duration = tier == 3 ? 1 : EMIT_INTERVAL + 1;
        return new BreathProfile(tier, duration,
                DragonMaidConfig.FIRE_ICE_BREATH_RANGE.get() * (14.0 + (tier - 3) * 4.0) / 22.0
                        * DragonMaidConfig.HUMANOID_BREATH_RANGE_MULTIPLIER.get(),
                Math.toRadians(6 + (tier - 3) * 3), DragonMaidConfig.BREATH_SPEED.get());
    }

    public boolean inRange(EntityDragonBase dragon, LivingEntity target) {
        return distanceToTargetSqr(dragon, target, com.example.dragonmaid.data.HumanoidWater.breathOrigin(dragon)) <= range * range;
    }

    /** Keep the actual aim direction, but let a large wild dragon's nearer body enter range first. */
    public static double distanceToTargetSqr(EntityDragonBase dragon, LivingEntity target, Vec3 start) {
        var box = target.getBoundingBox();
        if (!WildDragonCombat.isHostileWildDragon(dragon, target)) return start.distanceToSqr(box.getCenter());
        return box.contains(start) ? 0 : start.distanceToSqr(box.clip(start, box.getCenter()).orElse(box.getCenter()));
    }

    /** Use the same launch point and aim ray as actual damage, including solid-wall clipping. */
    public boolean canHit(EntityDragonBase dragon, LivingEntity target) {
        return canHitFrom(dragon, target, com.example.dragonmaid.data.HumanoidWater.breathOrigin(dragon));
    }

    public boolean canHitFrom(EntityDragonBase dragon, LivingEntity target, Vec3 start) {
        // Moving fronts retain their center-based cover check. Do not start a shot
        // that the damage phase would reject behind cover inside a large body box.
        return distanceToTargetSqr(dragon, target, start) <= range * range
                && dragon.level().clip(new ClipContext(start, target.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, dragon)).getType() == HitResult.Type.MISS;
    }

    public static BreathProfile forStage(int stage) {
        int tier = Mth.clamp(stage, 3, 5);
        return new BreathProfile(tier, 12 + (tier - 3) * 6,
                DragonMaidConfig.BREATH_RANGE.get() * (0.625 + (tier - 3) * 0.1875)
                        * DragonMaidConfig.HUMANOID_BREATH_RANGE_MULTIPLIER.get(),
                Math.toRadians(12 + (tier - 3) * 6), DragonMaidConfig.BREATH_SPEED.get());
    }
}
