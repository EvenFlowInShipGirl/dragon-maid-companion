package com.example.dragonmaid.mixin;

import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityPersistentStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PersistentEntitySectionManager.class)
public interface RecallEntityManagerAccessor {
    @Invoker("storeChunkSections") boolean dragonmaid$storeChunk(long chunk, Consumer<Entity> consumer);
    @Accessor("permanentStorage") EntityPersistentStorage<Entity> dragonmaid$permanentStorage();
}
