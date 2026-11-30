package com.example.dragonmaid.petrification;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.Event;

/**
 * Posted on the Forge bus on the logical server after a successful restoration.
 * The dragon is back in the world, the old statue token is spent, and the remedy
 * has been consumed when appropriate. Failed or duplicate attempts do not post it.
 *
 * <p>This event is not cancelable. It is a hook for future relationship/reward
 * systems and does not grant affection, tame the dragon or change its owner.</p>
 */
public final class DragonDepetrifiedEvent extends Event {
    private final Player player;
    private final EntityDragonBase dragon;

    public DragonDepetrifiedEvent(Player player, EntityDragonBase dragon) {
        this.player = player;
        this.dragon = dragon;
    }

    /** The player who used the remedy; this need not be the dragon's owner. */
    public Player getPlayer() { return player; }

    /** The restored live entity, with its existing identity, owner and form. */
    public EntityDragonBase getDragon() { return dragon; }
}
