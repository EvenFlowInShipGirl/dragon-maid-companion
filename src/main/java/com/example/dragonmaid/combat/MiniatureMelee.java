package com.example.dragonmaid.combat;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.Entity;

/** Distance between actual bodies, independent of the dragon's unchanged adult render-size stat. */
public final class MiniatureMelee {
    private MiniatureMelee() {}

    public static boolean inReach(EntityDragonBase dragon, Entity target) { return inReach(dragon,target,.65); }

    public static boolean inReach(EntityDragonBase dragon, Entity target, double margin) {
        var a=dragon.getBoundingBox();var b=target.getBoundingBox();
        double x=Math.max(0,Math.max(a.minX-b.maxX,b.minX-a.maxX));
        double y=Math.max(0,Math.max(a.minY-b.maxY,b.minY-a.maxY));
        double z=Math.max(0,Math.max(a.minZ-b.maxZ,b.minZ-a.maxZ));
        return x*x+y*y+z*z<=margin*margin;
    }
}
