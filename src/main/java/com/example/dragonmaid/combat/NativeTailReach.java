package com.example.dragonmaid.combat;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.DragonAccessoryBehavior;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;

/** Shared reach for cold tail strikes and their visible arc. */
public final class NativeTailReach {
    public static final double MULTIPLIER = 1.2;

    private NativeTailReach() {}

    public static boolean enhanced(EntityDragonBase dragon) {
        return dragon.isTame() && dragon instanceof EntityIceDragon
                && DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.ICE_TAIL);
    }

    /** Same center-to-target threshold used by IAF's updateDragonAttack. */
    public static double baseStrikeRadius(EntityDragonBase dragon) {
        return dragon.getRenderSize() * 0.2574 * 2.0 + 2.0;
    }

    public static double radius(EntityDragonBase dragon) {
        return baseStrikeRadius(dragon) * MULTIPLIER;
    }
}
