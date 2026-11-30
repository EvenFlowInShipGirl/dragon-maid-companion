package com.example.dragonmaid.recall;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.logging.LogUtils;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;

/** An explicit horn use can wake the one chunk required to resolve an interrupted transfer. */
public final class RecallHornRecovery {
    private enum Result { WAIT, IN_HORN, IN_WORLD, FAILED }
    private record Key(MinecraftServer server, UUID dragon) {}
    private record Request(ServerPlayer player, ServerLevel level, ChunkPos chunk, RecallLedger ledger,
                           RecallLedger.Transfer transfer, int deadline) {}

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final TicketType<UUID> TICKET = TicketType.create("dragonmaid_horn_recovery", Comparator.<UUID>naturalOrder());
    private static final Map<Key, Request> REQUESTS = new HashMap<>();

    private RecallHornRecovery() {}

    static boolean request(ServerPlayer player, ItemStack horn) {
        var receipt = horn.getTag().getCompound(RecallHorn.RECEIPT);
        if (!receipt.hasUUID("Dragon")) return false;
        UUID dragon = receipt.getUUID("Dragon");
        RecallLedger ledger = RecallLedger.get(player.serverLevel());
        RecallLedger.Transfer transfer = ledger.pending(dragon);
        if (transfer == null) return false;

        RecallLedger.Entry chunkEntry;
        if (transfer.before().state() == RecallLedger.State.WORLD && transfer.after().state() == RecallLedger.State.HORN
                && RecallHorn.matchesReceipt(receipt, transfer.after())) {
            chunkEntry = transfer.before();
        } else if (transfer.before().state() == RecallLedger.State.HORN && transfer.after().state() == RecallLedger.State.WORLD
                && RecallHorn.matchesReceipt(receipt, transfer.before())) {
            chunkEntry = transfer.after();
        } else return false;

        var server = player.server;
        Key key = new Key(server, dragon);
        if (REQUESTS.containsKey(key) || ledger.isReserved(dragon)) return true;
        ResourceLocation dimension = ResourceLocation.tryParse(chunkEntry.dimension());
        ServerLevel level = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (level == null || !ledger.reserveRecovery(dragon)) return false;
        ChunkPos chunk = new ChunkPos(chunkEntry.pos());
        try {
            level.getChunkSource().addRegionTicket(TICKET, chunk, 2, dragon);
            REQUESTS.put(key, new Request(player, level, chunk, ledger, transfer,
                    server.getTickCount() + RecallConfig.LOAD_TIMEOUT_TICKS.get()));
            return true;
        } catch (RuntimeException failure) {
            try { level.getChunkSource().removeRegionTicket(TICKET, chunk, 2, dragon); }
            finally { ledger.release(dragon); }
            throw failure;
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || REQUESTS.isEmpty() || event.getServer().getTickCount() % 5 != 0) return;
        var iterator = REQUESTS.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Key key = entry.getKey();
            if (key.server() != event.getServer()) continue;
            Request request = entry.getValue();
            Result result = Result.FAILED;
            if (!request.player().isRemoved()) {
                try {
                    result = resolve(key, request);
                    if (result == Result.WAIT && key.server().getTickCount() < request.deadline()) continue;
                } catch (RuntimeException failure) {
                    LOGGER.warn("Could not recover horn transfer for {}", key.dragon(), failure);
                }
            }
            iterator.remove();
            finish(key, request);
            if (!request.player().isRemoved()) request.player().displayClientMessage(Component.translatable(switch (result) {
                case IN_HORN -> "message.dragonmaid.recall.horn_recovery_ready";
                case IN_WORLD -> "message.dragonmaid.recall.horn_recovery_world";
                default -> "message.dragonmaid.recall.horn_recovery_failed";
            }), true);
        }
    }

    private static Result resolve(Key key, Request request) {
        RecallLedger ledger = request.ledger();
        RecallLedger.Transfer transfer = request.transfer();
        if (ledger.pending(key.dragon()) != transfer) return Result.FAILED;
        if (!request.level().areEntitiesLoaded(request.chunk().toLong())) return Result.WAIT;
        if (transfer.after().state() == RecallLedger.State.HORN) {
            return switch (RecallHorn.recoverCapture(request.level(), ledger, transfer)) {
                case WAIT -> Result.WAIT;
                case ROLLED_BACK -> Result.IN_WORLD;
                case READY -> {
                    ledger.commitTransfer(transfer);
                    yield Result.IN_HORN;
                }
            };
        }

        Entity target = null;
        for (ServerLevel level : key.server().getAllLevels()) {
            Entity candidate = level.getEntity(key.dragon());
            if (candidate == null || candidate.isRemoved()) continue;
            if (target != null || level != request.level() || !(candidate instanceof EntityDragonBase)
                    || !RecallTracking.matches(candidate, transfer.after())) return Result.WAIT;
            target = candidate;
        }
        if (target != null) {
            ledger.commitTransfer(transfer);
            return Result.IN_WORLD;
        }
        // Once the recorded destination's entities have loaded, the original horn can
        // reclaim its generation. Any obsolete on-disk target is rejected by the ledger.
        ledger.rollbackTransfer(transfer);
        return Result.IN_HORN;
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        REQUESTS.entrySet().removeIf(entry -> {
            if (entry.getValue().player() != event.getEntity()) return false;
            finish(entry.getKey(), entry.getValue());
            return true;
        });
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        REQUESTS.entrySet().removeIf(entry -> {
            if (entry.getKey().server() != event.getServer()) return false;
            finish(entry.getKey(), entry.getValue());
            return true;
        });
    }

    private static void finish(Key key, Request request) {
        try { request.level().getChunkSource().removeRegionTicket(TICKET, request.chunk(), 2, key.dragon()); }
        finally { request.ledger().release(key.dragon()); }
    }
}
