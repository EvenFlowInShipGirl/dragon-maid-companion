package com.example.dragonmaid.recall;

import com.example.dragonmaid.mixin.RecallEntityManagerAccessor;
import com.example.dragonmaid.mixin.RecallServerLevelAccessor;
import com.example.dragonmaid.mixin.RecallEntityStorageAccessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;

/** Critical transfer barrier: persist only the target entity chunk, never save the whole world. */
public final class RecallPersistence {
    private RecallPersistence() {}
    public static void saveEntityChunk(ServerLevel level, ChunkPos chunk) {
        var manager = (RecallEntityManagerAccessor)((RecallServerLevelAccessor)level).dragonmaid$entityManager();
        if (!manager.dragonmaid$storeChunk(chunk.toLong(), ignored -> {}))
            throw new IllegalStateException("Recall destination entities are not loaded yet");
        manager.dragonmaid$permanentStorage().flush(true);
    }
    static void checkpoint(ServerLevel storageLevel, RecallLedger.Entry entry) {
        ServerLevel target = storageLevel.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                new ResourceLocation(entry.dimension())));
        if (target == null) throw new IllegalStateException("Recall destination dimension is missing");
        Entity entity = target.getEntity(entry.holder());
        if (entity == null || !RecallTracking.matches(entity, entry))
            throw new IllegalStateException("Recall destination entity is not authoritative");
        saveEntityChunk(target, entity.chunkPosition());
        var manager = (RecallEntityManagerAccessor)((RecallServerLevelAccessor)target).dragonmaid$entityManager();
        var storage = (RecallEntityStorageAccessor)manager.dragonmaid$permanentStorage();
        var saved = storage.dragonmaid$entityWorker().loadAsync(entity.chunkPosition()).join()
                .orElseThrow(() -> new IllegalStateException("Recall destination entity chunk was not saved"));
        for (net.minecraft.nbt.Tag value : saved.getList("Entities", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            net.minecraft.nbt.CompoundTag tag = (net.minecraft.nbt.CompoundTag)value;
            if (tag.hasUUID("UUID") && tag.getUUID("UUID").equals(entry.holder()) && RecallTracking.matches(tag, entry)) return;
        }
        throw new IllegalStateException("Recall destination generation was not saved");
    }
}
