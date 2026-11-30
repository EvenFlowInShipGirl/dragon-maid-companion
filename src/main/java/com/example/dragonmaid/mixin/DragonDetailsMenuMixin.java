package com.example.dragonmaid.mixin;

import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.DragonAccessoryInventory;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.menu.DragonDetailsMenu;
import com.example.dragonmaid.menu.DragonEquipmentSlots;
import com.github.alexthe666.iceandfire.IceAndFire;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.inventory.ContainerDragon;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Appends accessory slots without moving the native five equipment or 36 player slots. */
@Mixin(ContainerDragon.class)
public abstract class DragonDetailsMenuMixin extends AbstractContainerMenu implements DragonDetailsMenu {
    @Shadow(remap = false) @Final private Container dragonInventory;
    @Shadow(remap = false) @Final private EntityDragonBase dragon;
    @Unique private Player dragonmaid$viewer;
    @Unique private EntityDragonBase dragonmaid$clientHint;
    @Unique private Container dragonmaid$accessoryInventory;
    @Unique private SimpleContainerData dragonmaid$pageData;
    protected DragonDetailsMenuMixin(MenuType<?> type, int id) { super(type, id); }

    @Inject(method = "<init>(ILnet/minecraft/world/Container;Lnet/minecraft/world/entity/player/Inventory;Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;)V",
            remap = false, at = @At("TAIL"))
    private void dragonmaid$appendAccessories(int id, Container gear, Inventory inventory, EntityDragonBase dragon, CallbackInfo ci) {
        dragonmaid$viewer = inventory.player;
        if (dragon == null && inventory.player.level().isClientSide
                && IceAndFire.PROXY.getReferencedMob() instanceof EntityDragonBase reference) {
            Entity entity = inventory.player.level().getEntity(reference.getId());
            if (entity instanceof EntityDragonBase value && value.getUUID().equals(reference.getUUID())) dragonmaid$clientHint = value;
        }
        dragonmaid$accessoryInventory = dragon != null && !inventory.player.level().isClientSide
                ? DragonForms.state(dragon).dragonmaid$getAccessories() : new DragonAccessoryInventory();
        dragonmaid$pageData = new SimpleContainerData(2);
        for (int slot = 0; slot < DragonAccessories.MAX_SLOTS; slot++)
            addSlot(DragonEquipmentSlots.accessory(dragonmaid$accessoryInventory, slot,
                    DragonDetailsMenu.accessoryX(slot), DragonDetailsMenu.accessoryY(slot),
                    dragonmaid$viewDragon(), this::dragonmaid$unlockedSlots, () -> stillValid(dragonmaid$viewer)));
        addDataSlots(dragonmaid$pageData);
        dragonmaid$syncPageData();
        dragonmaid$accessoryInventory.startOpen(inventory.player);
    }
    @Unique private void dragonmaid$syncPageData() {
        if (dragonmaid$pageData != null && dragon != null && !dragon.level().isClientSide) {
            dragonmaid$pageData.set(0, DragonAccessories.knowledgeLevel(dragon));
            dragonmaid$pageData.set(1, DragonAccessories.unlockedSlots(dragon));
        }
    }
    @Override public void broadcastChanges() { dragonmaid$syncPageData(); super.broadcastChanges(); }
    @Override public EntityDragonBase dragonmaid$viewDragon() { return dragon == null ? dragonmaid$clientHint : dragon; }
    @Override public Container dragonmaid$accessories() { return dragonmaid$accessoryInventory; }
    @Override public int dragonmaid$knowledgeLevel() {
        return dragon != null && !dragon.level().isClientSide ? DragonAccessories.knowledgeLevel(dragon)
                : dragonmaid$pageData == null ? 0 : Math.max(0, dragonmaid$pageData.get(0));
    }
    @Override public int dragonmaid$unlockedSlots() {
        return dragon != null && !dragon.level().isClientSide ? DragonAccessories.unlockedSlots(dragon)
                : dragonmaid$pageData == null ? 0 : Math.max(0, Math.min(DragonAccessories.MAX_SLOTS, dragonmaid$pageData.get(1)));
    }
    @Inject(method = "stillValid", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$validateOwner(Player player, CallbackInfoReturnable<Boolean> cir) {
        EntityDragonBase target = dragonmaid$viewDragon();
        cir.setReturnValue(DragonAccessories.canManage(target, player) && dragonInventory.stillValid(player)
                && (player.level().isClientSide || !target.hasInventoryChanged(dragonInventory)));
    }
    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (slot >= ACCESSORY_START && slot < ACCESSORY_END && !slots.get(slot).isActive()) return;
        if (player.containerMenu == (Object) this && stillValid(player)) super.clicked(slot, button, type, player);
    }
    @Override public boolean canDragTo(Slot slot) {
        return slot.isActive() && stillValid(dragonmaid$viewer) && super.canDragTo(slot);
    }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.isActive() && stillValid(dragonmaid$viewer) && super.canTakeItemForPickAll(stack, slot);
    }
    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
    private void dragonmaid$moveEquipment(Player player, int index, CallbackInfoReturnable<ItemStack> cir) {
        cir.setReturnValue(dragonmaid$quickMove(player, index));
    }
    @Unique private ItemStack dragonmaid$quickMove(Player player, int index) {
        if (player.containerMenu != (Object) this || !stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.isActive() || !slot.mayPickup(player) || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), original = stack.copy();
        if (index < 5 || index >= ACCESSORY_START) {
            if (!moveItemStackTo(stack, 5, 41, true)) return ItemStack.EMPTY;
        } else {
            boolean moved = false;
            for (int gear : new int[]{1, 2, 3, 4, 0}) {
                if (!slots.get(gear).hasItem() && slots.get(gear).mayPlace(stack)) {
                    moved = moveItemStackTo(stack, gear, gear + 1, false); break;
                }
            }
            if (!moved && DragonAccessories.accepts(stack, dragonmaid$viewDragon(), dragonmaid$accessoryInventory,
                    dragonmaid$unlockedSlots(), -1))
                moved = moveItemStackTo(stack, ACCESSORY_START, ACCESSORY_START + dragonmaid$unlockedSlots(), false);
            if (!moved) moved = index < 32 ? moveItemStackTo(stack, 32, 41, false) : moveItemStackTo(stack, 5, 32, false);
            if (!moved) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack); return original;
    }
    @Inject(method = "removed", at = @At("TAIL"))
    private void dragonmaid$closeAccessories(Player player, CallbackInfo ci) {
        if (dragonmaid$accessoryInventory != null) dragonmaid$accessoryInventory.stopOpen(player);
    }
}
