package com.example.dragonmaid.menu;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.DragonAccessoryInventory;
import com.example.dragonmaid.accessory.DragonStorage;
import com.example.dragonmaid.accessory.DragonStorageInventory;
import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.network.AccessoryMenuAction;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import java.util.UUID;

/** Dragon equipment and storage remain beside the owner's complete inventory. */
public final class AccessoryMenu extends AbstractContainerMenu {
    public static final int GEAR_START = 0, GEAR_END = 5;
    public static final int ACCESSORY_START = GEAR_END, ACCESSORY_SLOTS = DragonAccessories.MAX_SLOTS,
            ACCESSORY_END = ACCESSORY_START + ACCESSORY_SLOTS;
    public static final int STORAGE_START = ACCESSORY_END, STORAGE_END = STORAGE_START + DragonStorage.CAPACITY;
    public static final int PLAYER_START = STORAGE_END, PLAYER_MAIN_END = PLAYER_START + 27, PLAYER_END = PLAYER_START + 36;
    public static final int HAND_START = PLAYER_END, HAND_END = HAND_START + 2;
    public static final int CYCLE_PICKUP = 4, SWITCH_INVENTORY = 5;
    private static final int[] EQUIP_ORDER = equipOrder();
    private static int[] equipOrder() {
        int[] order = new int[2 + ACCESSORY_END];
        order[0] = HAND_START;
        order[1] = HAND_START + 1;
        for (int i = 0; i < ACCESSORY_END; i++) order[i + 2] = i;
        return order;
    }
    private final EntityDragonBase dragon;
    private final Player viewer;
    private final Container gear;
    private final SimpleContainer accessories;
    private final SimpleContainer storage;
    private final SimpleContainerData data = new SimpleContainerData(4);

