package com.example.dragonmaid.accessory;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

/** Contents survive closing a page, removing capacity equipment, and horn storage. */
public final class DragonStorageInventory extends SimpleContainer {
    private DragonStorage.PickupMode mode = DragonStorage.PickupMode.OFF;
    private int revision;

    public DragonStorageInventory() { super(DragonStorage.CAPACITY); }

    public DragonStorage.PickupMode pickupMode() { return mode; }
    public void setPickupMode(DragonStorage.PickupMode mode) { this.mode = mode; }
    public int revision() { return revision; }

    @Override public void setChanged() {
        super.setChanged();
        revision++;
    }

    @Override public ItemStack removeItemNoUpdate(int slot) {
        ItemStack stack = super.removeItemNoUpdate(slot);
        if (!stack.isEmpty()) revision++;
        return stack;
    }

    public void loadPickupMode(String saved) {
        for (var choice : DragonStorage.PickupMode.values()) {
            if (choice.name().equals(saved)) { mode = choice; return; }
        }
        mode = DragonStorage.PickupMode.OFF;
    }

    public ListTag save() {
        ListTag result = new ListTag();
        for (int slot = 0; slot < getContainerSize(); slot++) {
            if (getItem(slot).isEmpty()) continue;
            CompoundTag entry = getItem(slot).save(new CompoundTag());
            entry.putInt("Slot", slot);
            result.add(entry);
        }
        return result;
    }

    public void load(ListTag entries) {
        clearContent();
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            int slot = entry.getInt("Slot");
            if (entry.contains("Slot", Tag.TAG_ANY_NUMERIC) && slot >= 0 && slot < getContainerSize()) {
                setItem(slot, ItemStack.of(entry));
            }
        }
    }
}
