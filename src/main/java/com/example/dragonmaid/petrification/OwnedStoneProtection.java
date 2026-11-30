package com.example.dragonmaid.petrification;

import com.example.dragonmaid.DragonMaid;
import com.github.alexthe666.iceandfire.entity.EntityStoneStatue;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Prevent IAF's pickaxe handler from destroying an owned dragon's statue. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class OwnedStoneProtection {
    private OwnedStoneProtection() {}

    /** Check the statue's synchronized trapped data, including legacy owner strings. */
    public static boolean protects(EntityStoneStatue statue) {
        EntityType<?> type = statue.getTrappedEntityType();
        if (type != IafEntityRegistry.FIRE_DRAGON.get()
                && type != IafEntityRegistry.ICE_DRAGON.get()
                && type != IafEntityRegistry.LIGHTNING_DRAGON.get()) return false;
        CompoundTag trapped = statue.getTrappedTag();
        return hasOwner(trapped, "Owner") || hasOwner(trapped, "OwnerUUID");
    }

    private static boolean hasOwner(CompoundTag data, String key) {
        return data.hasUUID(key) || data.contains(key, Tag.TAG_STRING) && !data.getString(key).isBlank();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void preventMining(AttackEntityEvent event) {
        if (event.getTarget() instanceof EntityStoneStatue statue && protects(statue)) {
            // IAF handles pickaxes in a normal-priority AttackEntityEvent listener, bypassing
            // the statue's invulnerability. Cancel before it increments cracks or removes it.
            event.setCanceled(true);
        }
    }
}
