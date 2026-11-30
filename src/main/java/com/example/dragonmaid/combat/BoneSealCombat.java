package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.BoneSealBonuses;
import com.example.dragonmaid.accessory.BoneSealBonuses.Stat;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.MiniatureForm;
import com.example.dragonmaid.data.CompanionGrowth;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.citadel.animation.AnimationEvent;
import com.github.alexthe666.citadel.animation.AnimationHandler;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.misc.IafDamageRegistry;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class BoneSealCombat {
    private BoneSealCombat() {}

    public static double outgoing(EntityDragonBase attacker, LivingEntity target, DamageSource source) {
        var bonuses = DragonAccessories.boneSeal(attacker);
        if (bonuses == BoneSealBonuses.EMPTY) return 1;
        double damage = 1;
        if (source.is(IafDamageRegistry.DRAGON_FIRE_TYPE)) damage += bonuses.fraction(Stat.FIRE_BREATH);
        else if (source.is(IafDamageRegistry.DRAGON_ICE_TYPE)) damage += bonuses.fraction(Stat.ICE_BREATH);
        else if (source.is(IafDamageRegistry.DRAGON_LIGHTNING_TYPE)) damage += bonuses.fraction(Stat.LIGHTNING_BREATH);
        else if (source.is(DamageTypes.MOB_ATTACK)) damage += bonuses.fraction(Stat.MELEE);
        if (target instanceof EntityDragonBase other && opposing(attacker, other)) {
            if (other instanceof EntityFireDragon) damage *= 1 + bonuses.fraction(Stat.AGAINST_FIRE);
            else if (other instanceof EntityIceDragon) damage *= 1 + bonuses.fraction(Stat.AGAINST_ICE);
        }
        return damage;
    }

    public static double incoming(EntityDragonBase defender, DamageSource source) {
        if (!CompanionGrowth.owned(defender) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return 1;
        var bonuses = DragonAccessories.boneSeal(defender);
        if (bonuses == BoneSealBonuses.EMPTY) return 1;
        double damage = 1 - bonuses.fraction(Stat.DAMAGE_REDUCTION);
        EntityDragonBase attacker = CompanionDamage.creditedDragon(source);
        if (attacker != null && opposing(defender, attacker)) {
            if (attacker instanceof EntityFireDragon) damage *= 1 - bonuses.fraction(Stat.FIRE_RESISTANCE);
            else if (attacker instanceof EntityIceDragon) damage *= 1 - bonuses.fraction(Stat.ICE_RESISTANCE);
            else if (attacker instanceof EntityLightningDragon) damage *= 1 - bonuses.fraction(Stat.LIGHTNING_RESISTANCE);
        }
        return damage;
    }

    private static boolean opposing(EntityDragonBase dragon, EntityDragonBase other) {
        var owner = dragon.getOwnerUUID();
        // IAF's tameable-to-tameable ally check can compare two unresolved owners as null.
        return dragon != other && dragon.level() == other.level()
                && (owner == null || !owner.equals(other.getOwnerUUID())) && !dragon.isAlliedTo(other.getTeam());
    }

    public static int recoverySpeed(EntityDragonBase dragon) {
        return CompanionGrowth.owned(dragon) ? DragonAccessories.boneSeal(dragon).percent(Stat.BREATH_RECOVERY) : 0;
    }

    /** An increase in recovery rate shortens the duration; round up to whole ticks. */
    public static int recoveryTicks(EntityDragonBase dragon, int baseTicks) {
        int rate = 100 + recoverySpeed(dragon);
        return (int) ((baseTicks * 100L + rate - 1) / rate);
    }

    @SubscribeEvent
    public static void nativeChargeRecovery(AnimationEvent.Tick<?> event) {
        // All three native forms have fired by tick 20, including the later ice shot path.
        int releaseTick = 20;
        if (event.getAnimation() != EntityDragonBase.ANIMATION_FIRECHARGE || event.getTick() <= releaseTick
                || !(event.getEntity() instanceof EntityDragonBase dragon) || dragon.level().isClientSide
                || DragonForms.isHumanoid(dragon) || MiniatureForm.isMatureMini(dragon)) return;
        int original = event.getAnimation().getDuration() - releaseTick;
        int shortened = recoveryTicks(dragon, DragonAccessories.breathRecoveryTicks(dragon, original));
        if (shortened < original && event.getTick() >= releaseTick + shortened) {
            AnimationHandler.INSTANCE.sendAnimationMessage(dragon, EntityDragonBase.NO_ANIMATION);
            dragon.setAnimationTick(0);
        }
    }
}
