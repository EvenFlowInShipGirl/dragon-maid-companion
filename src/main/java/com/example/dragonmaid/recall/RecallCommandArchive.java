package com.example.dragonmaid.recall;

import com.example.dragonmaid.command.CompanionCommands;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import net.minecraft.world.phys.Vec3;

/** Optional archive adapter; command classes also work in builds excluding recall. */
final class RecallCommandArchive {
    static void setup() {
        CompanionCommands.archives(player->{
            var result=new ArrayList<CompanionCommands.Archived>();
            for(var entry:RecallLedger.get(player.serverLevel()).owned(player.getUUID())) {
                var fields=new LinkedHashMap<>(CompanionCommands.snapshotFields(entry.snapshot()));
                String species=entry.type().endsWith("fire_dragon")?"fire":entry.type().endsWith("ice_dragon")?"ice":"lightning";
                fields.put("name",entry.name());fields.put("species",species);fields.put("uuid",entry.dragon().toString());
                fields.put("owner",entry.owner().toString());fields.put("age",entry.ageTicks()/24000+" d ("+entry.ageTicks()+" ticks)");
                fields.put("position",entry.dimension()+" "+entry.pos().getX()+" "+entry.pos().getY()+" "+entry.pos().getZ());
                fields.put("state",entry.state()+", "+(entry.humanoid()?"humanoid":"dragon")+", "+(entry.injured()?"injured":"healthy")+" (archive)");
                fields.put("knowledge",entry.knowledgeLevel()+" (XP "+entry.knowledge()+")");
                result.add(new CompanionCommands.Archived(entry.dragon(),species,entry.name(),entry.dimension(),Vec3.atCenterOf(entry.pos()),fields));
            }
            return result;
        },RecallTracking::changed);
    }
}
