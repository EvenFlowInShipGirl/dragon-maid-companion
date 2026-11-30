package com.example.dragonmaid.advancement;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Player milestones use vanilla persistent advancement progress and one-time rewards. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class DragonAdvancements {
    public static final ResourceLocation WELCOME = id("root");
    public static final ResourceLocation CLOSER_COMPANION = id("closer_companion");
    public static final ResourceLocation MAID_FOR_HUNTING = id("maid_for_hunting");
    public static final ResourceLocation TRINITY_OF_DRAGONS = id("trinity_of_dragons");
    private static final String CRITERION = "completed";
    private record Hit(UUID dragon, UUID owner, long time) {}
    // Only actual monster hits are recorded; no entity tick scans or saved mob data.
    private static final Map<LivingEntity, Hit> RECENT_HITS = new WeakHashMap<>();

    private DragonAdvancements() {}

    private static ResourceLocation id(String path) { return new ResourceLocation(DragonMaid.MODID, path); }

    public static void award(ServerPlayer player, ResourceLocation id) {
        var advancement = player.server.getAdvancements().getAdvancement(id);
        if (advancement != null && !player.getAdvancements().getOrStartProgress(advancement).isDone()) {
            player.getAdvancements().award(advancement, CRITERION);
        }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var welcome = player.server.getAdvancements().getAdvancement(WELCOME);
            boolean firstJoin = welcome != null && !player.getAdvancements().getOrStartProgress(welcome).isDone();
            award(player, WELCOME);
            if (firstJoin && com.example.dragonmaid.DragonMaidConfig.GIVE_STARTER_GUIDE.get()) {
                var guide = com.example.dragonmaid.item.ModItems.DRAGON_MAID_GUIDE.get().getDefaultInstance();
                if (!player.getInventory().add(guide)) player.drop(guide, false);
            }
            HumanoidCompanions.check(player);
        }
    }

    private static boolean eligible(EntityDragonBase dragon) {
        return dragon.isTame() && dragon.getOwnerUUID() != null && DragonForms.isHumanoid(dragon);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damaged(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level) || event.getAmount() <= 0
                || victim.getType().getCategory() != MobCategory.MONSTER) return;
        var attacker = event.getSource().getEntity();
        if (attacker instanceof EntityDragonBase dragon && eligible(dragon)) {
            RECENT_HITS.put(victim, new Hit(dragon.getUUID(), dragon.getOwnerUUID(), level.getGameTime()));
        } else if (attacker != null) {
            RECENT_HITS.remove(victim); // A later attacker owns its own kill; never credit the earlier dragon.
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) return;
        Hit hit = RECENT_HITS.remove(victim);
        if (victim.getType().getCategory() != MobCategory.MONSTER) return;
        UUID owner = null;
        var attacker = event.getSource().getEntity();
        if (attacker instanceof EntityDragonBase dragon && eligible(dragon)) {
            owner = dragon.getOwnerUUID();
        } else if (attacker == null && event.getSource().is(DamageTypes.ON_FIRE) && hit != null
                && level.getGameTime() - hit.time >= 0 && level.getGameTime() - hit.time <= 100
                && victim.getLastHurtByMob() != null && victim.getLastHurtByMob().getUUID().equals(hit.dragon)) {
            // Burning has no source entity. Preserve a recent human attack's owner and form,
            // even if the dragon changed form afterward; match vanilla's mob credit window.
            owner = hit.owner;
        }
        if (owner != null) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
            if (player != null) award(player, MAID_FOR_HUNTING);
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { RECENT_HITS.clear(); }
}
