package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.compat.CompanionRelations;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/** Shared, bounded vigilance against unowned wild dragons, independent of human-form unlocks. */
public final class WildDragonCombat {
    private WildDragonCombat() {}

    public static double targetRange() { return DragonMaidConfig.WILD_DRAGON_TARGET_RANGE.get(); }

    private static boolean hasValidOwner(EntityDragonBase dragon) {
        var owner = dragon.getOwnerUUID();
        return owner != null && (owner.getMostSignificantBits() != 0 || owner.getLeastSignificantBits() != 0);
    }

    public static boolean isHostileWildDragon(EntityDragonBase dragon, LivingEntity candidate) {
        return dragon.isTame() && hasValidOwner(dragon)
                && candidate instanceof EntityDragonBase wild && wild != dragon
                && wild.level() == dragon.level() && isLivingWildDragon(wild) && !CompanionRelations.isAlly(dragon, wild);
    }

    public static boolean isLivingWildDragon(EntityDragonBase dragon) {
        return dragon.isAlive() && !dragon.isRemoved() && !dragon.isTame() && dragon.getOwnerUUID() == null
                && !dragon.isModelDead() && !EntityGorgon.isStoneMob(dragon);
    }

    static float humanoidBreathMultiplier(EntityDragonBase dragon, LivingEntity target) {
        if (!isHostileWildDragon(dragon, target)) return 1;
        if (dragon instanceof EntityFireDragon && target instanceof EntityIceDragon) {
            return 1 + DragonMaidConfig.HUMANOID_FIRE_BREATH_BONUS_AGAINST_WILD_ICE.get().floatValue();
        }
        if (dragon instanceof EntityIceDragon && target instanceof EntityFireDragon) {
            return 1 + DragonMaidConfig.HUMANOID_ICE_BREATH_BONUS_AGAINST_WILD_FIRE.get().floatValue();
        }
        if (dragon instanceof EntityLightningDragon
                && (target instanceof EntityFireDragon || target instanceof EntityIceDragon)) {
            return 1 + DragonMaidConfig.HUMANOID_LIGHTNING_BREATH_BONUS_AGAINST_WILD_FIRE_AND_ICE.get().floatValue();
        }
        return 1;
    }

    public static boolean canAcquireTargets(EntityDragonBase dragon) {
        return !dragon.level().isClientSide && dragon.isTame() && hasValidOwner(dragon)
                && dragon.isAlive() && !dragon.isRemoved() && !dragon.isModelDead()
                && !HumanoidLife.isInjured(dragon)
                && !DragonForms.state(dragon).dragonmaid$isReturningToRest()
                && dragon.getCommand() != 1 && !dragon.isOrderedToSit() && !dragon.isSleeping()
                && !dragon.isNoAi() && !dragon.isPassenger() && !EntityGorgon.isStoneMob(dragon);
    }

    /** A large wild dragon's reachable body counts; unrelated targets keep the original point distance. */
    public static double distanceToSqr(EntityDragonBase dragon, LivingEntity origin, LivingEntity target) {
        if (!isHostileWildDragon(dragon, target)) return origin.distanceToSqr(target);
        var box = target.getBoundingBox();
        double x = Mth.clamp(origin.getX(), box.minX, box.maxX);
        double y = Mth.clamp(origin.getY(), box.minY, box.maxY);
        double z = Mth.clamp(origin.getZ(), box.minZ, box.maxZ);
        return origin.distanceToSqr(x, y, z);
    }

    public static boolean withinTargetRange(EntityDragonBase dragon, LivingEntity target) {
        double range = isHostileWildDragon(dragon, target) ? targetRange() : 24;
        return distanceToSqr(dragon, dragon, target) <= range * range;
    }
}
