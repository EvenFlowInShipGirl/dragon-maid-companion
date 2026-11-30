package com.example.dragonmaid.network;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.PacketDistributor;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Server-issued, single-use prompts. Client confirmation alone never authorizes an execution. */
public final class ExecutionConfirmation {
    private record Pending(UUID dragon, ResourceKey<Level> dimension, UUID token, long expires) {}
    private static final Map<ServerPlayer, Pending> PENDING = new WeakHashMap<>();
    private ExecutionConfirmation() {}

    private static boolean canExecute(ServerPlayer player, EntityDragonBase dragon) {
        return player.isAlive() && !player.isSpectator() && player.mayBuild()
                && !dragon.isRemoved() && dragon.level() == player.level() && dragon.isOwnedBy(player)
                && HumanoidLife.isInjured(dragon) && dragon.getHealth() == 0.0F
                && player.getMainHandItem().is(HumanoidLife.EXECUTION_TOOLS)
                && dragon.getBoundingBox().inflate(6).contains(player.getEyePosition())
                && player.hasLineOfSight(dragon);
    }

    public static void request(ServerPlayer player, EntityDragonBase dragon) {
        if (!canExecute(player, dragon)) return;
        Pending pending = new Pending(dragon.getUUID(), player.level().dimension(), UUID.randomUUID(),
                player.level().getGameTime() + 600);
        PENDING.put(player, pending);
        DragonNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new ExecutionPromptMessage(pending.dragon, pending.token, dragon.getName()));
    }

    public static void respond(ServerPlayer player, UUID token, boolean confirmed) {
        Pending pending = PENDING.get(player);
        if (pending == null || !pending.token.equals(token)) return;
        PENDING.remove(player); // Cancel, duplicate replies and failed revalidation cannot be replayed.
        if (!confirmed) return;
        if (!pending.dimension.equals(player.level().dimension()) || player.level().getGameTime() > pending.expires
                || !(player.serverLevel().getEntity(pending.dragon) instanceof EntityDragonBase dragon)
                || !canExecute(player, dragon)) {
            player.displayClientMessage(Component.translatable("message.dragonmaid.execution_expired"), true);
            return;
        }
        DragonForms.state(dragon).dragonmaid$setExecuted(true);
        dragon.setHealth(0);
        dragon.setInSittingPose(false);
        dragon.setBreathingFire(false);
        dragon.setTarget(null);
        DragonForms.state(dragon).dragonmaid$setAction(0);
        player.displayClientMessage(Component.translatable("message.dragonmaid.executed"), true);
    }
}