    public AccessoryMenu(int id, Inventory inventory, FriendlyByteBuf buffer) {
        this(id, inventory, readDragon(inventory, buffer));
    }
    private static EntityDragonBase readDragon(Inventory inventory, FriendlyByteBuf buffer) {
        int entityId = buffer.readVarInt();
        UUID uuid = buffer.readUUID();
        Entity entity = inventory.player.level().getEntity(entityId);
        return entity instanceof EntityDragonBase dragon && dragon.getUUID().equals(uuid) ? dragon : null;
    }
    public AccessoryMenu(int id, Inventory inventory, EntityDragonBase dragon) {
        super(ModMenus.ACCESSORIES.get(), id);
        this.dragon = dragon;
        viewer = inventory.player;
        boolean server = dragon != null && !inventory.player.level().isClientSide;
        if (server) DragonHands.stowOldWeapon(dragon);
        gear = server ? dragon.dragonInventory : new SimpleContainer(5);
        accessories = server ? DragonForms.state(dragon).dragonmaid$getAccessories() : new DragonAccessoryInventory();
        storage = server ? DragonForms.state(dragon).dragonmaid$getStorage() : new DragonStorageInventory();
        // The five indexes remain the native banner/head/neck/body/tail indexes.
        int[] gearX = {154, 82, 100, 118, 136};
        for (int i = 0; i < 5; i++) addSlot(DragonEquipmentSlots.gear(gear, i, gearX[i], 31, () -> stillValid(viewer)));
        for (int i = 0; i < ACCESSORY_SLOTS; i++)
            addSlot(DragonEquipmentSlots.accessory(accessories, i, 82 + i * 18, 59, dragon,
                    this::unlockedSlots, () -> stillValid(viewer)));
        // All storage positions stay visible; capacity controls which ones can be used.
        for (int i = 0; i < DragonStorage.CAPACITY; i++) {
            final int storageIndex = i;
            addSlot(new Slot(storage, i, 82 + i % 9 * 18, 87 + i / 9 * 18) {
                @Override public boolean isActive() { return storageIndex < storageSlots(); }
                @Override public boolean mayPlace(ItemStack stack) { return storageIndex < storageSlots() && stillValid(viewer); }
                @Override public boolean mayPickup(Player player) { return isActive() && stillValid(player); }
            });
        }
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(playerSlot(inventory, col + row * 9 + 9, 82 + col * 18, 155 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(playerSlot(inventory, col, 82 + col * 18, 211));
        SimpleContainer hands = server ? DragonHands.inventory(dragon) : new SimpleContainer(2);
        for (int i = 0; i < 2; i++) {
            int hand = i;
            addSlot(new Slot(hands, i, 8 + i * 18, 121) {
                @Override public boolean isActive() { return DragonHands.unlocked(knowledgeLevel()); }
                @Override public boolean mayPlace(ItemStack stack) { return isActive() && stillValid(viewer) && DragonHands.accepts(hand, stack); }
                @Override public boolean mayPickup(Player player) { return isActive() && stillValid(player); }
                @Override public int getMaxStackSize() { return 1; }
                @Override public int getMaxStackSize(ItemStack stack) { return 1; }
            });
        }
        addDataSlots(data);
        updateData();
        gear.startOpen(viewer);
        accessories.startOpen(viewer);
        storage.startOpen(viewer);
    }
    private Slot playerSlot(Inventory inventory, int index, int x, int y) {
        return new Slot(inventory, index, x, y);
    }
    private void updateData() {
        if (dragon != null && !dragon.level().isClientSide) {
            data.set(0, DragonAccessories.knowledgeLevel(dragon));
            data.set(1, DragonAccessories.unlockedSlots(dragon));
            data.set(2, DragonStorage.unlockedSlots(dragon));
            data.set(3, DragonStorage.pickupMode(dragon).ordinal());
        }
    }
    @Override public void broadcastChanges() { updateData(); super.broadcastChanges(); }
    public int knowledgeLevel() { return dragon != null && !dragon.level().isClientSide
            ? DragonAccessories.knowledgeLevel(dragon) : Math.max(0, data.get(0)); }
    public int unlockedSlots() { return dragon != null && !dragon.level().isClientSide
            ? DragonAccessories.unlockedSlots(dragon) : Math.max(0, Math.min(ACCESSORY_SLOTS, data.get(1))); }
    public int storageSlots() { return dragon != null && !dragon.level().isClientSide
            ? DragonStorage.unlockedSlots(dragon) : Math.max(0, Math.min(DragonStorage.CAPACITY, data.get(2))); }
    public EntityDragonBase dragon() { return dragon; }
    public Container gear() { return gear; }
    public SimpleContainer accessories() { return accessories; }
    public SimpleContainer storage() { return storage; }
    public boolean showingPlayer() { return true; }
    public int pickupMode() { return data.get(3); }
    @Override public boolean stillValid(Player player) {
        return DragonAccessories.canManage(dragon, player)
                && (player.level().isClientSide || !dragon.hasInventoryChanged(gear));
    }
    private boolean current(Player player) { return player.containerMenu == this && stillValid(player); }
    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (slot >= slots.size() || slot >= 0 && !slots.get(slot).isActive()) return;
        if (current(player)) super.clicked(slot, button, type, player);
    }
    @Override public boolean canDragTo(Slot slot) { return slot.isActive() && stillValid(viewer) && super.canDragTo(slot); }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.isActive() && stillValid(viewer) && super.canTakeItemForPickAll(stack, slot);
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer serverPlayer) || !current(player)) return false;
        if (button == RelationshipMenu.OPEN) return AccessoryMenuAction.openRelationship(serverPlayer, dragon);
        if (button == 1) { dragon.openInventory(player); return true; }
        if (button == 2) return AccessoryMenuAction.openKnowledge(serverPlayer, dragon);
        if (button == SWITCH_INVENTORY) {
            return false;
        }
        if (button == CYCLE_PICKUP && storageSlots() > 0) {
            DragonStorage.cyclePickupMode(dragon);
            updateData();
            return true;
        }
        return button == 3 && AccessoryMenuAction.transform(serverPlayer, dragon);
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!current(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.isActive() || !slot.mayPickup(player) || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), original = stack.copy();
        if (index >= PLAYER_START && index < PLAYER_END) {
            boolean moved = false;
            for (int i : EQUIP_ORDER) {
                Slot destination = getSlot(i);
                if (destination.isActive() && !destination.hasItem() && destination.mayPlace(stack)) {
                    destination.setByPlayer(stack.split(Math.min(stack.getCount(), destination.getMaxStackSize(stack))));
                    moved = true;
                    break;
                }
            }
            if (!moved && !moveItemStackTo(stack, STORAGE_START, STORAGE_START + storageSlots(), false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, PLAYER_START, PLAYER_END, true)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
    @Override public void removed(Player player) {
        super.removed(player);
        gear.stopOpen(player);
        accessories.stopOpen(player);
        storage.stopOpen(player);
    }
}
