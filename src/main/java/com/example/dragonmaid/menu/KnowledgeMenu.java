package com.example.dragonmaid.menu;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.learning.Knowledge;
import com.example.dragonmaid.learning.KnowledgeMaterials;
import com.example.dragonmaid.learning.KnowledgeUpgrades;
import com.example.dragonmaid.network.AccessoryMenuAction;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import java.util.UUID;

public final class KnowledgeMenu extends AbstractContainerMenu {
    public static final int MATERIAL_SLOT = 0, UPGRADE_SLOT = 1, REGULAR_A_SLOT = 1,
            REGULAR_B_SLOT = 2, CURSE_SLOT = 3, PLAYER_START = 4, PLAYER_MAIN_END = 31, PLAYER_END = 40;
    private final EntityDragonBase dragon;
    private final Player viewer;
    private final SimpleContainer input = new SimpleContainer(PLAYER_START);
    private final SimpleContainerData data = new SimpleContainerData(18);

    public KnowledgeMenu(int id, Inventory inventory, FriendlyByteBuf buffer) { this(id, inventory, readDragon(inventory, buffer)); }
    private static EntityDragonBase readDragon(Inventory inventory, FriendlyByteBuf buffer) {
        int entityId = buffer.readVarInt(); UUID uuid = buffer.readUUID();
        Entity entity = inventory.player.level().getEntity(entityId);
        return entity instanceof EntityDragonBase dragon && entity.getUUID().equals(uuid) ? dragon : null;
    }
    public KnowledgeMenu(int id, Inventory inventory, EntityDragonBase dragon) {
        super(ModMenus.KNOWLEDGE.get(), id);
        this.dragon = dragon;
        viewer = inventory.player;
        addSlot(new Slot(input, MATERIAL_SLOT, 86, 42) {
            @Override public boolean mayPlace(ItemStack stack) {
                return stillValid(viewer) && canLearn() && KnowledgeMaterials.accepts(stack, knowledgeLevel());
            }
            @Override public boolean mayPickup(Player player) { return stillValid(player); }
        });
        addBookSlot(REGULAR_A_SLOT, 86);
        addBookSlot(REGULAR_B_SLOT, 105);
        addBookSlot(CURSE_SLOT, 135);
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col + row * 9 + 9, 83 + col * 18, 139 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 83 + col * 18, 196));
        addDataSlots(data);
        updateData();
    }
    private void addBookSlot(int index, int x) {
        addSlot(new Slot(input, index, x, 94) {
            // A book left behind by a state change remains visible and retrievable.
            @Override public boolean isActive() { return bookSlotEnabled(index) || hasItem(); }
            @Override public boolean mayPlace(ItemStack stack) {
                return bookSlotEnabled(index) && stillValid(viewer) && matchesSlot(index, stack);
            }
            @Override public boolean mayPickup(Player player) { return stillValid(player); }
            @Override public int getMaxStackSize() { return 1; }
        });
    }
    private boolean server() { return dragon != null && !dragon.level().isClientSide; }
    private void updateData() {
        if (!server()) return;
        var requirement = KnowledgeUpgrades.nextRequirement(dragon);
        data.set(0, DragonForms.state(dragon).dragonmaid$getKnowledge());
        ItemStack material = input.getItem(MATERIAL_SLOT);
        int perItem = KnowledgeMaterials.experience(material, knowledgeLevel());
        // Container data is transmitted as signed shorts; larger values cannot fit the
        // entire remaining knowledge capacity and are therefore never consumable.
        data.set(1, Math.min(Knowledge.MAX_KNOWLEDGE + 1, perItem));
        data.set(2, DragonForms.state(dragon).dragonmaid$getKnowledgeLevel());
        data.set(3, KnowledgeUpgrades.learningLimit(dragon));
        data.set(4, requirement != null ? 1 : 0);
        data.set(5, requirement == null ? 0 : requirement.bookCount());
        data.set(6, requirement == null ? 0 : requirement.cursedBookCount());
        data.set(7, (KnowledgeUpgrades.isNonCursedBook(input.getItem(REGULAR_A_SLOT)) ? 1 : 0)
                + (KnowledgeUpgrades.isNonCursedBook(input.getItem(REGULAR_B_SLOT)) ? 1 : 0));
        data.set(8, KnowledgeUpgrades.isCursedBook(input.getItem(CURSE_SLOT)) ? 1 : 0);
        data.set(9, KnowledgeUpgrades.canUpgrade(dragon, input.getItem(REGULAR_A_SLOT),
                input.getItem(REGULAR_B_SLOT), input.getItem(CURSE_SLOT)) ? 1 : 0);
        data.set(10, requirement == null ? 0 : knowledgeLevel() + 1);
        data.set(11, requirement == null ? DragonAccessories.unlockedSlots(dragon)
                : DragonAccessories.unlockedSlots(dragon.getDragonStage(), knowledgeLevel() + 1));
        int count = completeItemsToLearn(material, perItem);
        data.set(12, count);
        data.set(13, Knowledge.afterLearning(knowledge(), count, perItem, Knowledge.MAX_KNOWLEDGE) - knowledge());
        var paid = KnowledgeUpgrades.progress(dragon);
        data.set(14, paid.regular());
        data.set(15, paid.curse());
        data.set(16, KnowledgeUpgrades.canLearnBooks(dragon, input.getItem(REGULAR_A_SLOT),
                input.getItem(REGULAR_B_SLOT), input.getItem(CURSE_SLOT)) ? 1 : 0);
        data.set(17, count > 0 && (knowledgeLevel() == 0
                ? knowledge() + data.get(13) >= Knowledge.HUMAN_THRESHOLD
                : KnowledgeUpgrades.canUpgradeAt(dragon, knowledge() + data.get(13), input.getItem(REGULAR_A_SLOT),
                        input.getItem(REGULAR_B_SLOT), input.getItem(CURSE_SLOT))) ? 1 : 0);
    }
    @Override public void broadcastChanges() { updateData(); super.broadcastChanges(); }
    public int knowledge() { return server() ? DragonForms.state(dragon).dragonmaid$getKnowledge() : data.get(0); }
    public int perItem() { return data.get(1); }
    public int knowledgeLevel() { return server() ? DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() : Math.max(0, data.get(2)); }
    public int learningLimit() { return server() ? KnowledgeUpgrades.learningLimit(dragon) : Math.max(Knowledge.HUMAN_THRESHOLD, data.get(3)); }
    public boolean upgradeAvailable() { return server() ? KnowledgeUpgrades.available(dragon) : data.get(4) != 0; }
    public boolean canLearn() { return knowledge() < Knowledge.LEARNING_MAX; }
    public int previewCount() { return data.get(12); }
    public int previewExperience() { return data.get(13); }
    private int completeItemsToLearn(ItemStack material, int perItem) {
        if (material.isEmpty() || perItem <= 0 || !canLearn()) return 0;
        int batch = Knowledge.itemsToConsume(knowledge(), material.getCount(), perItem, Knowledge.batchLimit(knowledge()));
        // Never spend a book whose complete value exceeds the historical storage capacity.
        return Math.min(batch, (Knowledge.MAX_KNOWLEDGE - knowledge()) / perItem);
    }
    public int regularRequired() {
        var requirement = server() ? KnowledgeUpgrades.nextRequirement(dragon) : null;
        return server() ? requirement == null ? 0 : requirement.bookCount() : data.get(5);
    }
    public int curseRequired() {
        var requirement = server() ? KnowledgeUpgrades.nextRequirement(dragon) : null;
        return server() ? requirement == null ? 0 : requirement.cursedBookCount() : data.get(6);
    }
    public int regularPlaced() { return data.get(7); }
    public int cursePlaced() { return data.get(8); }
    public int regularLearned() { return server() ? KnowledgeUpgrades.progress(dragon).regular() : data.get(14); }
    public int curseLearned() { return server() ? KnowledgeUpgrades.progress(dragon).curse() : data.get(15); }
    public boolean canLearnBooks() { return server() ? KnowledgeUpgrades.canLearnBooks(dragon,
            input.getItem(REGULAR_A_SLOT), input.getItem(REGULAR_B_SLOT), input.getItem(CURSE_SLOT)) : data.get(16) != 0; }
    public boolean learningWillUpgrade() { return data.get(17) != 0; }
    public boolean upgradeReady() { return server() ? KnowledgeUpgrades.canUpgrade(dragon, input.getItem(REGULAR_A_SLOT),
            input.getItem(REGULAR_B_SLOT), input.getItem(CURSE_SLOT)) : data.get(9) != 0; }
    public int nextLevel() { return data.get(10); }
    public int nextAccessorySlots() { return data.get(11); }
    public boolean bookSlotEnabled(int index) {
        return upgradeAvailable() && switch (index) {
            case REGULAR_A_SLOT -> regularRequired() > regularLearned();
            case REGULAR_B_SLOT -> regularRequired() - regularLearned() > 1;
            case CURSE_SLOT -> curseRequired() > curseLearned();
            default -> false;
        };
    }
    private static boolean matchesSlot(int index, ItemStack stack) {
        return index == CURSE_SLOT ? KnowledgeUpgrades.isCursedBook(stack) : KnowledgeUpgrades.isNonCursedBook(stack);
    }
    public EntityDragonBase dragon() { return dragon; }
    @Override public boolean stillValid(Player player) { return DragonForms.canManage(dragon, player); }
    private boolean current(Player player) { return player.containerMenu == this && stillValid(player); }
    private void bookFeedback(Player player, ItemStack stack) {
        if (player.level().isClientSide || stack.isEmpty()) return;
        String key = switch (KnowledgeUpgrades.bookKind(stack)) {
            case UNKNOWN -> "upgrade_book_unknown";
            case UNSUPPORTED -> "upgrade_book_unsupported";
            case INVALID -> "upgrade_book_invalid";
            default -> "upgrade_book_wrong_type";
        };
        player.displayClientMessage(Component.translatable("label.dragonmaid." + key), true);
    }
    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (!current(player)) return;
        if (slot >= REGULAR_A_SLOT && slot <= CURSE_SLOT) {
            ItemStack incoming = type == ClickType.SWAP && button >= 0 && button < 9
                    ? player.getInventory().getItem(button) : getCarried();
            if (!incoming.isEmpty() && bookSlotEnabled(slot) && !matchesSlot(slot, incoming)) bookFeedback(player, incoming);
        }
        super.clicked(slot, button, type, player);
    }
    @Override public boolean canDragTo(Slot slot) { return slot.isActive() && stillValid(viewer) && super.canDragTo(slot); }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.isActive() && stillValid(viewer) && super.canTakeItemForPickAll(stack, slot);
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer serverPlayer) || !current(player)) return false;
        if (button == RelationshipMenu.OPEN) return AccessoryMenuAction.openRelationship(serverPlayer, dragon);
        if (button == 1) { dragon.openInventory(player); return true; }
        if (button == 2) return AccessoryMenuAction.open(serverPlayer, dragon);
        if (button == 3) return AccessoryMenuAction.transform(serverPlayer, dragon);
        if (button == 4) {
            ItemStack a = input.getItem(REGULAR_A_SLOT), b = input.getItem(REGULAR_B_SLOT), c = input.getItem(CURSE_SLOT);
            if (!KnowledgeUpgrades.tryUpgrade(dragon, a, b, c) && !KnowledgeUpgrades.learnBooks(dragon, a, b, c)) return false;
            input.setChanged(); broadcastChanges(); return true;
        }
        if (button != 0 || !canLearn()) return false;
        ItemStack material = input.getItem(MATERIAL_SLOT);
        int perItem = KnowledgeMaterials.experience(material, knowledgeLevel());
        if (perItem <= 0) return false;
        int previous = DragonForms.state(dragon).dragonmaid$getKnowledge();
        int previousLevel = knowledgeLevel();
        int consumed = completeItemsToLearn(material, perItem);
        if (consumed == 0) return false;
        material.shrink(consumed); input.setChanged();
        DragonForms.state(dragon).dragonmaid$setKnowledge(
                Knowledge.afterLearning(previous, consumed, perItem, Knowledge.MAX_KNOWLEDGE));
        // The automatic first rank counts as this click's advancement. Never skip another rank.
        if (knowledgeLevel() == previousLevel) KnowledgeUpgrades.tryUpgrade(dragon,
                input.getItem(REGULAR_A_SLOT), input.getItem(REGULAR_B_SLOT), input.getItem(CURSE_SLOT));
        broadcastChanges(); return true;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!current(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.isActive() || !slot.mayPickup(player) || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), original = stack.copy();
        if (index < PLAYER_START) {
            if (!moveItemStackTo(stack, PLAYER_START, PLAYER_END, true)) return ItemStack.EMPTY;
        } else if (KnowledgeMaterials.accepts(stack, knowledgeLevel()) || KnowledgeUpgrades.acceptsBook(stack)) {
            boolean moved = canLearn() && KnowledgeMaterials.accepts(stack, knowledgeLevel())
                    && moveItemStackTo(stack, MATERIAL_SLOT, MATERIAL_SLOT + 1, false);
            if (!moved && KnowledgeUpgrades.acceptsBook(stack) && upgradeAvailable())
                moved = moveItemStackTo(stack, REGULAR_A_SLOT, CURSE_SLOT + 1, false);
            if (!moved) return ItemStack.EMPTY;
        } else if (KnowledgeUpgrades.isBookCandidate(stack) || stack.getItem() instanceof EnchantedBookItem
                || stack.hasTag() && stack.getTag().contains("StoredEnchantments")) {
            bookFeedback(player, stack);
            return ItemStack.EMPTY;
        } else if (index < PLAYER_MAIN_END) {
            if (!moveItemStackTo(stack, PLAYER_MAIN_END, PLAYER_END, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, PLAYER_START, PLAYER_MAIN_END, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        broadcastChanges();
        return original;
    }
    @Override public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide) clearContainer(player, input);
    }
}
