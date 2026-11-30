package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The independent shield slot borrows the vanilla living-entity use clock and synced hand flags. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class DragonShield {
    public interface Holder { DragonShield dragonmaid$shield(); }
    private static final int HOLD = 18, RECOVER = 40;
    private static final int LONGSWORD_FOLLOW_THROUGH = 3;
    private static final int SHIELD_WINDUP = 5;
    private static final int RANGED_WINDOW = 60;
    private long started, nextRaise, shieldDisabledUntil, longswordRecoveryEndsAt;
    private long lastRangedHit = -RANGED_WINDOW, rangedPressureUntil, nextRangedRaise;
    private boolean guarding, starting;
    private boolean rangedGuard, riderGuard;
    private InteractionHand guardHand = InteractionHand.OFF_HAND;

    public static DragonShield of(EntityDragonBase dragon) { return ((Holder) dragon).dragonmaid$shield(); }
    public static boolean hasGuardEquipment(EntityDragonBase dragon) {
        // The client knows the actual equipped stacks, while the server owns the unlocked level.
        return DragonHands.accepts(DragonHands.OFF, DragonHands.offHand(dragon))
                || dragon instanceof EntityLightningDragon && SpecialWeapons.isLongsword(DragonHands.availableMainHand(dragon));
    }

    public static boolean isRaised(EntityDragonBase dragon) {
        return dragon.isUsingItem() && dragon.getUsedItemHand() == InteractionHand.OFF_HAND
                && DragonForms.isHumanoid(dragon) && !dragon.isModelDead()
                && DragonHands.accepts(DragonHands.OFF, DragonHands.offHand(dragon));
    }

    /** During actual use only. getItemBySlot(OFFHAND) and getOffhandItem() still expose IAF's banner. */
    public boolean usesOffhand(EntityDragonBase dragon) {
        return starting && guardHand == InteractionHand.OFF_HAND || ((dragon.level().isClientSide || guarding)
                && dragon.isUsingItem() && dragon.getUsedItemHand() == InteractionHand.OFF_HAND
                && DragonForms.isHumanoid(dragon));
    }
    public boolean usesMainHand(EntityDragonBase dragon) {
        return starting && guardHand == InteractionHand.MAIN_HAND || (dragon.level().isClientSide || guarding)
                && dragon.isUsingItem() && dragon.getUsedItemHand() == InteractionHand.MAIN_HAND
                && SpecialWeapons.isLongsword(DragonHands.availableMainHand(dragon)) && DragonForms.isHumanoid(dragon);
    }

    public boolean longswordRaised(EntityDragonBase dragon) {
        return guarding && guardHand == InteractionHand.MAIN_HAND && usesMainHand(dragon)
                && !longswordRecovering(dragon)
                && dragon.getUseItem() == DragonHands.availableMainHand(dragon)
                && SpecialWeapons.canFallbackToLongsword(dragon, hasUsableShield(dragon));
    }

    boolean longswordRecovering(EntityDragonBase dragon) {
        return dragon.level().getGameTime() < longswordRecoveryEndsAt;
    }

    void beginLongswordRecovery(EntityDragonBase dragon, int ticks) {
        if (ticks <= 0) return;
        longswordRecoveryEndsAt = dragon.level().getGameTime() + ticks;
        lower(dragon);
    }

    private boolean hasUsableShield(EntityDragonBase dragon) {
        return dragon.level().getGameTime() >= shieldDisabledUntil
                && DragonHands.accepts(DragonHands.OFF, DragonHands.offHand(dragon));
    }

    private boolean validUse(EntityDragonBase dragon) {
        return guardHand == InteractionHand.MAIN_HAND ? longswordRaised(dragon)
                : isRaised(dragon) && DragonHands.offHand(dragon) == dragon.getUseItem();
    }

    private int holdTicks(EntityDragonBase dragon) {
        if (guardHand == InteractionHand.OFF_HAND) return HOLD;
        return LongswordParry.windupTicks() + LongswordParry.windowTicks(dragon.getUseItem()) + LONGSWORD_FOLLOW_THROUGH;
    }

    public boolean guarding() { return guarding; }

    public boolean riderGuarding() { return guarding && riderGuard; }

    public boolean autonomousLongswordGuard() { return guarding && !riderGuard && guardHand == InteractionHand.MAIN_HAND; }

    boolean raiseForRider(EntityDragonBase dragon) {
        boolean shield = hasUsableShield(dragon);
        if (dragon.isUsingItem()
                || !DragonHands.unlocked(DragonForms.state(dragon).dragonmaid$getKnowledgeLevel())
                || !shield && !SpecialWeapons.canFallbackToLongsword(dragon, false)) return false;
        riderGuard = raise(dragon, shield ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        return riderGuard;
    }

    private boolean validRiderGuard(EntityDragonBase dragon) {
        return dragon.getControllingPassenger() instanceof Player rider && HumanoidFlight.validRider(dragon, rider)
                && HumanoidFlight.emptyHands(rider) && HumanoidFlight.of(dragon).wantsGuard();
    }

    void recordRangedHit(long now) {
        if (now - lastRangedHit < RANGED_WINDOW) rangedPressureUntil = now + RANGED_WINDOW;
        lastRangedHit = now;
    }

    void forgetRangedPressure() {
        lastRangedHit = -RANGED_WINDOW;
        rangedPressureUntil = 0;
    }

    boolean defendWhileApproaching(EntityDragonBase dragon, double distance, double meleeReach) {
        long now = dragon.level().getGameTime();
        if (distance <= meleeReach || now >= rangedPressureUntil || !SpecialWeapons.wingGuard(dragon)
                || !SpecialWeapons.canFallbackToLongsword(dragon, hasUsableShield(dragon))
                || longswordRecovering(dragon) || dragon.isVehicle()) {
            if (rangedGuard) lower(dragon);
            return false;
        }
        if (guarding) {
            if (!longswordRaised(dragon)) return false;
            rangedGuard = true;
            return true;
        }
        if (now < nextRangedRaise || dragon.isUsingItem()) return false;
        rangedGuard = raise(dragon, InteractionHand.MAIN_HAND);
        if (!rangedGuard) nextRangedRaise = now + RECOVER;
        return rangedGuard;
    }

    public boolean canDefend(EntityDragonBase dragon, LivingEntity target, boolean visible, double distance) {
        if (!visible || distance > 8 || !dragon.isTame() || dragon.isNoAi() || !dragon.isAlive()
                || dragon.isVehicle() || !hasUsableShield(dragon)
                && (longswordRecovering(dragon) || !SpecialWeapons.canFallbackToLongsword(dragon, false))
                || DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() < 2) return false;
        long now = dragon.level().getGameTime();
        return guarding ? validUse(dragon) && now - started < holdTicks(dragon)
                : now >= nextRaise && !dragon.isUsingItem() && target.isAlive();
    }

    public boolean raise(EntityDragonBase dragon) {
        if (guarding) return true;
        if (raise(dragon, hasUsableShield(dragon) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND)) return true;
        nextRaise = dragon.level().getGameTime() + RECOVER;
        return false;
    }

    private boolean raise(EntityDragonBase dragon, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && longswordRecovering(dragon)) return false;
        guardHand = hand;
        starting = true;
        try {
            dragon.startUsingItem(guardHand);
        } finally { starting = false; }
        long now = dragon.level().getGameTime();
        guarding = true;
        if (!validUse(dragon)) {
            guarding = false;
            return false;
        }
        if (guardHand == InteractionHand.MAIN_HAND) BladeMotion.begin(dragon, BladeMotion.LONG_GUARD);
        started = now;
        return true;
    }

    public void lower(EntityDragonBase dragon) {
        if (!guarding) return;
        if (dragon.isUsingItem() && dragon.getUsedItemHand() == guardHand) dragon.stopUsingItem();
        guarding = false;
        if (guardHand == InteractionHand.MAIN_HAND && BladeMotion.isGuard(dragon)) {
            boolean finishingRiposte = riderGuard && DragonForms.state(dragon).dragonmaid$getAction() == BladeMotion.LONG_RIPOSTE
                    && BladeMotion.age(dragon) < BladeMotion.RIPOSTE_TICKS;
            if (!finishingRiposte) BladeMotion.begin(dragon, BladeMotion.LONG_EXIT);
        }
        if (!rangedGuard && !riderGuard) nextRaise = dragon.level().getGameTime() + RECOVER;
        rangedGuard = riderGuard = false;
    }

    public static void disable(EntityDragonBase dragon) {
        disable(dragon, 100);
    }

    public static void disable(EntityDragonBase dragon, int ticks) {
        DragonShield shield = of(dragon);
        if (dragon.level().isClientSide || !shield.guarding || !isRaised(dragon)) return;
        shield.lower(dragon);
        long now = dragon.level().getGameTime();
        shield.shieldDisabledUntil = now + ticks;
        shield.nextRaise = now;
        dragon.level().broadcastEntityEvent(dragon, (byte) 30);
    }

    public boolean pastWindup(EntityDragonBase dragon) {
        return guarding && dragon.level().getGameTime() - started >= SHIELD_WINDUP;
    }

    /** A seated or NoAI dragon may stop ticking its goals entirely. */
    public void releaseIfInterrupted(EntityDragonBase dragon) {
        if (dragon.level().isClientSide || !guarding) return;
        if (!validUse(dragon) || !dragon.isAlive() || dragon.isNoAi() || dragon.isSleeping()
                || dragon.isPassenger()
                || !DragonHands.unlocked(DragonForms.state(dragon).dragonmaid$getKnowledgeLevel())
                || !(riderGuard ? validRiderGuard(dragon) : validAutonomousGuard(dragon))) lower(dragon);
    }

    private boolean validAutonomousGuard(EntityDragonBase dragon) {
        if (dragon.isVehicle() || dragon.getCommand() == 1 || dragon.getTarget() == null || !dragon.getTarget().isAlive())
            return false;
        long now = dragon.level().getGameTime();
        return rangedGuard ? now < rangedPressureUntil && SpecialWeapons.wingGuard(dragon)
                : now - started < holdTicks(dragon);
    }

    // A pack may explicitly mark a plain item as a shield. Give such items a use
    // duration while this AI starts them, before other mods handle/cancel the event.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void startTaggedShield(LivingEntityUseItemEvent.Start event) {
        if (event.getDuration() == 0 && event.getEntity() instanceof EntityDragonBase dragon
                && of(dragon).starting && event.getItem() == DragonHands.offHand(dragon))
            event.setDuration(72000);
    }
}
