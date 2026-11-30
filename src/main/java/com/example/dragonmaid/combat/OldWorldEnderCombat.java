package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.BoneSealBonuses;
import com.example.dragonmaid.accessory.BoneSealBonuses.Stat;
import com.example.dragonmaid.compat.OldWorldEnderCompat;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import java.util.UUID;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class OldWorldEnderCombat {
    private static final UUID ATTACK_SPEED = UUID.fromString("34741e7e-10d1-4cc5-b05b-c5f4479e70b6");

    private OldWorldEnderCombat() {}

    public static double rangedDamagePercent(BoneSealBonuses bonuses) {
        int breath = bonuses.percent(Stat.FIRE_BREATH) + bonuses.percent(Stat.ICE_BREATH)
                + bonuses.percent(Stat.LIGHTNING_BREATH);
        return breath / 5.0;
    }

    public static double dragonMatchupPercent(BoneSealBonuses bonuses, Stat stat) {
        return bonuses.percent(stat) / 2.0;
    }

    private static double incomingMultiplier(Player defender, DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return 1;
        var bonuses = BoneSealBonuses.read(OldWorldEnderCompat.equippedSeal(defender));
        if (bonuses == BoneSealBonuses.EMPTY) return 1;
        double multiplier = 1 - bonuses.fraction(Stat.DAMAGE_REDUCTION);
        var dragon = CompanionDamage.creditedDragon(source);
        if (dragon != null && opposing(defender, dragon)) {
            if (dragon instanceof EntityFireDragon) multiplier *= 1 - dragonMatchupPercent(bonuses, Stat.FIRE_RESISTANCE) / 100;
            else if (dragon instanceof EntityIceDragon) multiplier *= 1 - dragonMatchupPercent(bonuses, Stat.ICE_RESISTANCE) / 100;
            else if (dragon instanceof EntityLightningDragon) multiplier *= 1 - dragonMatchupPercent(bonuses, Stat.LIGHTNING_RESISTANCE) / 100;
        }
        return multiplier;
    }

    static Player creditedPlayer(DamageSource source) {
        if (!(source.getEntity() instanceof Player player) || source.is(DamageTypes.THORNS)
                || source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return null;
        }
        return player;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void modifyDamage(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide || !(event.getAmount() > 0)) return;
        DamageSource source = event.getSource();
        if (target instanceof Player defender) {
            double resistance = incomingMultiplier(defender, source);
            if (resistance != 1) event.setAmount((float) (event.getAmount() * resistance));
        }
        Player attacker = creditedPlayer(source);
        if (attacker == null || attacker == target) return;
        var bonuses = BoneSealBonuses.read(OldWorldEnderCompat.equippedSeal(attacker));
        if (bonuses == BoneSealBonuses.EMPTY) return;
        double percent = 0;
        if (source.is(DamageTypes.PLAYER_ATTACK)) {
            percent = bonuses.percent(Stat.MELEE);
        } else if (LongswordProjectiles.isProjectile(source) || source.is(DamageTypes.INDIRECT_MAGIC)) {
            percent = rangedDamagePercent(bonuses);
        }
        if (target instanceof EntityDragonBase dragon && opposing(attacker, dragon)) {
            if (dragon instanceof EntityFireDragon) percent += dragonMatchupPercent(bonuses, Stat.AGAINST_FIRE);
            else if (dragon instanceof EntityIceDragon) percent += dragonMatchupPercent(bonuses, Stat.AGAINST_ICE);
        }
        if (percent > 0) event.setAmount((float) Math.min(Float.MAX_VALUE, event.getAmount() * (1 + percent / 100)));
    }

    private static boolean opposing(Player player, EntityDragonBase dragon) {
        return !player.getUUID().equals(dragon.getOwnerUUID()) && !player.isAlliedTo(dragon)
                && (!dragon.isTame() || dragon.getTarget() == player);
    }

    @SubscribeEvent
    public static void updateAttackSpeed(TickEvent.PlayerTickEvent event) {
        Player player = event.player;
        if (event.phase != TickEvent.Phase.END || player.level().isClientSide || !OldWorldEnderCompat.available()) return;
        double bonus = BoneSealBonuses.percent(OldWorldEnderCompat.equippedSeal(player), Stat.BREATH_RECOVERY) / 100.0;
        var speed = player.getAttribute(Attributes.ATTACK_SPEED);
        if (speed == null) return;
        var previous = speed.getModifier(ATTACK_SPEED);
        if (previous != null && previous.getAmount() == bonus) return;
        if (previous != null) speed.removeModifier(ATTACK_SPEED);
        if (bonus > 0) speed.addTransientModifier(new AttributeModifier(ATTACK_SPEED, "Old World Ender seal",
                bonus, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }
}
