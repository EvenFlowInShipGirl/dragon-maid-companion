package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.BladeEnchantments;
import com.example.dragonmaid.item.CompanionBladeItem;
import com.example.dragonmaid.compat.CompanionRelations;
import com.example.dragonmaid.particle.ModParticles;
import com.example.dragonmaid.network.PlayerKatanaDrawMessage;
import com.example.dragonmaid.network.PlayerRiposteMessage;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityHydra;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class BladeCombat {
    public static final int DRAW_RECOVERY_TICKS = 18;
    private static final double DRAW_EFFECT_DISTANCE_SQR = 64 * 64;
    private static final double GUARD_ARC_COS = 0.5;
    private static final double GUARD_KNOCKBACK_RESISTANCE = 0.40;
    private static final float TIMED_PARRY_DAMAGE_TAKEN = .10F;
    private static final double LONGSWORD_HALF_ARC = 90;
    private static final ResourceLocation VILLAGE_GUARD = new ResourceLocation("guardvillagers", "guard");
    private static final TagKey<DamageType> EXTRA_PHYSICAL_GUARD_DAMAGE =
            TagKey.create(Registries.DAMAGE_TYPE, new ResourceLocation(DragonMaid.MODID, "longsword_physical_guard"));
    private static final TagKey<EntityType<?>> IAI_FRIENDLY_TARGETS =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(DragonMaid.MODID, "iai_friendly_targets"));
    private static final DustParticleOptions[] CHARGE_GLOW = new DustParticleOptions[3];
    static {
        for (int stage = 0; stage < CHARGE_GLOW.length; stage++) {
            int rgb = KatanaCharge.stageColor(stage);
            CHARGE_GLOW[stage] = new DustParticleOptions(
                    new Vector3f((rgb >> 16) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F), 1.2F);
        }
    }

    private static final Map<LivingEntity, LongswordParry> GUARDS = new WeakHashMap<>();
    private static final ThreadLocal<Boolean> COUNTER_IN_PROGRESS = new ThreadLocal<>();
    private static final Map<DamageSource, Vec3> BLAST_CENTERS = new IdentityHashMap<>();

    private BladeCombat() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void prioritizeGuardingAgainstVillageGuard(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (!SpecialWeapons.isLongsword(player.getMainHandItem()) || player.isSecondaryUseActive()
                || !VILLAGE_GUARD.equals(EntityType.getKey(event.getTarget().getType()))) return;
        if (event.getHand() == InteractionHand.OFF_HAND && !DragonHands.accepts(DragonHands.OFF, event.getItemStack())) return;

        // Village guards consume right-clicks even when they cannot open their menu. Returning PASS
        // on both sides lets the regular item-use path handle the sword and any preferred offhand shield.
        event.setCancellationResult(InteractionResult.PASS);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void beginUse(LivingEntityUseItemEvent.Start event) {
        LivingEntity wielder = event.getEntity();
        if (!SpecialWeapons.isLongsword(event.getItem())) return;
        if (LongswordParry.recovering(wielder)) {
            event.setCanceled(true);
            return;
        }
        if (wielder.level().isClientSide) return;
        int sequence = wielder instanceof ServerPlayer player && player.connection instanceof LongswordParry.UseSequence use
                ? use.dragonmaid$useItemSequence() : -1;
        GUARDS.put(wielder, new LongswordParry(0, sequence));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity defender = event.getEntity();
        if (!(defender.level() instanceof ServerLevel level) || event.getAmount() <= 0) return;
        DamageSource source = event.getSource();
        if (source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() instanceof Player player
                && player.getMainHandItem().getItem() instanceof CompanionBladeItem) {
            ItemStack held = player.getMainHandItem();
            float amount = event.getAmount();
            boolean katana = SpecialWeapons.isKatana(held);
            if (katana) amount *= KatanaCharge.lightArmorMultiplier(defender.getArmorValue());
            amount += CompanionBladeItem.undeadBonus(held, defender);
            // IAF checks its five-point reserve before Forge calls this event. Check the
            // boosted hit too, leaving IAF's earlier head damage tracking in charge.
            if (katana && defender instanceof EntityHydra hydra && hydra.getHeadCount() > 1
                    && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && hydra.getHealth() <= amount + 5.0F) {
                amount = 0;
            }
            event.setAmount(amount);
        }

        if (defender instanceof EntityDragonBase dragon) LongswordProjectiles.observeRangedDamage(dragon, source);
        ItemStack blade = defender.getUseItem();
        if (!longswordGuardActive(defender) || !blocksPhysicalHit(defender, source)) return;
        CompanionBladeItem guardBlade = (CompanionBladeItem) blade.getItem();
        LivingEntity attacker = eligibleCounterAttacker(defender, source);
        boolean timedParry = false;
        if (attacker != null) {
            var guard = GUARDS.computeIfAbsent(defender, ignored -> new LongswordParry(0));
            if (guard.spent()) attacker = null;
            else {
                int activeTicks = defender.getTicksUsingItem() - LongswordParry.windupTicks();
                int window = LongswordParry.windowTicks(blade);
                timedParry = guard.takeFirstAttacker(activeTicks, window, source) != null;
                if (!timedParry) {
                    float chance = BladeEnchantments.counterChance(blade);
                    if (chance > 0 && defender.getRandom().nextFloat() < chance) guard.spend();
                    else attacker = null;
                }
            }
        }
        event.setAmount(event.getAmount() * (timedParry ? TIMED_PARRY_DAMAGE_TAKEN : 1 - guardBlade.guardReduction()));
        if (attacker == null) defender.playSound(SoundEvents.SHIELD_BLOCK, .65F, 1.2F);
        else if (!defender.isSilent()) level.playSound(null, defender.getX(), defender.getY(), defender.getZ(),
                SoundEvents.ANVIL_PLACE, defender.getSoundSource(), .85F, 1.65F);
        if (attacker != null) {
            int recovery = timedParry || DragonMaidConfig.LONGSWORD_SECOND_CHANCE_COOLDOWN.get()
                    ? LongswordParry.recoveryTicks() : 0;
            if (defender instanceof Player player) {
                LongswordParry.beginPlayerRecovery(player, recovery);
                if (player instanceof ServerPlayer serverPlayer)
                    PlayerRiposteMessage.send(serverPlayer, blade.getItem(), GUARDS.get(defender).useSequence(), recovery);
            } else if (defender instanceof EntityDragonBase dragon) {
                DragonShield.of(dragon).beginLongswordRecovery(dragon, recovery);
                BladeMotion.begin(dragon, BladeMotion.LONG_RIPOSTE);
            }
            COUNTER_IN_PROGRESS.set(true);
            try {
                counter(defender, blade, attacker);
            } finally {
                COUNTER_IN_PROGRESS.remove();
            }
        } else if (defender instanceof EntityDragonBase dragon
                && DragonForms.state(dragon).dragonmaid$getAction() != BladeMotion.LONG_RIPOSTE) {
            BladeMotion.begin(dragon, BladeMotion.LONG_IMPACT);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void resistKnockbackWhileGuarding(LivingKnockBackEvent event) {
        LivingEntity defender = event.getEntity();
        if (!longswordGuardActive(defender)) return;

        // Vanilla applies existing resistance after this event. Scale the impulse so the
        // guard contributes 40 percentage points in total without changing the attribute.
        double remaining = 1.0 - defender.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        if (remaining > 0.0)
            event.setStrength((float) (event.getStrength() * Math.max(0.0, remaining - GUARD_KNOCKBACK_RESISTANCE) / remaining));
    }

    static boolean longswordGuardActive(LivingEntity defender) {
        return defender.isUsingItem() && defender.getUsedItemHand() == InteractionHand.MAIN_HAND
                && defender.getUseItem().getItem() instanceof CompanionBladeItem
                && SpecialWeapons.isLongsword(defender.getUseItem())
                && !LongswordParry.recovering(defender)
                && defender.getTicksUsingItem() >= LongswordParry.windupTicks()
                && (!(defender instanceof EntityDragonBase dragon) || DragonShield.of(dragon).longswordRaised(dragon));
    }

    static boolean facesIncoming(LivingEntity defender, Vec3 incoming) {
        return incoming.dot(forward(defender)) >= GUARD_ARC_COS;
    }

    private static boolean blocksPhysicalHit(LivingEntity defender, DamageSource source) {
        if (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        boolean extraPhysical = source.is(DamageTypeTags.IS_EXPLOSION) || source.is(EXTRA_PHYSICAL_GUARD_DAMAGE);
        if (!extraPhysical && (source.is(DamageTypeTags.BYPASSES_SHIELD)
                || !LongswordProjectiles.isProjectile(source) && LongswordParry.meleeAttacker(source) == null)) return false;

        Vec3 incoming = incomingDirection(defender, source);
        // Contact hazards and hits directly overhead may have no horizontal direction.
        return (extraPhysical && incoming.lengthSqr() == 0) || facesIncoming(defender, incoming);
    }

    // Forge fires Detonate before the damage loop. All victims share its DamageSource,
    // so we can resolve the actual center without redirecting Entity.hurt like InfNexus.
    @SubscribeEvent
    public static void rememberBlastCenter(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel)) return;
        var blast = event.getExplosion();
        DamageSource source = blast.getDamageSource();
        if (source.is(DamageTypeTags.IS_EXPLOSION)) BLAST_CENTERS.put(source, blast.getPosition());
    }

    @SubscribeEvent
    public static void clearBlastCenters(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && !BLAST_CENTERS.isEmpty()) BLAST_CENTERS.clear();
    }

    private static LivingEntity eligibleCounterAttacker(LivingEntity defender, DamageSource source) {
        LivingEntity attacker = LongswordParry.meleeAttacker(source);
        if (COUNTER_IN_PROGRESS.get() != null || attacker == null || !mayHit(defender, attacker)
                || !canReachAttacker(defender, attacker, counterReach(defender))) return null;

        return attacker;
    }

    private static double counterReach(LivingEntity defender) {
        return defender instanceof EntityDragonBase dragon ? HumanoidCombat.clawReach(dragon) : 4.0;
    }

    private static boolean canReachAttacker(LivingEntity defender, LivingEntity attacker, double reach) {
        return defender.distanceToSqr(attacker) <= reach * reach && defender.hasLineOfSight(attacker);
    }

    private static void counter(LivingEntity defender, ItemStack blade, LivingEntity attacker) {
        double reach = counterReach(defender);
        double base = baseDamage(defender, blade);
        float primary = (float) ((base + EnchantmentHelper.getDamageBonus(blade, attacker.getMobType()))
                * LongswordParry.PRIMARY_MULTIPLIER);
        DamageSource damage = attackSource(defender);
        boolean dragonWielder = defender instanceof EntityDragonBase;
        float primaryBonus = dragonWielder ? CompanionBladeItem.undeadBonus(blade, attacker) : 0;
        var sealAttack = defender instanceof Player ? LivingSealCombat.beginAttack(defender) : null;
        LivingEntity struck = LivingSealCombat.hit(defender, sealAttack,
                () -> attacker.hurt(damage, primary + primaryBonus)) ? attacker : null;
        Vec3 direction = horizontal(attacker.position().subtract(defender.position()));
        int sweeping = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SWEEPING_EDGE, blade);
        float sweep = Mth.lerp(sweeping / (1.0F + sweeping), LongswordParry.SECONDARY_RATIO, 1.0F);
        for (LivingEntity enemy : defender.level().getEntitiesOfClass(LivingEntity.class,
                defender.getBoundingBox().inflate(reach, 1.5, reach), e -> e != attacker && mayHit(defender, e))) {
            if (!inArc(defender, enemy, direction, reach, 0)) continue;
            float secondaryBonus = dragonWielder ? CompanionBladeItem.undeadBonus(blade, enemy) : 0;
            if (LivingSealCombat.hit(defender, sealAttack, () -> enemy.hurt(damage, primary * sweep + secondaryBonus))
                    && struck == null) struck = enemy;
        }
        if (struck != null) weaponHit(defender, blade, struck);
        defender.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1, 1);
        longswordSweepVisual(defender, direction, reach);
    }

    public static void playerDraw(Player player, ItemStack blade, int ticks) {
        if (ticks < 0) return;
        int stageTicks = BladeEnchantments.chargeStageTicks(blade);
        // Releasing on the first full tick can precede that tick's onUseTick callback.
        if (ticks == KatanaCharge.fullTicks(stageTicks)) showChargeParticles(player, ticks, stageTicks);
        float charge = KatanaCharge.progress(ticks, stageTicks);
        draw(player, blade, charge);
        player.getCooldowns().addCooldown(blade.getItem(), DRAW_RECOVERY_TICKS);
    }

    static void draw(LivingEntity wielder, ItemStack blade, float charge) {
        double reach = KatanaCharge.radius(charge);
        float bonus = Mth.lerp(charge, 1.0F, KatanaCharge.FULL_DAMAGE_MULTIPLIER);
        float yaw = wielder instanceof Player ? wielder.getYRot() : wielder.getYHeadRot();
        float pitch = wielder instanceof Player ? wielder.getXRot() : 0;
        Vec3 origin = wielder instanceof Player ? wielder.getEyePosition().subtract(0, .45, 0)
                : new Vec3(wielder.getX(), wielder.getY(.55), wielder.getZ());
        var sweep = new KatanaSweep(yaw, pitch);
        DamageSource source = attackSource(wielder);
        var sealAttack = LivingSealCombat.beginAttack(wielder);
        LivingEntity struck = null;
        double base = baseDamage(wielder, blade);
        for (LivingEntity enemy : wielder.level().getEntitiesOfClass(LivingEntity.class,
                new AABB(origin, origin).inflate(reach), e -> mayHit(wielder, e) && isIaiTarget(wielder, e))) {
            if (!sweep.hits(wielder, origin, enemy.getBoundingBox(), reach)) continue;
            float damage = (float) (base + EnchantmentHelper.getDamageBonus(blade, enemy.getMobType())) * bonus;
            // Player attack sources receive the same light-armor bonus through the ordinary hurt event.
            if (wielder instanceof EntityDragonBase)
                damage = damage * KatanaCharge.lightArmorMultiplier(enemy.getArmorValue()) + CompanionBladeItem.undeadBonus(blade, enemy);
            float hitDamage = damage;
            boolean hit = LivingSealCombat.hit(wielder, sealAttack, () -> enemy.hurt(source, hitDamage));
            if (hit && struck == null) struck = enemy;
        }
        if (struck != null) weaponHit(wielder, blade, struck);
        if (wielder.level() instanceof ServerLevel level) {
            // Player.playSound excludes the attacking player from a server broadcast.
            level.playSound(null, wielder.getX(), wielder.getY(), wielder.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, wielder.getSoundSource(), 1.20F,
                    Mth.lerp(charge, 1.20F, .85F));
            // Negative radius marks an iai arc. The last packet component carries pitch instead of the half-angle.
            for (ServerPlayer viewer : level.players()) {
                if (viewer.connection == null || viewer.distanceToSqr(origin) > DRAW_EFFECT_DISTANCE_SQR) continue;
                level.sendParticles(viewer, ModParticles.BLADE_SWEEP.get(), true,
                        origin.x, origin.y, origin.z, 0, yaw, -reach, pitch, 1);
                if (wielder instanceof ServerPlayer player) PlayerKatanaDrawMessage.send(viewer, player);
            }
        }
    }

    public static void chargeParticles(Player player, ItemStack blade, int ticks) {
        if (ticks < 0) return;
        int stageTicks = BladeEnchantments.chargeStageTicks(blade);
        boolean newStage = ticks == 0 || ticks == stageTicks || ticks == stageTicks * 2;
        if (newStage) playChargeCue(player, KatanaCharge.stage(ticks, stageTicks));
        int pastFull = ticks - KatanaCharge.fullTicks(stageTicks);
        if (newStage || (pastFull < 0 ? ticks % 5 == 0 : pastFull % 12 == 0))
            showChargeParticles(player, ticks, stageTicks);
    }

    static void playChargeCue(LivingEntity wielder, int stage) {
        if (!(wielder.level() instanceof ServerLevel level)) return;
        var source = wielder.getSoundSource();
        double x = wielder.getX(), y = wielder.getY(), z = wielder.getZ();
        switch (stage) {
            case 0 -> level.playSound(null, x, y, z, SoundEvents.CHAIN_PLACE, source, .95F, .95F);
            case 1 -> level.playSound(null, x, y, z, SoundEvents.ARMOR_EQUIP_IRON, source, 1.05F, 1.10F);
            case 2 -> level.playSound(null, x, y, z, SoundEvents.ANVIL_PLACE, source, 1.15F, 1.40F);
        }
    }

    static void showChargeParticles(LivingEntity wielder, long ticks) {
        showChargeParticles(wielder, ticks, KatanaCharge.STAGE_TICKS);
    }

    private static void showChargeParticles(LivingEntity wielder, long ticks, int stageTicks) {
        if (!(wielder.level() instanceof ServerLevel level)) return;
        float charge = KatanaCharge.progress(ticks, stageTicks);
        boolean readyFlash = ticks == KatanaCharge.fullTicks(stageTicks);
        Vec3 facing = forward(wielder);
        double x = wielder.getX() + facing.z * .36 + facing.x * .12;
        double z = wielder.getZ() - facing.x * .36 + facing.z * .12;
        double y = wielder.getY(.56);
        var glow = CHARGE_GLOW[KatanaCharge.stage(ticks, stageTicks)];
        level.sendParticles(glow, x, y, z, 3 + (int)(5 * charge), .13, .12, .13, .02);
        if (readyFlash) level.sendParticles(glow, x, y, z, 16, .22, .18, .22, .11);
    }

    private static boolean mayHit(LivingEntity wielder, LivingEntity enemy) {
        if (enemy == wielder || !enemy.isAlive() || enemy.isSpectator() || wielder.isAlliedTo(enemy)) return false;
        if (wielder instanceof EntityDragonBase dragon)
            return HumanoidTargetGoal.isEnemy(dragon, enemy) && GuardEscort.reachableTarget(dragon, enemy);
        if (wielder instanceof Player player) {
            if (CompanionRelations.protectedOwners(enemy).contains(player.getUUID())) return false;
            if (enemy instanceof Player target)
                return !target.isCreative() && player.canHarmPlayer(target) && player.getServer().isPvpAllowed();
        }
        return enemy.isAttackable();
    }

    private static boolean isIaiTarget(LivingEntity wielder, LivingEntity enemy) {
        if (!(enemy instanceof Mob mob)) return true;
        EntityType<?> type = enemy.getType();
        if (type == EntityType.VILLAGER) return false;
        if (type.is(IAI_FRIENDLY_TARGETS)) return true;
        if (enemy instanceof AbstractVillager || type.getCategory().isFriendly()
                && !(enemy instanceof Enemy || enemy instanceof NeutralMob || enemy instanceof EntityDragonBase)) {
            // MCA guards and archers are villagers. Their combat target can live in Brain memory.
            if (targets(mob, wielder) || wielder instanceof EntityDragonBase dragon && targets(mob, dragon.getOwner()))
                return true;
            // These vanilla neutrals use retaliation, ramming, or contact defence without NeutralMob.
            return type == EntityType.DOLPHIN || type == EntityType.FOX || type == EntityType.GOAT
                    || type == EntityType.LLAMA || type == EntityType.TRADER_LLAMA || type == EntityType.PANDA
                    || type == EntityType.PUFFERFISH;
        }
        return true;
    }

    private static boolean targets(Mob mob, LivingEntity victim) {
        return victim != null && (mob.getTarget() == victim
                || mob.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, victim));
    }

    private static boolean inArc(LivingEntity wielder, LivingEntity enemy, Vec3 direction, double reach, double cos) {
        Vec3 delta = enemy.position().subtract(wielder.position());
        return delta.lengthSqr() <= reach * reach && horizontal(delta).dot(direction) >= cos && wielder.hasLineOfSight(enemy);
    }

    private static Vec3 horizontal(Vec3 delta) {
        return new Vec3(delta.x, 0, delta.z).normalize();
    }

    static Vec3 incomingDirection(LivingEntity defender, DamageSource source) {
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            Vec3 center = BLAST_CENTERS.get(source);
            if (center != null) return horizontal(center.subtract(defender.position()));
        }
        if (LongswordProjectiles.isProjectile(source) && source.getDirectEntity() != null) {
            Vec3 direction = horizontal(source.getDirectEntity().getDeltaMovement()).reverse();
            if (direction.lengthSqr() > 0) return direction;
        }
        Vec3 origin = source.getSourcePosition();
        return origin == null ? Vec3.ZERO : horizontal(origin.subtract(defender.position()));
    }

    private static Vec3 forward(LivingEntity wielder) {
        return Vec3.directionFromRotation(0, wielder instanceof Player ? wielder.getYRot() : wielder.getYHeadRot());
    }

    private static DamageSource attackSource(LivingEntity wielder) {
        return wielder instanceof Player player ? wielder.damageSources().playerAttack(player) : wielder.damageSources().mobAttack(wielder);
    }

    private static double baseDamage(LivingEntity wielder, ItemStack blade) {
        double base = wielder.getAttributeValue(Attributes.ATTACK_DAMAGE);
        return wielder instanceof EntityDragonBase ? HumanoidCombat.armedDamage(base, blade) : base;
    }

    private static void weaponHit(LivingEntity wielder, ItemStack blade, LivingEntity struck) {
        wielder.setLastHurtMob(struck);
        if (wielder instanceof EntityDragonBase dragon) HumanoidCombat.applyWeaponHit(dragon, blade, struck);
        else blade.getItem().hurtEnemy(blade, struck, wielder);
    }

    public static void playerLongswordSweepVisual(Player player) {
        longswordSweepVisual(player, forward(player), player.getAttributeValue(net.minecraftforge.common.ForgeMod.ENTITY_REACH.get()));
    }

    static void longswordSweepVisual(LivingEntity wielder, Vec3 direction, double reach) {
        sweepVisual(wielder, direction, reach, LONGSWORD_HALF_ARC);
    }

    private static void sweepVisual(LivingEntity wielder, Vec3 direction, double reach, double halfArc) {
        if (!(wielder.level() instanceof ServerLevel level) || !Double.isFinite(reach) || reach <= 0) return;
        Vec3 aim = direction.horizontalDistanceSqr() < 1E-6 ? forward(wielder) : direction;
        double yaw = Math.atan2(-aim.x, aim.z);
        // A single-particle packet delivers yaw, radius and half-angle to the provider without random spread.
        level.sendParticles(ModParticles.BLADE_SWEEP.get(), wielder.getX(), wielder.getY(.55),
                wielder.getZ(), 0, yaw, reach, halfArc, 1);
    }
}
