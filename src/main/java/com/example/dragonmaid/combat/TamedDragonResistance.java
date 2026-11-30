package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.compat.CompanionRelations;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.misc.IafDamageRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/** Additional resistance against wild dragons, shared by both forms of an owned dragon. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class TamedDragonResistance {
    private static final UUID NIL_UUID = new UUID(0, 0);

    private TamedDragonResistance() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof EntityDragonBase dragon)
                || !(dragon.level() instanceof ServerLevel)
                || event.getAmount() <= 0 || !Float.isFinite(event.getAmount())) return;
        double multiplier = multiplier(dragon, event.getSource()) * BoneSealCombat.incoming(dragon, event.getSource());
        if (multiplier < 1) event.setAmount((float)(event.getAmount() * multiplier));
    }

    /** Resolve only the credited attacker; a player's ridden dragon is not a wild attack. */
    public static double multiplier(EntityDragonBase defender, DamageSource source) {
        UUID owner = defender.getOwnerUUID();
        if (!defender.isTame() || owner == null || NIL_UUID.equals(owner)
                || !(source.getEntity() instanceof EntityDragonBase attacker)
                || attacker.isTame() || attacker.getOwnerUUID() != null
                || attacker.level() != defender.level() || CompanionRelations.isAlly(defender, attacker)) return 1;
        if (source.is(IafDamageRegistry.DRAGON_FIRE_TYPE)
                || source.is(IafDamageRegistry.DRAGON_ICE_TYPE)
                || source.is(IafDamageRegistry.DRAGON_LIGHTNING_TYPE)) {
            double sameSpecies = DragonMaidConfig.SAME_SPECIES_WILD_BREATH_DAMAGE_MULTIPLIER.get();
            return defender.getType() == attacker.getType() ? sameSpecies : (1 + sameSpecies) / 2;
        }
        return source.is(DamageTypes.MOB_ATTACK)
                ? DragonMaidConfig.WILD_DRAGON_MELEE_DAMAGE_MULTIPLIER.get() : 1;
    }
}
