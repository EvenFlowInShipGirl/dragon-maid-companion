package com.example.dragonmaid.menu;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.ItemDragonArmor;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

/** The original banner and four dragon-armor rules, including service and copper subclasses. */
public final class DragonEquipmentSlots {
    private DragonEquipmentSlots() {}
    public static Slot gear(Container inventory, int gearIndex, int x, int y, BooleanSupplier valid) {
        return new Slot(inventory, gearIndex, x, y) {
            @Override public boolean mayPlace(ItemStack stack) {
                return valid.getAsBoolean() && !stack.isEmpty() && (gearIndex == 0
                        ? stack.getItem() instanceof BannerItem
                        : stack.getItem() instanceof ItemDragonArmor armor && armor.dragonSlot == gearIndex - 1);
            }
            @Override public boolean mayPickup(Player player) { return valid.getAsBoolean(); }
        };
    }
    public static Slot accessory(Container inventory, int accessoryIndex, int x, int y, EntityDragonBase dragon,
            IntSupplier unlocked, BooleanSupplier valid) {
        return new Slot(inventory, accessoryIndex, x, y) {
            @Override public boolean isActive() { return accessoryIndex < unlocked.getAsInt(); }
            @Override public boolean mayPlace(ItemStack stack) {
                return isActive() && valid.getAsBoolean()
                        && DragonAccessories.accepts(stack, dragon, inventory, unlocked.getAsInt(), accessoryIndex);
            }
            @Override public boolean mayPickup(Player player) { return isActive() && valid.getAsBoolean(); }
            @Override public int getMaxStackSize() { return 1; }
            @Override public int getMaxStackSize(ItemStack stack) { return 1; }
        };
    }
}
