package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.animation.TailSweepState;
import com.example.dragonmaid.network.DragonNetwork;
import com.example.dragonmaid.network.TailSweepMessage;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import java.util.Map;
import java.util.WeakHashMap;

/** Start/cancel snapshots only. Late trackers use the original server clock, never replay frame zero. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class TailSweepSync {
    private static final Map<EntityDragonBase, TailSweepState> STATES = new WeakHashMap<>();
    private static long nextRound;

    private TailSweepSync() {}

    public static boolean isRunning(EntityDragonBase dragon) {
        TailSweepState state = STATES.get(dragon);
        return state != null && state.running(dragon.level().getGameTime());
    }

    public static boolean isBusy(EntityDragonBase dragon) {
        TailSweepState state = STATES.get(dragon);
        return state != null && state.cancelledAt() < 0
                && dragon.level().getGameTime() >= state.startedAt()
                && dragon.level().getGameTime() < state.startedAt() + state.duration() + TailSweepState.FADE_TICKS;
    }

    public static TailSweepState begin(EntityDragonBase dragon, float yaw) {
        return begin(dragon, yaw, false);
    }

    public static TailSweepState begin(EntityDragonBase dragon, float yaw, boolean armed) {
        return begin(dragon, yaw, armed ? 5 : DragonCombatAccessories.wild(dragon) ? 3 : 1);
    }

    static TailSweepState begin(EntityDragonBase dragon, float yaw, int motion) {
        TailSweepState state = new TailSweepState(++nextRound, motion, dragon.level().getGameTime(), yaw, -1);
        STATES.put(dragon, state);
        send(dragon, state);
        return state;
    }

    public static void cancel(EntityDragonBase dragon) {
        TailSweepState previous = STATES.get(dragon);
        if (previous == null || previous.cancelledAt() >= 0
                || dragon.level().getGameTime() >= previous.startedAt() + previous.duration() + TailSweepState.FADE_TICKS) return;
        TailSweepState state = new TailSweepState(previous.round(), previous.revision() + 1,
                previous.startedAt(), previous.yaw(), dragon.level().getGameTime());
        STATES.put(dragon, state);
        send(dragon, state);
    }

    private static void send(EntityDragonBase dragon, TailSweepState state) {
        if (!dragon.level().isClientSide)
            DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon), packet(dragon, state));
    }

    private static TailSweepMessage packet(EntityDragonBase dragon, TailSweepState state) {
        return new TailSweepMessage(dragon.level().dimension().location(), dragon.getId(), dragon.getUUID(), state);
    }

    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !(event.getTarget() instanceof EntityDragonBase dragon)) return;
        TailSweepState state = STATES.get(dragon);
        if (state != null && state.cancelledAt() < 0
                && dragon.level().getGameTime() < state.startedAt() + state.duration() + TailSweepState.FADE_TICKS)
            DragonNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet(dragon, state));
    }

    @SubscribeEvent public static void leaving(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof EntityDragonBase dragon)
            STATES.remove(dragon);
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { STATES.clear(); }
}
