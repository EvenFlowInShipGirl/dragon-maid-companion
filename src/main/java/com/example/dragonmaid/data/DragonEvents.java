package com.example.dragonmaid.data;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.DragonMaidConfig;
import com.github.alexthe666.iceandfire.api.event.GenericGriefEvent;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class DragonEvents {
    private static final String LAST_MOLT = "DragonMaidLastGrowthDay";
    private record OwnerDamage(long time, UUID attacker) {}
    private static final Map<Player, OwnerDamage> OWNER_DAMAGE = new WeakHashMap<>();
    private DragonEvents() {}

    @SubscribeEvent public static void mount(EntityMountEvent event) {
        if (!event.getLevel().isClientSide && event.isMounting() && event.getEntityMounting() instanceof Player player
                && event.getEntityBeingMounted() instanceof EntityDragonBase dragon && DragonForms.isHumanoid(dragon)
                && (dragon.isVehicle()
                || !(player.isHolding(Items.SADDLE) || HumanoidGroundMount.isRestoringRider(player, dragon))
                || !HumanoidGroundMount.eligible(dragon, player))) event.setCanceled(true);
    }

    @SubscribeEvent public static void grief(GenericGriefEvent event) {
        if (DragonForms.isHumanoid(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent public static void join(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof EntityDragonBase dragon) {
            if (!dragon.getPersistentData().contains(LAST_MOLT))
                dragon.getPersistentData().putInt(LAST_MOLT, dragon.getAgeInDays());
            CompanionGrowth.refresh(dragon);
            com.example.dragonmaid.combat.BondRescueGoal.syncWeakness(dragon);
        }
    }

    @SubscribeEvent public static void tick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof EntityDragonBase dragon) || dragon.level().isClientSide) return;
        com.example.dragonmaid.combat.BondRescueGoal.syncWeakness(dragon);
        com.example.dragonmaid.inventory.DragonBagPickupGoal.livingTick(dragon);
        com.example.dragonmaid.inventory.DragonBagFeeding.tick(dragon);
        if (dragon.tickCount % 20 == 0) {
            CompanionGrowth.check(dragon);
            updateMolting(dragon);
        }
        // IAF marks ordered-to-sit dragons immobile, so vanilla skips the goal selector.
        // Keep seated forge work on the existing entity tick; standing work stays in HumanoidGoal.
        if (DragonForms.isHumanoid(dragon) && dragon.getCommand() == 1 && dragon.isOrderedToSit())
            com.example.dragonmaid.compat.HumanoidForge.tryWork(dragon);
        if (dragon.isModelDead() || !dragon.isAlive()) return;
        if (dragon.isTame() && !DragonForms.state(dragon).dragonmaid$isLifeTracked())
            DragonForms.state(dragon).dragonmaid$setLifeTracked(true);
        if (!dragon.isTame() || !(dragon.getOwner() instanceof Player owner)
                || owner.level() != dragon.level()) return;
        CompanionAffinity.tickTogether(dragon, owner);
        com.example.dragonmaid.combat.CompanionDefense.tick(dragon);
        if (!DragonForms.unlocked(dragon)) return;
        OwnerDamage damage = OWNER_DAMAGE.get(owner);
        if (damage != null && dragon.level().getGameTime() - damage.time >= 0
                && dragon.level().getGameTime() - damage.time <= 100) {
            var source = damage.attacker == null ? null : ((ServerLevel)dragon.level()).getEntity(damage.attacker);
            DragonForms.state(dragon).dragonmaid$wakeForOwnerDamage(damage.time,
                    source instanceof LivingEntity attacker ? attacker : null);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void ownerDamaged(LivingDamageEvent event) {
        if (event.getEntity() instanceof Player player && !player.level().isClientSide && event.getAmount() > 0)
            recordOwnerDamage(player, event.getSource());
    }

    /** Affinity can recover before the dragon processes this tick's owner damage. */
    static void consumePendingOwnerDamage(EntityDragonBase dragon) {
        if (!(dragon.getOwner() instanceof Player owner)) return;
        var state = DragonForms.state(dragon);
        state.dragonmaid$ignoreOwnerHurtMemory(owner);
        OwnerDamage pending = OWNER_DAMAGE.get(owner);
        if (pending != null) state.dragonmaid$wakeForOwnerDamage(pending.time(), null);
    }

    public static void recordOwnerDamage(Player player, net.minecraft.world.damagesource.DamageSource source) {
        if (player.level().isClientSide) return;
        OWNER_DAMAGE.put(player, new OwnerDamage(player.level().getGameTime(),
                source.getEntity() instanceof LivingEntity attacker ? attacker.getUUID() : null));
    }

    public static void updateMolting(EntityDragonBase dragon) {
        int age = dragon.getAgeInDays();
        var data = dragon.getPersistentData();
        int previous = data.contains(LAST_MOLT) ? data.getInt(LAST_MOLT) : age;
        data.putInt(LAST_MOLT, Math.max(previous, age));
        int fullGrowth = com.example.dragonmaid.config.CompanionBalanceConfig.values().fullGrowthDays();
        if (!CompanionGrowth.owned(dragon) || !dragon.isAlive() || dragon.isModelDead()
                || age <= fullGrowth || age <= previous) return;
        long days = age - (long) Math.max(fullGrowth, previous);
        // Bound abnormal age jumps caused by commands/edited saves; ordinary growth drops once per day.
        int scales = CompanionGrowth.scales(days, DragonMaidConfig.MATURE_SCALES.get(),
                com.example.dragonmaid.config.CompanionBalanceConfig.values().scaleChance(), dragon.getRandom());
        if (scales > 0) {
            ItemStack shed = new ItemStack(dragon.getVariantScale(dragon.getVariant()), scales);
            ItemStack excess = com.example.dragonmaid.accessory.DragonStorage.insert(dragon, shed);
            if (!excess.isEmpty()) dragon.spawnAtLocation(excess);
        }
    }
}
