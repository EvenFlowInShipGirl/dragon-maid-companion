package com.example.dragonmaid.client;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.*;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.entity.*;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.*;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.ticks.*;

/** A render-only world: no chunks, world events, networking, entity ticking or background tasks. */
final class StarterPreviewLevel extends Level {
    private final Scoreboard scores=new Scoreboard();
    private final RecipeManager recipes=new RecipeManager();
    private final LevelEntityGetter<Entity> entities=new LevelEntityGetterAdapter<>(new EntityLookup<>(),new EntitySectionStorage<>(Entity.class,key->Visibility.HIDDEN));
    private final ChunkSource chunks=new ChunkSource(){
        private final LevelLightEngine light=new LevelLightEngine(this,false,false);
        public ChunkAccess getChunk(int x,int z,net.minecraft.world.level.chunk.ChunkStatus status,boolean create){return null;}
        public void tick(BooleanSupplier time,boolean spawn){}
        public String gatherStats(){return "Dragon Maid preview";}
        public int getLoadedChunksCount(){return 0;}
        public LevelLightEngine getLightEngine(){return light;}
        public BlockGetter getLevel(){return StarterPreviewLevel.this;}
    };
    StarterPreviewLevel(RegistryAccess registry){
        super(new ClientLevel.ClientLevelData(Difficulty.NORMAL,false,false),Level.OVERWORLD,registry,
                registry.registryOrThrow(Registries.DIMENSION_TYPE).getHolderOrThrow(BuiltinDimensionTypes.OVERWORLD),
                ()->InactiveProfiler.INSTANCE,true,false,0,0);
    }
    @Override public BlockState getBlockState(BlockPos pos){return Blocks.AIR.defaultBlockState();}
    @Override public FluidState getFluidState(BlockPos pos){return Fluids.EMPTY.defaultFluidState();}
    @Override public ChunkSource getChunkSource(){return chunks;}
    @Override public List<? extends Player> players(){return List.of();}
    @Override public void sendBlockUpdated(BlockPos p,BlockState a,BlockState b,int flags){}
    @Override public void playSeededSound(Player p,double x,double y,double z,Holder<SoundEvent> sound,SoundSource source,float volume,float pitch,long seed){}
    @Override public void playSeededSound(Player p,Entity e,Holder<SoundEvent> sound,SoundSource source,float volume,float pitch,long seed){}
    @Override public String gatherChunkSourceStats(){return "Dragon Maid preview";}
    @Override public Entity getEntity(int id){return null;}
    @Override public MapItemSavedData getMapData(String key){return null;}
    @Override public void setMapData(String key,MapItemSavedData map){}
    @Override public int getFreeMapId(){return 0;}
    @Override public void destroyBlockProgress(int id,BlockPos pos,int stage){}
    @Override public Scoreboard getScoreboard(){return scores;}
    @Override public RecipeManager getRecipeManager(){return recipes;}
    @Override protected LevelEntityGetter<Entity> getEntities(){return entities;}
    @Override public LevelTickAccess<Block> getBlockTicks(){return BlackholeTickAccess.emptyLevelList();}
    @Override public LevelTickAccess<Fluid> getFluidTicks(){return BlackholeTickAccess.emptyLevelList();}
    @Override public float getShade(Direction direction,boolean shade){return 1;}
    @Override public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types type,int x,int z){return 0;}
    @Override public void gameEvent(net.minecraft.world.level.gameevent.GameEvent event,net.minecraft.world.phys.Vec3 pos,net.minecraft.world.level.gameevent.GameEvent.Context context){}
    @Override public void levelEvent(Player player,int event,BlockPos pos,int data){}
    @Override public Holder<net.minecraft.world.level.biome.Biome> getUncachedNoiseBiome(int x,int y,int z){return registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS);}
    @Override public int getSeaLevel(){return 63;}
    @Override public net.minecraft.world.flag.FeatureFlagSet enabledFeatures(){return net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS;}
}
