package com.example.dragonmaid.item;

import com.example.dragonmaid.DragonMaid;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Death identities only. Unloaded and horn-stored dragons remain bound without background scans. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class GemBindingDeaths extends SavedData {
    private final Set<UUID> dead = new HashSet<>();
    public static GemBindingDeaths get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(GemBindingDeaths::load,
                GemBindingDeaths::new, "dragonmaid_gem_deaths");
    }
    private static GemBindingDeaths load(CompoundTag tag) {
        var data = new GemBindingDeaths();
        for (Tag entry : tag.getList("Dead", Tag.TAG_COMPOUND)) {
            var value = (CompoundTag)entry;
            if (value.hasUUID("Id")) data.dead.add(value.getUUID("Id"));
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag) {
        var list = new ListTag();
        for (UUID id : dead) { var entry = new CompoundTag(); entry.putUUID("Id", id); list.add(entry); }
        tag.put("Dead", list);
        return tag;
    }
    public boolean contains(UUID id) { return dead.contains(id); }
    public static void markDead(EntityDragonBase dragon) {
        if (!(dragon.level() instanceof ServerLevel level) || !dragon.isTame()) return;
        var data = get(level);
        if (!data.dead.add(dragon.getUUID())) return;
        data.setDirty();
        for (var player : level.getServer().getPlayerList().getPlayers()) {
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                var stack = player.getInventory().getItem(i);
                if (stack.getItem() instanceof TrinityDragonGemItem) TrinityDragonGemItem.clearDeadBinding(stack, level);
            }
            player.containerMenu.broadcastChanges();
        }
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.getEntity() instanceof EntityDragonBase dragon && !event.isCanceled()
                && !com.example.dragonmaid.data.HumanoidLife.isInjured(dragon)) markDead(dragon);
    }
}
