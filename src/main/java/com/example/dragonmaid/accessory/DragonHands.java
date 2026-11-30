package com.example.dragonmaid.accessory;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.SpecialWeapons;
import com.example.dragonmaid.entity.DragonTridentFlight;
import com.example.dragonmaid.network.DragonHandsMessage;
import com.example.dragonmaid.network.DragonNetwork;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.UseAnim;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/** Real stacks separate from IAF's banner, which occupies vanilla OFFHAND. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class DragonHands extends SimpleContainer {
    public interface Holder { DragonHands dragonmaid$getHands(); }
    public static final int MAIN = 0, OFF = 1;
    private static final TagKey<Item> WEAPONS = ItemTags.create(new ResourceLocation(DragonMaid.MODID, "hand_weapons"));
    private static final TagKey<Item> SHIELDS = ItemTags.create(new ResourceLocation(DragonMaid.MODID, "hand_shields"));
    private final EntityDragonBase dragon;
    private boolean loading;
    private ItemStack lastMain = ItemStack.EMPTY;
    private ItemStack lastOff = ItemStack.EMPTY;
    private DragonTridentFlight flight;
    private boolean clientTridentAway, lastTridentAway;

    public DragonHands(EntityDragonBase dragon) { super(2); this.dragon = dragon; }
    public static boolean unlocked(int knowledgeLevel) { return knowledgeLevel >= 2; }
    public static DragonHands inventory(EntityDragonBase dragon) { return ((Holder) dragon).dragonmaid$getHands(); }
    public static ItemStack mainHand(EntityDragonBase dragon) {
        ItemStack held = inventory(dragon).getItem(MAIN);
        return isMeleeWeapon(held) ? held : ItemStack.EMPTY;
    }
    public static ItemStack offHand(EntityDragonBase dragon) { return inventory(dragon).getItem(OFF); }
    public static ItemStack availableMainHand(EntityDragonBase dragon) {
        return inventory(dragon).tridentAway() ? ItemStack.EMPTY : mainHand(dragon);
    }

    public boolean tridentAway() { return dragon.level().isClientSide ? clientTridentAway : flight != null; }
    public void applyFlightView(boolean away) { clientTridentAway = away; }
    public boolean ownsFlight(DragonTridentFlight candidate) { return flight == candidate; }

    public boolean trackFlight(DragonTridentFlight candidate) {
        if (dragon.level().isClientSide || flight != null || candidate.isRemoved() || !candidate.validFor(dragon))
            return false;
        flight = candidate;
        setChanged();
        return flight == candidate;
    }

    public void tickFlight() {
        if (flight != null && !flight.validFor(dragon)) setChanged();
    }

    public void finishFlight(DragonTridentFlight candidate) {
        if (flight != candidate) return;
        clearFlight();
        setChanged();
    }

    private void clearFlight() {
        DragonTridentFlight previous = flight;
        flight = null;
        if (previous != null && !previous.isRemoved()) previous.discard();
    }
    public static boolean accepts(int hand, ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (hand == OFF) return stack.canPerformAction(ToolActions.SHIELD_BLOCK) || stack.is(SHIELDS)
                || stack.getItem() instanceof ShieldItem;
        return hand == MAIN && isMeleeWeapon(stack);
    }

    private static boolean isMeleeWeapon(ItemStack stack) {
        if (stack.isEmpty() || stack.getItem() instanceof ProjectileWeaponItem) return false;
        UseAnim animation = stack.getUseAnimation();
        if (animation == UseAnim.BOW || animation == UseAnim.CROSSBOW) return false;
        return stack.getItem() instanceof SwordItem || stack.getItem() instanceof AxeItem
                || SpecialWeapons.isTrident(stack) || stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES)
                || stack.is(WEAPONS) || stack.canPerformAction(ToolActions.SWORD_SWEEP);
    }

    /** Older saves could equip bows. If storage is full the owner can still remove the original stack. */
    public static void stowOldWeapon(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return;
        DragonHands hands = inventory(dragon);
        ItemStack old = hands.getItem(MAIN);
        if (old.isEmpty() || isMeleeWeapon(old)) return;
        ItemStack excess = DragonStorage.insert(dragon, old);
        if (excess.getCount() != old.getCount()) hands.setItem(MAIN, excess);
    }

    @SubscribeEvent public static void join(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof EntityDragonBase dragon)
            stowOldWeapon(dragon);
    }

    @Override public int getMaxStackSize() { return 1; }
    @Override public void setChanged() {
        if (flight != null && !flight.validFor(dragon)) clearFlight();
        super.setChanged();
        if (loading || dragon.level().isClientSide) return;
        boolean away = tridentAway();
        boolean equipmentChanged = !ItemStack.matches(lastMain, getItem(MAIN)) || !ItemStack.matches(lastOff, getItem(OFF));
        if (!equipmentChanged && lastTridentAway == away) return;
        lastMain = getItem(MAIN).copy();
        lastOff = getItem(OFF).copy();
        lastTridentAway = away;
        // Initial tracking publishes pre-equipped items. Keep the same baseline for the first change.
        if (!dragon.isAddedToWorld()) return;
        DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon), DragonHandsMessage.of(dragon));
        if (equipmentChanged && com.example.dragonmaid.BuildFeatures.RECALL)
            com.example.dragonmaid.recall.RecallTracking.changed(dragon);
    }

    public CompoundTag saveHands() {
        CompoundTag handItems = new CompoundTag();
        if (!getItem(MAIN).isEmpty()) handItems.put("Main", getItem(MAIN).save(new CompoundTag()));
        if (!getItem(OFF).isEmpty()) handItems.put("Off", getItem(OFF).save(new CompoundTag()));
        return handItems;
    }

    public void loadHands(CompoundTag handItems) {
        clearFlight();
        loading = true;
        try {
            setItem(MAIN, handItems.contains("Main") ? ItemStack.of(handItems.getCompound("Main")) : ItemStack.EMPTY);
            setItem(OFF, handItems.contains("Off") ? ItemStack.of(handItems.getCompound("Off")) : ItemStack.EMPTY);
        } finally { loading = false; }
        if (dragon.isAddedToWorld()) setChanged();
        else {
            lastMain = getItem(MAIN).copy();
            lastOff = getItem(OFF).copy();
        }
    }

    public static void dropAll(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return;
        DragonHands hands = inventory(dragon);
        hands.clearFlight();
        if (hands.isEmpty()) return;
        for (int i = 0; i < hands.getContainerSize(); ++i) {
            ItemStack stack = hands.removeItemNoUpdate(i);
            if (!stack.isEmpty()) dragon.spawnAtLocation(stack);
        }
        hands.setChanged();
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof EntityDragonBase dragon)
            inventory(dragon).clearFlight();
    }

    @SubscribeEvent public static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof EntityDragonBase dragon
                && !inventory(dragon).isEmpty())
            DragonNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    DragonHandsMessage.of(dragon));
    }
}
