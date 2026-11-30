package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.animation.BreathState;
import com.example.dragonmaid.network.BreathAnimationMessage;
import com.example.dragonmaid.network.BreathForecastMessage;
import com.example.dragonmaid.network.DragonNetwork;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import java.util.Map;
import java.util.WeakHashMap;

/** Event-driven snapshots, one packet at most per combat tick; no particle/tick broadcast. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class BreathAnimationSync {
    private static final Map<EntityDragonBase, Entry> STATES = new WeakHashMap<>();
    private static long nextRound;
    private static final class Entry {
        BreathState.Round round;
        int sentRevision;
        int forecastRevision, sentForecastRevision, forecastSequence, soundedSequence;
        long forecastAt = -1;
        boolean forecastValid;
        Entry(BreathState.Round round) { this.round = round; }
    }
    private BreathAnimationSync() {}
    public static void beginTick(EntityDragonBase dragon) {
        var entry = STATES.get(dragon);
        if (entry != null) entry.forecastValid = false;
    }
    public static void forecast(EntityDragonBase dragon, int ticksUntilFire) {
        var entry = STATES.get(dragon);
        if (entry == null || !entry.round.state().running() || ticksUntilFire <= 0 || ticksUntilFire > 6) return;
        // Fire/ice first eyes follow preparation itself; only later shots need a short blink forecast.
        if (!entry.round.state().lightning() && entry.round.state().firstAt() < 0) return;
        long at = dragon.level().getGameTime() + ticksUntilFire;
        int sequence = entry.round.state().sequence() + 1;
        entry.forecastValid = true;
        if (entry.forecastAt == at && entry.forecastSequence == sequence) return;
        entry.forecastAt = at; entry.forecastSequence = sequence; entry.forecastRevision++;
    }
    public static void begin(EntityDragonBase dragon, int ticks, boolean lightning) {
        begin(dragon, ticks, lightning, false);
    }
    public static void begin(EntityDragonBase dragon, int ticks, boolean lightning, boolean melee) {
        if (TailSweepSync.isBusy(dragon)) return;
        var entry = STATES.get(dragon);
        if (entry == null || !entry.round.state().running())
            STATES.put(dragon, new Entry(new BreathState.Round(++nextRound, dragon.level().getGameTime(), ticks, lightning, melee)));
    }
    public static void phase(EntityDragonBase dragon, int phase) {
        updatePhase(dragon, phase);
    }
    static boolean activate(EntityDragonBase dragon) {
        return updatePhase(dragon, BreathState.ACTIVE);
    }
    private static boolean updatePhase(EntityDragonBase dragon, int phase) {
        var entry = STATES.get(dragon);
        if (entry == null) return false;
        var before = entry.round.state();
        entry.round.phase(phase, dragon.level().getGameTime());
        return entry.round.state() != before;
    }
    public static void preparationRemaining(EntityDragonBase dragon, int remaining) {
        var entry = STATES.get(dragon);
        if (entry != null) entry.round.preparationRemaining(remaining, dragon.level().getGameTime());
    }
    public static void shot(EntityDragonBase dragon, int type) {
        var entry = STATES.get(dragon);
        if (entry != null) entry.round.shot(type, dragon.level().getGameTime());
    }
    public static void flush(EntityDragonBase dragon) {
        var entry = STATES.get(dragon);
        if (entry == null) return;
        var state = entry.round.state();
        if ((!entry.forecastValid || !state.running() || state.sequence() >= entry.forecastSequence) && entry.forecastAt >= 0) {
            entry.forecastAt = -1; entry.forecastRevision++;
        }
        if (!state.lightning() && state.sequence() > entry.soundedSequence) {
            entry.soundedSequence = state.sequence();
            if (state.shotAt() == dragon.level().getGameTime())
                dragon.playSound(net.minecraft.sounds.SoundEvents.BLAZE_SHOOT, 1.5F, 0.95F + dragon.getRandom().nextFloat() * 0.1F);
        }
        if (entry.sentRevision != state.revision()) {
            entry.sentRevision = state.revision();
            DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon), packet(dragon, entry));
        }
        if (entry.sentForecastRevision != entry.forecastRevision) {
            entry.sentForecastRevision = entry.forecastRevision;
            DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon), forecastPacket(dragon, entry));
        }
    }
    private static BreathForecastMessage forecastPacket(EntityDragonBase dragon, Entry entry) {
        return new BreathForecastMessage(dragon.level().dimension().location(), dragon.getId(), dragon.getUUID(),
                entry.round.state().round(), entry.forecastRevision, entry.forecastSequence, entry.forecastAt);
    }
    private static BreathAnimationMessage packet(EntityDragonBase dragon, Entry entry) {
        return new BreathAnimationMessage(dragon.level().dimension().location(), dragon.getId(), dragon.getUUID(), entry.round.state());
    }
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof EntityDragonBase dragon) {
            var entry = STATES.get(dragon);
            if (entry != null) {
                DragonNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet(dragon, entry));
                if (entry.forecastAt > dragon.level().getGameTime())
                    DragonNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), forecastPacket(dragon, entry));
            }
        }
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { STATES.clear(); }
}
