package com.example.dragonmaid.accessory;

import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.item.ItemStack;

public final class DragonStorage {
    public static final int CAPACITY = 27;
    public enum PickupMode {
        ALL, OFF, MATCHING;

        public PickupMode next() {
            return switch (this) { case OFF -> MATCHING; case MATCHING -> ALL; case ALL -> OFF; };
        }
    }

    private DragonStorage() {}

    public static int unlockedSlots(EntityDragonBase dragon) {
        if (dragon == null || !dragon.isTame() || dragon.getOwnerUUID() == null) return 0;
        int rows = Math.min(CAPACITY / 9, DragonAccessories.knowledgeLevel(dragon));
        int basic = Math.max(0, rows) * 9;
        if (basic == CAPACITY) return CAPACITY;
        return Math.min(CAPACITY, basic + DragonAccessories.bonusStorageSlots(dragon));
    }

    public static PickupMode pickupMode(EntityDragonBase dragon) {
        return DragonForms.state(dragon).dragonmaid$getStorage().pickupMode();
    }

    public static void cyclePickupMode(EntityDragonBase dragon) {
        var storage = DragonForms.state(dragon).dragonmaid$getStorage();
        if (!dragon.level().isClientSide && unlockedSlots(dragon) > 0) storage.setPickupMode(storage.pickupMode().next());
    }

    public static boolean canPickup(EntityDragonBase dragon, ItemStack incoming) {
        if (incoming.isEmpty() || pickupMode(dragon) == PickupMode.OFF) return false;
        var storage = DragonForms.state(dragon).dragonmaid$getStorage();
        int slots = unlockedSlots(dragon);
        boolean known = storage.pickupMode() == PickupMode.ALL;
        boolean room = false;
        for (int i = 0; i < slots; i++) {
            ItemStack stored = storage.getItem(i);
            if (stored.is(incoming.getItem())) known = true;
            if (stored.isEmpty() || (ItemStack.isSameItemSameTags(stored, incoming)
                    && stored.getCount() < Math.min(storage.getMaxStackSize(), stored.getMaxStackSize()))) room = true;
            if (known && room) return true;
        }
        return false;
    }

    /** A cheap conservative preflight before querying world item sections. No cached mutable stacks. */
    public static boolean hasPickupRoom(EntityDragonBase dragon) {
        var storage = DragonForms.state(dragon).dragonmaid$getStorage();
        if (storage.pickupMode() == PickupMode.OFF) return false;
        int slots = unlockedSlots(dragon);
        boolean known = storage.pickupMode() == PickupMode.ALL;
        boolean room = false;
        for (int i = 0; i < slots; i++) {
            ItemStack stack = storage.getItem(i);
            if (!stack.isEmpty()) known = true;
            if (stack.isEmpty() || stack.getCount() < Math.min(storage.getMaxStackSize(), stack.getMaxStackSize())) room = true;
            if (known && room) return true;
        }
        return false;
    }

    /** Deposit into unlocked slots only. Leaves the input untouched and returns exactly the excess. */
    public static ItemStack insert(EntityDragonBase dragon, ItemStack incoming) {
        if (incoming.isEmpty() || dragon.level().isClientSide) return incoming;
        int slots = unlockedSlots(dragon);
        if (slots == 0) return incoming;
        var storage = DragonForms.state(dragon).dragonmaid$getStorage();
        var rest = incoming.copy();
        int limit = Math.min(storage.getMaxStackSize(), rest.getMaxStackSize());
        for (int i = 0; i < slots && !rest.isEmpty(); i++) {
            var stored = storage.getItem(i);
            if (stored.isEmpty() || !ItemStack.isSameItemSameTags(stored, rest)) continue;
            int count = Math.min(rest.getCount(), limit - stored.getCount());
            if (count > 0) {
                stored.grow(count);
                rest.shrink(count);
                storage.setChanged();
            }
        }
        for (int i = 0; i < slots && !rest.isEmpty(); i++) {
            if (storage.getItem(i).isEmpty()) storage.setItem(i, rest.split(limit));
        }
        return rest.isEmpty() ? ItemStack.EMPTY : rest;
    }
}
