package com.example.dragonmaid.accessory;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import java.util.Set;

/** Independent of the native armor inventory; locked slots retain their contents when saved. */
public final class DragonAccessoryInventory extends SimpleContainer {
    // Keep all five positions saved, including temporarily locked belongings.
    public static final int CAPACITY = 5;
    private final EntityDragonBase owner;
    private boolean loading;
    final Effects effects = new Effects();

    /** Runtime only: no modifiers or healing timers are persisted in item or entity NBT. */
    static final class Effects {
        boolean dirty = true;
        int stage = -1;
        int slots = -1;
        int adapters = -1;
        boolean eligible;
        double armor;
        double armorToughness;
        boolean regenerates;
        boolean enhancesBreath;
        double breathDamageBonus;
        BoneSealBonuses boneSeal = BoneSealBonuses.EMPTY;
        int livingSeal;
        int storageSlots;
        int healingTicks;
        Set<ResourceLocation> activeEffects = Set.of();
    }

    public DragonAccessoryInventory() { this(null); }

    public DragonAccessoryInventory(EntityDragonBase owner) {
        super(CAPACITY);
        this.owner = owner;
    }

    @Override public void setChanged() {
        super.setChanged();
        invalidateEffects();
    }

    public void invalidateEffects() {
        effects.dirty = true;
        if (owner != null && !loading) DragonAccessories.refresh(owner);
    }

    @Override public ItemStack removeItemNoUpdate(int slot) {
        ItemStack removed = super.removeItemNoUpdate(slot);
        if (!removed.isEmpty()) invalidateEffects();
        return removed;
    }

    @Override public int getMaxStackSize() { return 1; }

    @Override public void setItem(int slot, ItemStack stack) {
        if (stack.getCount() > 1) {
            stack = stack.copy();
            stack.setCount(1);
        }
        super.setItem(slot, stack);
    }

    public ListTag save() {
        ListTag result = new ListTag();
        for (int slot = 0; slot < CAPACITY; slot++) {
            ItemStack stack = getItem(slot);
            if (stack.isEmpty()) continue;
            CompoundTag entry = stack.save(new CompoundTag());
            entry.putByte("Slot", (byte) slot);
            result.add(entry);
        }
        return result;
    }

    public void load(ListTag entries) {
        loading = true;
        try {
            clearContent();
            for (int i = 0; i < entries.size(); i++) {
                CompoundTag entry = entries.getCompound(i);
                int slot = entry.getInt("Slot");
                if (slot >= 0 && slot < CAPACITY && entry.contains("Slot", net.minecraft.nbt.Tag.TAG_ANY_NUMERIC)) {
                    // Preserve registered but unsupported items instead of deleting compatibility data.
                    setItem(slot, ItemStack.of(entry));
                }
            }
        } finally {
            loading = false;
            effects.healingTicks = 0;
            invalidateEffects();
        }
    }
}
