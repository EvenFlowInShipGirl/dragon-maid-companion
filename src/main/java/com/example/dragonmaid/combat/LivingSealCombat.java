package com.example.dragonmaid.combat;

import static com.example.dragonmaid.accessory.LivingSealImprint.AMPHITHERE;
import static com.example.dragonmaid.accessory.LivingSealImprint.COCKATRICE;
import static com.example.dragonmaid.accessory.LivingSealImprint.CYCLOPS;
import static com.example.dragonmaid.accessory.LivingSealImprint.HIPPOGRYPH;
import static com.example.dragonmaid.accessory.LivingSealImprint.HYDRA;
import static com.example.dragonmaid.accessory.LivingSealImprint.SEA_SERPENT;
import static com.example.dragonmaid.accessory.LivingSealImprint.STYMPHALIAN;
import static com.example.dragonmaid.accessory.LivingSealImprint.TROLL;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.LivingSealImprint;
import com.example.dragonmaid.compat.OldWorldEnderCompat;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.citadel.animation.Animation;
import com.github.alexthe666.citadel.animation.AnimationEvent;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonCharge;
import com.github.alexthe666.iceandfire.misc.IafDamageRegistry;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class LivingSealCombat {
    private static final int HEAL_TICKS = 20;
    private static final int RETALIATION_DURATION = 100;
    private static final int RETALIATION_INTERVAL = RETALIATION_DURATION - 10;
    private static final int OFFENSIVE = SEA_SERPENT.bit() | HIPPOGRYPH.bit() | STYMPHALIAN.bit();
    private static final Attack UNENHANCED = new Attack(0, 0, 0, 0);
    private static final Map<LivingEntity, State> STATES = new WeakHashMap<>();
    private static final Map<Projectile, Shot> SHOTS = new WeakHashMap<>();
    private static final ThreadLocal<ScopedAttack> CURRENT = new ThreadLocal<>();

    private LivingSealCombat() {}

    public static final class Attack {
        private final int imprints;
        private final float wave, dive, rhythm;
        private boolean hit;

        private Attack(int imprints, float wave, float dive, float rhythm) {
            this.imprints = imprints;
            this.wave = wave;
            this.dive = dive;
            this.rhythm = rhythm;
        }

        private float bonus(int equipped) {
            int active = imprints & equipped;
            return (SEA_SERPENT.in(active) ? wave : 0) + (HIPPOGRYPH.in(active) ? dive : 0)
                    + (STYMPHALIAN.in(active) ? rhythm : 0);
        }
    }

    private record ScopedAttack(LivingEntity owner, Attack attack) {}
    private record Shot(UUID owner, Attack attack) {}

    public static Attack beginAttack(LivingEntity wearer) {
        return beginAttack(wearer, imprints(wearer));
    }

    private static Attack beginAttack(LivingEntity wearer, int imprints) {
        int offensive = imprints & OFFENSIVE;
        if (offensive == 0) return UNENHANCED;
        State state = state(wearer);
        Attack attack = new Attack(offensive, state.wave / 160F, state.dive / 600F, state.rhythm / 100F);
        if (SEA_SERPENT.in(offensive)) state.wave = 0;
        if (HIPPOGRYPH.in(offensive)) {
            state.dive = 0;
            state.diveSpent = state.descending;
        }
        return attack;
    }

    public static Attack sustainedBreath(EntityDragonBase dragon) {
        int imprints = DragonAccessories.livingSeal(dragon);
        if ((imprints & OFFENSIVE) == 0) return null;
        State state = state(dragon);
        if (state.breath == null || state.breath.imprints != (imprints & OFFENSIVE)) state.breath = beginAttack(dragon, imprints);
        return state.breath;
    }

    public static void endBreath(EntityDragonBase dragon) {
        State state = STATES.get(dragon);
        if (state != null) state.breath = null;
    }

    public static void rememberShot(EntityDragonBase dragon, Projectile projectile) {
        if (dragon.isTame()) SHOTS.put(projectile, new Shot(dragon.getUUID(), beginAttack(dragon)));
    }

    public static Attack shot(Projectile projectile) {
        Shot shot = SHOTS.get(projectile);
        return shot != null && projectile.getOwner() != null
                && shot.owner().equals(projectile.getOwner().getUUID()) ? shot.attack() : null;
    }

    public static boolean hit(LivingEntity wearer, Attack attack, BooleanSupplier damage) {
        if (attack == null) return damage.getAsBoolean();
        ScopedAttack previous = CURRENT.get();
        CURRENT.set(new ScopedAttack(wearer, attack));
        try {
            return damage.getAsBoolean();
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void nativeCharge(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && !event.loadedFromDisk() && event.getEntity() instanceof EntityDragonCharge charge
                && !(charge instanceof MiniatureLightningCharge) && !SafeDragonCharges.isSafe(charge)
                && charge.getOwner() instanceof EntityDragonBase dragon) rememberShot(dragon, charge);
        if (!event.getLevel().isClientSide && !event.loadedFromDisk() && event.getEntity() instanceof Projectile projectile
                && projectile.getOwner() instanceof Player player) {
            int imprints = imprints(player);
            if ((imprints & OFFENSIVE) != 0) SHOTS.put(projectile, new Shot(player.getUUID(), beginAttack(player, imprints)));
        }
    }

    @SubscribeEvent
    public static void nativeMeleeRelease(AnimationEvent.Tick<?> event) {
        if (!(event.getEntity() instanceof EntityDragonBase dragon) || dragon.level().isClientSide
                || DragonForms.isHumanoid(dragon)) return;
        Animation animation = event.getAnimation();
        int hitTick = meleeReleaseTick(animation);
        if (hitTick > 0 && event.getTick() == hitTick) nativeMelee(dragon);
    }

    private static int meleeReleaseTick(Animation animation) {
        if (animation == EntityDragonBase.ANIMATION_BITE) return 16;
        if (animation == EntityDragonBase.ANIMATION_TAILWHACK) return 21;
        if (animation == EntityDragonBase.ANIMATION_WINGBLAST) return 15;
        if (animation == EntityDragonBase.ANIMATION_SHAKEPREY) return 56;
        return -1;
    }

    public static Attack nativeMelee(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return null;
        int imprints = DragonAccessories.livingSeal(dragon);
        if ((imprints & OFFENSIVE) == 0) return null;
        Animation animation = dragon.getAnimation();
        if (meleeReleaseTick(animation) < 0) return null;
        State state = state(dragon);
        long started = clock(dragon) - dragon.getAnimationTick();
        if (state.nativeStrike == null || state.nativeStrike.imprints != (imprints & OFFENSIVE) || state.nativeAnimation != animation
                || Math.abs(started - state.nativeStart) > 1) {
            state.nativeStrike = beginAttack(dragon, imprints);
            state.nativeAnimation = animation;
            state.nativeStart = started;
        }
        return state.nativeStrike;
    }

    private static State state(LivingEntity wearer) {
        return STATES.computeIfAbsent(wearer, ignored -> new State());
    }

    private static long clock(LivingEntity wearer) {
        return wearer.getServer().overworld().getGameTime();
    }

    private static int imprints(LivingEntity wearer) {
        if (wearer instanceof EntityDragonBase dragon) return DragonAccessories.livingSeal(dragon);
        return wearer instanceof Player player ? LivingSealImprint.unlockedMask(OldWorldEnderCompat.equippedSeal(player)) : 0;
    }

    public static boolean hasFlightSwiftness(Player player) {
        return AMPHITHERE.in(imprints(player));
    }

    public static void beginPlayerMelee(Player player) {
        int imprints = imprints(player);
        if ((imprints & OFFENSIVE) == 0) return;
        State state = state(player);
        state.strike = beginAttack(player, imprints);
        state.lastStrike = clock(player);
    }

    private static LivingEntity creditedWearer(DamageSource source) {
        var dragon = CompanionDamage.creditedDragon(source);
        return dragon != null ? dragon : OldWorldEnderCombat.creditedPlayer(source);
    }

    private static Attack forDamage(LivingEntity wearer, DamageSource source, int equipped) {
        int offensive = equipped & OFFENSIVE;
        if (wearer instanceof EntityDragonBase && source.is(DamageTypes.THORNS)) return null;
        ScopedAttack scope = CURRENT.get();
        if (scope != null && scope.owner() == wearer) return scope.attack();
        if (source.getDirectEntity() instanceof Projectile projectile) {
            Attack attack = shot(projectile);
            if (attack == null && offensive != 0 && wearer instanceof EntityDragonBase dragon) {
                rememberShot(dragon, projectile);
                return shot(projectile);
            }
            return attack;
        }
        if (offensive == 0) return null;
        if (wearer instanceof EntityDragonBase dragon) {
            if (dragon.isBreathingFire() && (source.is(IafDamageRegistry.DRAGON_FIRE_TYPE)
                    || source.is(IafDamageRegistry.DRAGON_ICE_TYPE) || source.is(IafDamageRegistry.DRAGON_LIGHTNING_TYPE))) {
                return sustainedBreath(dragon);
            }
            if (!DragonForms.isHumanoid(dragon) && (source.is(DamageTypes.MOB_ATTACK)
                    || source.getDirectEntity() == dragon && source.is(DamageTypes.INDIRECT_MAGIC))) {
                Attack strike = nativeMelee(dragon);
                if (strike != null) return strike;
            }
        }
        State state = state(wearer);
        long now = clock(wearer);
        if (state.lastStrike != now || state.strike == null || state.strike.imprints != offensive) {
            state.strike = beginAttack(wearer, equipped);
            state.lastStrike = now;
        }
        return state.strike;
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void modifyDamage(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide || !(event.getAmount() > 0)) return;
        DamageSource source = event.getSource();
        float amount = event.getAmount();
        LivingEntity wearer = creditedWearer(source);
        if (wearer != null && wearer != target) {
            int equipped = imprints(wearer);
            Attack attack = forDamage(wearer, source, equipped);
            if (attack != null) {
                // A dragon's projectile keeps its launch snapshot. A player still needs their equipped seal.
                int applicable = wearer instanceof EntityDragonBase && source.getDirectEntity() instanceof Projectile
                        ? attack.imprints : equipped;
                amount = (float) Math.min(Float.MAX_VALUE, amount * (1D + attack.bonus(applicable)));
            }
        }
        if (LongswordProjectiles.isProjectile(source) && TROLL.in(imprints(target))) amount *= .7F;
        if (amount != event.getAmount()) event.setAmount(amount);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterMitigation(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide || !(event.getAmount() > 0) || !Float.isFinite(event.getAmount())
                || !(target.getHealth() > 0)) return;
        LivingEntity owner = creditedWearer(event.getSource());
        if (owner != null && owner != target) {
            int equipped = imprints(owner);
            if (STYMPHALIAN.in(equipped)) {
                Attack attack = forDamage(owner, event.getSource(), equipped);
                if (attack != null && STYMPHALIAN.in(attack.imprints) && !attack.hit) {
                    attack.hit = true;
                    State state = state(owner);
                    state.rhythm = Math.min(40, state.rhythm + 8);
                    state.lastRhythmHit = clock(owner);
                }
            }
        }
        int equipped = imprints(target);
        if (HYDRA.in(equipped)) {
            state(target).queueRegen(Math.min(target.getHealth(), event.getAmount()) * .15 / HEAL_TICKS);
        }
        if (!CYCLOPS.in(equipped) && !COCKATRICE.in(equipped)) return;
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker) || !attacker.isAlive()
                || attacker == target || target.isAlliedTo(attacker)
                || target instanceof EntityDragonBase dragon && attacker == dragon.getOwner()) return;
        State cooldowns = state(attacker);
        long now = clock(attacker);
        if (CYCLOPS.in(equipped) && now >= cooldowns.cyclopsReady
                && attacker.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, RETALIATION_DURATION, 2), target)) {
            cooldowns.cyclopsReady = now + RETALIATION_INTERVAL;
        }
        if (COCKATRICE.in(equipped) && now >= cooldowns.cockatriceReady
                && attacker.addEffect(new MobEffectInstance(MobEffects.WITHER, RETALIATION_DURATION, 2), target)) {
            cooldowns.cockatriceReady = now + RETALIATION_INTERVAL;
        }
    }

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent event) {
        LivingEntity wearer = event.getEntity();
        if (wearer.level().isClientSide || !(wearer instanceof Player)
                && !(wearer instanceof EntityDragonBase dragon && dragon.isTame())) return;
        int equipped = imprints(wearer);
        State state = STATES.get(wearer);
        if (state == null && (SEA_SERPENT.in(equipped) || HIPPOGRYPH.in(equipped))) {
            state = state(wearer);
        }
        if (state == null) return;
        if (!wearer.isAlive() || wearer instanceof EntityDragonBase dragon
                && (dragon.isModelDead() || HumanoidLife.isInjured(dragon))) {
            STATES.remove(wearer);
            return;
        }
        if (wearer instanceof EntityDragonBase dragon && (!dragon.isBreathingFire()
                || state.breath != null && state.breath.imprints != (equipped & OFFENSIVE))) state.breath = null;
        if (state.refund != null) state.regenerate(wearer);
        long now = clock(wearer);
        if (SEA_SERPENT.in(equipped) && wearer.isInWaterOrRain()) {
            state.wave = Math.min(160, state.wave + 1);
            state.lastWet = now;
        } else if (!SEA_SERPENT.in(equipped)) state.wave = 0;
        else if (now - state.lastWet > 200) state.wave = Math.max(0, state.wave - 1);
        if (HIPPOGRYPH.in(equipped)) {
            boolean flyingPlayer = wearer instanceof Player player && (player.isFallFlying() || player.getAbilities().flying);
            boolean down = !flyingPlayer && !wearer.onGround() && !wearer.isPassenger() && !wearer.isInWaterOrBubble()
                    && wearer.getDeltaMovement().y < -.01;
            if (!down) {
                state.diveSpent = false;
                if (wearer.onGround()) state.dive = Math.max(0, state.dive - 10);
            } else if (!state.diveSpent) {
                state.dive = state.descending ? Math.min(600, state.dive + 3) : Math.max(300, state.dive);
            }
            state.descending = down;
        } else {
            state.dive = 0;
            state.descending = false;
            state.diveSpent = false;
        }
        if (!STYMPHALIAN.in(equipped)) state.rhythm = 0;
        else if (now - state.lastRhythmHit > 30) state.rhythm = Math.max(0, state.rhythm - 1);
    }

    private static final class State {
        private long cyclopsReady, cockatriceReady, lastWet, lastRhythmHit;
        private long lastStrike = Long.MIN_VALUE;
        private Attack strike, breath, nativeStrike;
        private Animation nativeAnimation;
        private long nativeStart;
        private int rhythm, wave, dive;
        private boolean descending, diveSpent;
        private double[] refund;
        private double healingRate;
        private int refundIndex, refundTicks;

        private void queueRegen(double rate) {
            if (refund == null) refund = new double[HEAL_TICKS];
            healingRate += rate;
            refund[refundIndex] += rate;
            refundTicks = HEAL_TICKS;
        }

        private void regenerate(LivingEntity wearer) {
            wearer.heal((float) healingRate);
            refundIndex = (refundIndex + 1) % HEAL_TICKS;
            healingRate = Math.max(0, healingRate - refund[refundIndex]);
            refund[refundIndex] = 0;
            if (--refundTicks == 0) {
                refund = null;
                refundIndex = 0;
                healingRate = 0;
            }
        }
    }
}
