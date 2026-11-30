package com.example.dragonmaid.advancement;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Checks current loaded entities only; neither historical forms nor stored dragons count. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class HumanoidCompanions {
    // Join events run before insertion. Defer to tick end, and coalesce a batch of chunk loads.
    private static final Map<MinecraftServer, Set<UUID>> PENDING = new WeakHashMap<>();

    private HumanoidCompanions() {}

    public static void check(ServerPlayer player) {
        var advancement = player.server.getAdvancements().getAdvancement(DragonAdvancements.TRINITY_OF_DRAGONS);
        if (advancement == null || player.getAdvancements().getOrStartProgress(advancement).isDone()) return;
        int species = 0;
        for (ServerLevel level : player.server.getAllLevels()) {
            for (var entity : level.getAllEntities()) {
                if (!(entity instanceof EntityDragonBase dragon)
                        || !player.getUUID().equals(dragon.getOwnerUUID()) || !eligible(dragon)) continue;
                if (dragon instanceof EntityFireDragon) species |= 1;
                else if (dragon instanceof EntityIceDragon) species |= 2;
                else if (dragon instanceof EntityLightningDragon) species |= 4;
                if (species == 7) {
                    DragonAdvancements.award(player, DragonAdvancements.TRINITY_OF_DRAGONS);
                    return;
                }
            }
        }
    }

    private static boolean eligible(EntityDragonBase dragon) {
        return !dragon.isRemoved() && dragon.isTame() && dragon.getOwnerUUID() != null
                && DragonForms.isHumanoid(dragon) && !DragonForms.state(dragon).dragonmaid$isExecuted()
                && (HumanoidLife.isInjured(dragon) || (dragon.isAlive() && !dragon.isModelDead()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void joined(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof EntityDragonBase dragon) || !eligible(dragon)) return;
        synchronized (PENDING) {
            PENDING.computeIfAbsent(level.getServer(), ignored -> new HashSet<>()).add(dragon.getOwnerUUID());
        }
    }

    @SubscribeEvent
    public static void finishJoins(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Set<UUID> owners;
        synchronized (PENDING) { owners = PENDING.remove(event.getServer()); }
        if (owners == null) return; // No event: no entity scan.
        for (UUID owner : owners) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(owner);
            if (player != null) check(player);
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        synchronized (PENDING) { PENDING.remove(event.getServer()); }
    }
}
