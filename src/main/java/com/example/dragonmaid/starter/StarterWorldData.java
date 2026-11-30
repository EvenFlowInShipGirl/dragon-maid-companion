package com.example.dragonmaid.starter;

import com.example.dragonmaid.BuildFeatures;
import com.example.dragonmaid.DragonMaid;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** One creator-owned companion per newly configured world, independent of player deaths. */
@Mod.EventBusSubscriber(modid=DragonMaid.MODID)
public final class StarterWorldData extends SavedData {
    public static final String ID="dragonmaid_starting_companion";
    private static final String EGG_CLAIM="DragonMaidStarterEgg";
    private StarterSettings settings;
    private UUID owner,dragon;
    private boolean delivered;
    public StarterWorldData(StarterSettings settings,UUID owner){this.settings=settings.copy();this.owner=owner;dragon=UUID.randomUUID();setDirty();}
    private static StarterWorldData load(CompoundTag n){
        var data=new StarterWorldData(StarterSettings.load(n.getCompound("Settings")),n.getUUID("Owner"));
        data.dragon=n.getUUID("Dragon");data.delivered=n.getBoolean("Delivered");return data;
    }
    @Override public CompoundTag save(CompoundTag n){n.put("Settings",settings.save());n.putUUID("Owner",owner);n.putUUID("Dragon",dragon);n.putBoolean("Delivered",delivered);return n;}
    public static void writeNewWorld(Path root,StarterSettings settings,UUID owner)throws IOException{
        if(!settings.enabled)return;
        Path folder=root.resolve("data");Files.createDirectories(folder);
        Path path=folder.resolve(ID+".dat");if(Files.exists(path))throw new IOException("Starting companion settings already exist");
        var envelope=new CompoundTag();envelope.put("data",new StarterWorldData(settings,owner).save(new CompoundTag()));NbtIo.writeCompressed(envelope,path.toFile());
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event){
        if(!(event.getEntity() instanceof ServerPlayer player))return;
        var world=player.server.overworld();
        var data=world.getDataStorage().get(StarterWorldData::load,ID);
        if(data==null||data.delivered||!data.settings.enabled||!player.getUUID().equals(data.owner))return;
        try{data.deliver(player);}catch(RuntimeException failure){org.slf4j.LoggerFactory.getLogger("DragonMaidStarter").error("Starting companion remains pending",failure);}
    }
    private void deliver(ServerPlayer player){
        settings.normalize(StarterConfig.limits(false));
        settings.resolveRandomAppearance(dragon);
        if(settings.isEgg()){deliverEgg(player);return;}
        // Recover an accepted delivery without producing another identity on a repeated login.
        for(var level:player.server.getAllLevels())if(level.getEntity(dragon)!=null){complete();return;}
        for(ItemStack stack:player.getInventory().items)if(stack.hasTag()){
            var snapshot=stack.getTag().getCompound("EntityTag");if(snapshot.hasUUID("UUID")&&dragon.equals(snapshot.getUUID("UUID"))){complete();return;}
        }
        var level=player.serverLevel();EntityDragonBase companion=settings.create(level,owner);companion.setUUID(dragon);
        boolean useHorn=settings.horn;
        if(!useHorn){
            boolean found=false;BlockPos origin=player.blockPosition();
            search:for(int radius=3;radius<=9;radius+=2)for(int side=0;side<8;side++)for(int dy=2;dy>=-3;dy--){
                double angle=side*Math.PI/4;BlockPos p=origin.offset((int)Math.round(Math.sin(angle)*radius),dy,(int)Math.round(Math.cos(angle)*radius));
                if(!level.hasChunkAt(p)||!level.getBlockState(p.below()).isCollisionShapeFullBlock(level,p.below()))continue;
                companion.setPos(p.getX()+.5,p.getY(),p.getZ()+.5);
                if(com.example.dragonmaid.data.DragonForms.containedInLoadedWorld(companion,companion.getBoundingBox())
                        &&level.noCollision(companion)&&!level.containsAnyLiquid(companion.getBoundingBox())){found=true;break search;}
            }
            useHorn=!found;
        }
        if(useHorn){
            if(player.getInventory().getFreeSlot()<0){player.sendSystemMessage(Component.translatable("starter.dragonmaid.inventory_full"));return;}
            var snapshot=new CompoundTag();if(!companion.save(snapshot))throw new IllegalStateException("Starting companion snapshot failed");
            var horn=new ItemStack(IafItemRegistry.DRAGON_HORN.get());horn.getOrCreateTag().put("EntityTag",snapshot);
            horn.getOrCreateTag().putString("DragonHornEntityID",ForgeRegistries.ENTITY_TYPES.getKey(companion.getType()).toString());
            if(BuildFeatures.RECALL&&com.example.dragonmaid.recall.RecallHorn.observe(horn,level,player.blockPosition())==null)
                throw new IllegalStateException("Starting companion horn could not be registered");
            if(!player.getInventory().add(horn))throw new IllegalStateException("Starting companion inventory changed");
            player.inventoryMenu.broadcastChanges();
            if(!settings.horn)player.sendSystemMessage(Component.translatable("starter.dragonmaid.safe_horn"));
        }else{
            companion.setYRot(player.getYRot());companion.yBodyRot=companion.yHeadRot=player.getYRot();
            if(!level.addFreshEntity(companion))throw new IllegalStateException("Starting companion spawn cancelled");
        }
        complete();player.sendSystemMessage(Component.translatable("starter.dragonmaid.arrived"));
    }
    private void deliverEgg(ServerPlayer player){
        // Keep the receipt in player data alongside the inventory, leaving the IAF egg unmodified.
        var claims=player.getPersistentData();
        if(claims.hasUUID(EGG_CLAIM)&&dragon.equals(claims.getUUID(EGG_CLAIM))){complete();return;}
        if(player.getInventory().getFreeSlot()<0||!player.getInventory().add(settings.createEgg())){
            player.sendSystemMessage(Component.translatable("starter.dragonmaid.inventory_full"));
            return;
        }
        claims.putUUID(EGG_CLAIM,dragon);
        complete();
        player.inventoryMenu.broadcastChanges();
        player.sendSystemMessage(Component.translatable("starter.dragonmaid.egg_arrived"));
    }
    private void complete(){delivered=true;setDirty();}
}
