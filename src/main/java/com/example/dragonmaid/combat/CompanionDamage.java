package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.config.CompanionBalanceConfig;
import com.example.dragonmaid.data.CompanionGrowth;
import com.example.dragonmaid.entity.DragonTridentFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.misc.IafDamageRegistry;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** One shared outgoing multiplier, so all existing breath/charge implementations retain their own formulas. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class CompanionDamage {
    private CompanionDamage() {}

    public static double multiplier(DamageSource source) {
        EntityDragonBase dragon = creditedDragon(source);
        return dragon == null || !CompanionGrowth.owned(dragon) ? 1 : configuredMultiplier(source);
    }

    static EntityDragonBase creditedDragon(DamageSource source) {
        Entity attacker = source.getEntity();
        if (!(attacker instanceof EntityDragonBase || attacker instanceof Projectile)) attacker = source.getDirectEntity();
        if (attacker instanceof Projectile projectile) attacker = projectile.getOwner();
        if (attacker instanceof EntityDragonBase dragon) return dragon;
        Entity direct = source.getDirectEntity();
        if (direct instanceof EntityDragonBase dragon) return dragon;
        return direct instanceof Projectile projectile && projectile.getOwner() instanceof EntityDragonBase dragon
                ? dragon : null;
    }

    private static double configuredMultiplier(DamageSource source) {
        var config = CompanionBalanceConfig.values();
        if (source.is(IafDamageRegistry.DRAGON_FIRE_TYPE)) return config.fireDamage();
        if (source.is(IafDamageRegistry.DRAGON_ICE_TYPE)) return config.iceDamage();
        if (source.is(IafDamageRegistry.DRAGON_LIGHTNING_TYPE)) return config.lightningDamage();
        if (source.is(DamageTypes.MOB_ATTACK)
                || source.is(DamageTypes.TRIDENT) && source.getDirectEntity() instanceof DragonTridentFlight)
            return config.meleeMultiplier();
        return 1;
    }

    @SubscribeEvent(priority = EventPriority.HIGH) public static void hurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.getAmount() <= 0 || !Float.isFinite(event.getAmount())) return;
        DamageSource source = event.getSource();
        EntityDragonBase dragon = creditedDragon(source);
        if (dragon == null || !CompanionGrowth.owned(dragon)) return;
        double factor = configuredMultiplier(source) * BoneSealCombat.outgoing(dragon, event.getEntity(), source);
        if (factor != 1) event.setAmount((float)Math.min(Float.MAX_VALUE, event.getAmount() * factor));
    }
}
