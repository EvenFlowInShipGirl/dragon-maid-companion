package com.example.dragonmaid.command;

import com.github.alexthe666.iceandfire.IafConfig;
import com.github.alexthe666.iceandfire.entity.EntityDragonEgg;
import com.github.alexthe666.iceandfire.entity.tile.TileEntityEggInIce;
import java.util.Comparator;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

public final class EggIncubation {
    private EggIncubation() {}
    public static int setNearest(CommandSourceStack source,int seconds) throws CommandSyntaxException {
        if(!source.hasPermission(2))throw CompanionCommands.error("permission");
        var player=source.getPlayerOrException();var level=player.serverLevel();Vec3 origin=player.position();
        EntityDragonEgg entity=level.getEntitiesOfClass(EntityDragonEgg.class,player.getBoundingBox().inflate(32),
                e->e.distanceToSqr(player)<=32*32).stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
        TileEntityEggInIce frozen=null;double closest=entity==null?32*32:entity.distanceToSqr(player);
        int minX=Math.floorDiv(player.blockPosition().getX()-32,16),maxX=Math.floorDiv(player.blockPosition().getX()+32,16);
        int minZ=Math.floorDiv(player.blockPosition().getZ()-32,16),maxZ=Math.floorDiv(player.blockPosition().getZ()+32,16);
        for(int cx=minX;cx<=maxX;cx++)for(int cz=minZ;cz<=maxZ;cz++) {
            var chunk=level.getChunkSource().getChunkNow(cx,cz);if(chunk==null)continue;
            for(var block:chunk.getBlockEntities().values())if(block instanceof TileEntityEggInIce egg&&egg.type!=null) {
                double distance=Vec3.atCenterOf(egg.getBlockPos()).distanceToSqr(origin);
                if(distance<closest){frozen=egg;entity=null;closest=distance;}
            }
        }
        if(entity==null&&frozen==null)throw CompanionCommands.error("egg");
        int ticks=Math.multiplyExact(seconds,20);
        if(frozen!=null) {
            frozen.age=IafConfig.dragonEggTime-ticks;frozen.setChanged();
            level.sendBlockUpdated(frozen.getBlockPos(),frozen.getBlockState(),frozen.getBlockState(),3);
        } else {
            // IAF transfers an ice egg to a block entity without carrying its entity age.
            // Wait for that native transition instead of reporting a time that would be reset.
            if(entity.getEggType().ordinal()>=4&&entity.getEggType().ordinal()<8)throw CompanionCommands.error("ice_egg");
            long age=(long)IafConfig.dragonEggTime+1-ticks;
            if(age>Integer.MAX_VALUE)throw CompanionCommands.error("range");
            entity.setDragonAge((int)age);
        }
        source.sendSuccess(()->Component.translatable("debug.dragonmaid.egg",seconds),false);return 1;
    }
}
