package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.item.BladeEnchantments;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.misc.IafDamageRegistry;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeConfigSpec;

/** One guard attempt, timed from the start of the longsword use. */
public final class LongswordParry {
    public interface UseSequence { int dragonmaid$useItemSequence(); }
    public static final float PRIMARY_MULTIPLIER = 1.5F;
    public static final float SECONDARY_RATIO = 0.8F;
    private static final Map<Player, Long> PLAYER_RECOVERY = Collections.synchronizedMap(new WeakHashMap<>());

    private final long effectiveAt;
    private final int useSequence;
    private boolean spent;

    public LongswordParry(long effectiveAt) {
        this(effectiveAt, -1);
    }

    LongswordParry(long effectiveAt, int useSequence) {
        this.effectiveAt = effectiveAt;
        this.useSequence = useSequence;
    }

    int useSequence() { return useSequence; }
    boolean spent() { return spent; }
    void spend() { spent = true; }

    public static int windupTicks() {
        return configuredTicks(DragonMaidConfig.LONGSWORD_GUARD_DELAY);
    }

    public static int windowTicks(ItemStack longsword) {
        return configuredTicks(DragonMaidConfig.LONGSWORD_PARRY_WINDOW) + BladeEnchantments.parryBonusTicks(longsword);
    }

    public static int recoveryTicks() {
        return configuredTicks(DragonMaidConfig.LONGSWORD_PARRY_COOLDOWN);
    }

    public static boolean recovering(LivingEntity wielder) {
        if (wielder instanceof EntityDragonBase dragon) return DragonShield.of(dragon).longswordRecovering(dragon);
        if (wielder instanceof Player player) {
            return player.level().getGameTime() < PLAYER_RECOVERY.getOrDefault(player, Long.MIN_VALUE);
        }
        return false;
    }

    public static void beginPlayerRecovery(Player player, int ticks) {
        if (ticks <= 0) return;
        // All longswords share the wielder's recovery, including when the player swaps swords.
        PLAYER_RECOVERY.put(player, player.level().getGameTime() + ticks);
        if (player.isUsingItem() && SpecialWeapons.isLongsword(player.getUseItem())) player.stopUsingItem();
    }

    private static int configuredTicks(ForgeConfigSpec.DoubleValue setting) {
        double seconds = DragonMaidConfig.SPEC.isLoaded() ? setting.get() : setting.getDefault();
        return (int) Math.round(Math.max(0, seconds) * 20);
    }

    /** Call after a confirmed block of a qualifying melee hit, before dispatching the counter. */
    public LivingEntity takeFirstAttacker(long now, int windowTicks, DamageSource source) {
        long elapsed = now - effectiveAt;
        if (spent || elapsed < 0 || elapsed >= windowTicks) return null;
        LivingEntity attacker = meleeAttacker(source);
        if (attacker == null) return null;
        spend();
        return attacker;
    }

    static LivingEntity meleeAttacker(DamageSource source) {
        if (!(source.getDirectEntity() instanceof LivingEntity attacker) || source.getEntity() != attacker
                || source.is(DamageTypeTags.IS_PROJECTILE) || source.is(DamageTypeTags.IS_EXPLOSION)
                || source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_LIGHTNING)
                || source.is(DamageTypeTags.IS_FREEZING) || source.is(DamageTypeTags.IS_FALL)
                || source.is(DamageTypes.THORNS) || source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC)
                || source.is(DamageTypes.DRAGON_BREATH) || source.is(IafDamageRegistry.DRAGON_FIRE_TYPE)
                || source.is(IafDamageRegistry.DRAGON_ICE_TYPE) || source.is(IafDamageRegistry.DRAGON_LIGHTNING_TYPE))
            return null;
        return attacker;
    }
}
