package com.example.dragonmaid.menu;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.example.dragonmaid.accessory.DragonAccessories;
import net.minecraft.world.Container;

/** Extra synchronized fields and slots on Ice and Fire's original dragon detail menu. */
public interface DragonDetailsMenu {
    int ACCESSORY_START = 41;
    int ACCESSORY_END = ACCESSORY_START + DragonAccessories.MAX_SLOTS;
    // The native player inventory starts at y=132. Put the two extra slots below
    // the banner rather than extending the right column into the player items.
    static int accessoryX(int slot) { return slot < 3 ? 153 : 8; }
    static int accessoryY(int slot) { return slot < 3 ? 54 + slot * 18 : 72 + (slot - 3) * 18; }
    EntityDragonBase dragonmaid$viewDragon();
    Container dragonmaid$accessories();
    int dragonmaid$knowledgeLevel();
    int dragonmaid$unlockedSlots();
}
