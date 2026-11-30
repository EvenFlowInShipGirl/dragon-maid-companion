package com.example.dragonmaid.command;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/** Owner preference, saved by Forge across logout/death. Explicit recalls never consult it. */
public final class CompanionTeleport {
    private static final String KEY = "DragonMaidDisableAutoTeleport";
    private CompanionTeleport() {}
    public static boolean enabled(Player player) {
        return !player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(KEY);
    }
    public static boolean allowed(EntityDragonBase dragon) {
        return !(dragon.getOwner() instanceof Player player) || enabled(player);
    }
    public static void set(Player player, boolean enabled) {
        CompoundTag data=player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if(enabled)data.remove(KEY);else data.putBoolean(KEY,true);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG,data);
    }
}
