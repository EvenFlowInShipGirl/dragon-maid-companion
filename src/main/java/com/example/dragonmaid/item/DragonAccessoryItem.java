package com.example.dragonmaid.item;

import com.example.dragonmaid.accessory.DragonAccessoryBehavior;
import net.minecraft.world.item.Item;

/** Base for the mod's own dragon accessories; ordinary player equipment is not accepted. */
public class DragonAccessoryItem extends Item implements DragonAccessoryBehavior {
    public DragonAccessoryItem() { this(new Item.Properties()); }

    protected DragonAccessoryItem(Properties properties) { super(properties.stacksTo(1)); }
}
