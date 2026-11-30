package com.example.dragonmaid.data;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;

/** Like a tame animal death message, announce a newly injured dragon to its online owner. */
public final class InjuryAnnouncement {
    private InjuryAnnouncement() {}

    public static void notifyOwner(EntityDragonBase dragon) {
        if (!(dragon.level() instanceof ServerLevel level) || dragon.getOwnerUUID() == null
                || !level.getGameRules().getBoolean(GameRules.RULE_SHOWDEATHMESSAGES)) return;
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(dragon.getOwnerUUID());
        if (owner == null) return;
        BlockPos position = dragon.blockPosition();
        owner.sendSystemMessage(Component.translatable("message.dragonmaid.dragon_injured",
                dragon.getDisplayName(), Component.translatable(level.dimension().location().toLanguageKey("dimension")),
                position.getX(), position.getY(), position.getZ()));
    }
}
