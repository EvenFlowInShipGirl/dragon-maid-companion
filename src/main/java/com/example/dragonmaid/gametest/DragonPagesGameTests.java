package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonStorage;
import com.example.dragonmaid.learning.Knowledge;
import com.example.dragonmaid.learning.KnowledgeUpgrades;
import com.example.dragonmaid.menu.KnowledgeMenu;
import com.example.dragonmaid.menu.DragonDetailsMenu;
import com.example.dragonmaid.network.AccessoryMenuAction;
import com.example.dragonmaid.network.DragonNetwork;
import com.github.alexthe666.iceandfire.inventory.ContainerDragon;
import com.github.alexthe666.iceandfire.item.ItemDragonArmor;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.network.chat.Component;
import net.minecraftforge.registries.ForgeRegistries;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.combat.BreathProfile;
import com.example.dragonmaid.combat.DragonArmor;
import com.example.dragonmaid.combat.HumanoidCombat;
import com.example.dragonmaid.combat.MovingBreaths;
import com.example.dragonmaid.combat.SafeDragonCharges;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.item.ServiceDragonArmorItem;
import com.example.dragonmaid.menu.AccessoryMenu;
import com.example.dragonmaid.recipe.ModRecipes;
import com.example.dragonmaid.recipe.VerticalAccessoryRecipe;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.network.NetworkHooks;

/** Real containers and guarded interactions for dragon details, equipment and future knowledge advancement. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class DragonPagesGameTests {
    @GameTest(template = "empty", batch = "dragon_pages")
    public static void nativeDetailsAndEquipmentPageBindTheSameOriginalAndAccessoryContainers(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var type : types()) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(type,human,3); var state = DragonForms.state(dragon);
                var details = new ContainerDragon(101,dragon.dragonInventory,f.owner.getInventory(),dragon);
                var equipment = new AccessoryMenu(102,f.owner.getInventory(),dragon);
                var view = (DragonDetailsMenu)details;
                h.assertTrue(details.slots.size() == DragonDetailsMenu.ACCESSORY_END && equipment.slots.size() == AccessoryMenu.HAND_END,"Page slot counts changed");
                h.assertTrue(view.dragonmaid$viewDragon() == dragon && view.dragonmaid$accessories() == state.dragonmaid$getAccessories(),
                        "Details page did not use actual dragon accessory inventory");
                for (int slot = 0; slot < 5; slot++) h.assertTrue(details.getSlot(slot).container == dragon.dragonInventory
                        && equipment.getSlot(slot).container == dragon.dragonInventory
                        && details.getSlot(slot).getContainerSlot() == slot && equipment.getSlot(slot).getContainerSlot() == slot,
                        "One page copied/reindexed original dragon equipment");
                for (int slot = 0; slot < DragonAccessories.MAX_SLOTS; slot++) h.assertTrue(details.getSlot(41+slot).container == state.dragonmaid$getAccessories()
                        && equipment.getSlot(5+slot).container == state.dragonmaid$getAccessories()
                        && equipment.getSlot(5+slot).getContainerSlot() == slot,"Pages do not share accessory indices");
                for (int slot = 0; slot < DragonAccessories.MAX_SLOTS; slot++) h.assertTrue(details.getSlot(41+slot).isActive() == (slot < 3)
                        && equipment.getSlot(5+slot).isActive() == (slot < 3),"Global menu slot index displaced the unlocked accessory index");
                h.assertTrue(details.getSlot(41).mayPlace(new ItemStack(ModItems.GUARDIAN_TAG.get()))
                        && equipment.getSlot(5).mayPlace(new ItemStack(ModItems.GUARDIAN_TAG.get())),"First unlocked accessory rejected a valid item");
                for (int slot = 0; slot < 27; slot++) h.assertTrue(equipment.getSlot(AccessoryMenu.STORAGE_START+slot).container == state.dragonmaid$getStorage()
                        && equipment.getSlot(AccessoryMenu.STORAGE_START+slot).getContainerSlot() == slot,"Equipment page lost reserved storage binding");
                for (int slot = AccessoryMenu.PLAYER_START; slot < AccessoryMenu.PLAYER_END; slot++) h.assertTrue(equipment.getSlot(slot).isActive()
                        && equipment.getSlot(slot).container == f.owner.getInventory(),"Visible player inventory lost its protocol binding");
                state.dragonmaid$getAccessories().setItem(0,new ItemStack(ModItems.GUARDIAN_TAG.get()));
                h.assertTrue(details.getSlot(41).getItem().is(ModItems.GUARDIAN_TAG.get())
                        && equipment.getSlot(5).getItem().is(ModItems.GUARDIAN_TAG.get()),"Shared page view lost equipment changes");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void currentLocksRejectAllNativeInputPathsAndFiveSlotsIsTheHardActiveMaximum(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(1),true,3); var state = DragonForms.state(dragon);
            h.assertTrue(state.dragonmaid$getKnowledgeLevel() == 1 && DragonAccessories.unlockedSlots(dragon) == 3
                    && DragonStorage.unlockedSlots(dragon) == 9,"Knowledge level one must unlock exactly one row");
            state.dragonmaid$getAccessories().setItem(3,new ItemStack(ModItems.WARDING_EMBLEM.get()));
            state.dragonmaid$getStorage().setItem(9,new ItemStack(Items.DIAMOND,7));
            for (boolean nativePage : new boolean[]{false,true}) {
                AbstractContainerMenu menu = nativePage ? new ContainerDragon(103,dragon.dragonInventory,f.owner.getInventory(),dragon)
                        : new AccessoryMenu(104,f.owner.getInventory(),dragon);
                f.owner.containerMenu = menu; int locked = nativePage ? 44 : 8;
                h.assertTrue(!menu.getSlot(locked).isActive(),"Locked accessory was interactive");
                for (var click : List.of(ClickType.PICKUP,ClickType.QUICK_MOVE,ClickType.SWAP,ClickType.THROW)) {
                    menu.setCarried(new ItemStack(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()));
                    f.owner.getInventory().setItem(0,new ItemStack(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()));
                    menu.clicked(locked,0,click,f.owner);
                    h.assertTrue(menu.getSlot(locked).getItem().is(ModItems.WARDING_EMBLEM.get())
                            && menu.getCarried().is(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()),"Locked accessory escaped "+click);
                }
                menu.setCarried(ItemStack.EMPTY); f.owner.setGameMode(GameType.CREATIVE);
                menu.clicked(locked,2,ClickType.CLONE,f.owner); h.assertTrue(menu.getCarried().isEmpty(),"Creative clone exposed locked accessory");
                f.owner.setGameMode(GameType.SURVIVAL); menu.setCarried(new ItemStack(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()));
                drag(menu,f.owner,locked); h.assertTrue(menu.getSlot(locked).getItem().is(ModItems.WARDING_EMBLEM.get()),"Drag replaced locked item");
                menu.setCarried(ItemStack.EMPTY);
                if (!nativePage) for (int slot = AccessoryMenu.STORAGE_START + 9; slot < AccessoryMenu.STORAGE_END; slot++) {
                    h.assertTrue(!menu.getSlot(slot).isActive() && !menu.getSlot(slot).mayPickup(f.owner)
                            && !menu.canDragTo(menu.getSlot(slot)) && !menu.canTakeItemForPickAll(new ItemStack(Items.DIAMOND),menu.getSlot(slot)),
                            "A locked row became accessible");
                    for (var click : List.of(ClickType.PICKUP,ClickType.QUICK_MOVE,ClickType.SWAP,ClickType.THROW,ClickType.PICKUP_ALL,ClickType.CLONE)) {
                        f.owner.setGameMode(click == ClickType.CLONE ? GameType.CREATIVE : GameType.SURVIVAL);
                        menu.clicked(slot,click == ClickType.CLONE ? 2 : 0,click,f.owner);
                        h.assertTrue(menu.getCarried().isEmpty(),"Storage lock leaked retained contents through "+click);
                    }
                    f.owner.setGameMode(GameType.SURVIVAL);
                }
            }
            state.dragonmaid$setKnowledge(10000);
            h.assertTrue(DragonAccessories.unlockedSlots(dragon) == 3,"Experience alone advanced explicit knowledge rank");
            for (int rank = 1; rank <= 5; rank++) {
                state.dragonmaid$setKnowledgeLevel(rank);
                h.assertTrue(DragonAccessories.unlockedSlots(dragon) == 2 + Math.min(3,rank),"Rank exceeded five active accessory slots");
                var menu = new AccessoryMenu(114,f.owner.getInventory(),dragon);
                for (int slot = 0; slot < DragonAccessories.MAX_SLOTS; slot++) h.assertTrue(menu.getSlot(5+slot).isActive() == (slot < 2 + Math.min(3,rank)),
                        "Actual equipment slot activation disagrees with explicit rank");
            }
            h.assertTrue(state.dragonmaid$getStorage().getItem(9).getCount() == 7,"Opening locked storage lost its preserved contents");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void originalFiveEquipmentRulesAndShiftTransfersIncludeDragonAttire(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(1),true,3); var details = new ContainerDragon(105,dragon.dragonInventory,f.owner.getInventory(),dragon);
            var equipment = new AccessoryMenu(106,f.owner.getInventory(),dragon); f.owner.containerMenu = equipment;
            List<Item> candidates = new ArrayList<>(); candidates.add(Items.WHITE_BANNER); candidates.add(Items.IRON_HELMET); candidates.add(Items.STONE);
            candidates.addAll(List.of(ModItems.SERVICE_DRAGON_ARMOR_HEAD.get(),ModItems.SERVICE_DRAGON_ARMOR_NECK.get(),
                    ModItems.SERVICE_DRAGON_ARMOR_BODY.get(),ModItems.SERVICE_DRAGON_ARMOR_TAIL.get()));
            String[] armorParts = {"head", "neck", "body", "tail"};
            for (String style : List.of("kimono", "xia", "viking", "frostsilver")) {
                for (int slot = 0; slot < armorParts.length; slot++) {
                    var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("dragonmaid",
                            style + "_dragon_armor_" + armorParts[slot]));
                    h.assertTrue(item instanceof ItemDragonArmor armor && armor.dragonSlot == slot
                                    && armor.type == ItemDragonArmor.DragonArmorType.SILVER,
                            "Dragon attire must retain its corresponding slot and silver armor type");
                    candidates.add(item);
                }
            }
            for (var item : ForgeRegistries.ITEMS) {
                var key = ForgeRegistries.ITEMS.getKey(item);
                if (item instanceof ItemDragonArmor && key != null && key.getNamespace().equals("iceandfire")
                        && (key.getPath().contains("silver") || key.getPath().contains("copper"))) candidates.add(item);
            }
            h.assertTrue(candidates.size() >= 15,"Silver/copper native equipment fixtures missing");
            for (var item : candidates) for (int slot = 0; slot < 5; slot++) {
                var stack = new ItemStack(item);
                h.assertTrue(details.getSlot(slot).mayPlace(stack) == equipment.getSlot(slot).mayPlace(stack),
                        "New equipment page changed native armor/banner rule at "+slot+" for "+item);
            }
            for (var item : candidates) {
                if (!(item instanceof ItemDragonArmor) && item != Items.WHITE_BANNER) continue;
                int slot = item instanceof ItemDragonArmor armor ? armor.dragonSlot+1 : 0;
                ItemStack stack = new ItemStack(item);
                double before = DragonArmor.rawArmor(dragon);
                f.owner.getInventory().setItem(0,stack); equipment.clicked(slot,0,ClickType.SWAP,f.owner);
                h.assertTrue(dragon.dragonInventory.getItem(slot).is(item) && f.owner.getInventory().getItem(0).isEmpty(),
                        "Visible equipment hotkey failed for "+item);
                if (item instanceof ServiceDragonArmorItem) {
                    boolean specialty = ServiceDragonArmorItem.isSpecialtyArmor(stack);
                    double expected = before + (specialty ? 3.5 : 3.0);
                    h.assertTrue(Math.abs(DragonArmor.rawArmor(dragon) - expected) < .001,
                            "wrong equipped armor contribution for " + item);
                    if (specialty)
                        h.assertTrue(Math.abs(DragonArmor.armorForDamage(dragon) - Math.min(40, expected)) < .001,
                                "damage calculation dropped the half-point for " + item);
                }
                equipment.quickMoveStack(f.owner,slot);
                h.assertTrue(dragon.dragonInventory.getItem(slot).isEmpty() && f.owner.getInventory().countItem(item) == 1,"Gear removal entered accessory/storage slots or lost item");
                f.owner.getInventory().clearContent();
            }
            for (boolean humanoid : new boolean[]{true, false}) {
                DragonForms.state(dragon).dragonmaid$setHumanoid(humanoid);
                double before = DragonArmor.rawArmor(dragon);
                var mixedStyles = List.of("frostsilver", "kimono", "xia", "viking");
                for (int slot = 0; slot < armorParts.length; slot++) {
                    var id = new ResourceLocation("dragonmaid", mixedStyles.get(slot) + "_dragon_armor_" + armorParts[slot]);
                    dragon.dragonInventory.setItem(slot + 1, new ItemStack(ForgeRegistries.ITEMS.getValue(id)));
                }
                h.assertTrue(Math.abs(DragonArmor.rawArmor(dragon) - before - 14) < .001,
                        "mixed specialty pieces should contribute 14 armor in either form");
                for (int slot = 1; slot <= armorParts.length; slot++) dragon.dragonInventory.setItem(slot, ItemStack.EMPTY);
                h.assertTrue(Math.abs(DragonArmor.rawArmor(dragon) - before) < .001,
                        "taking off the pieces should restore the original armor");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void bothVisibleInventoriesSupportDragAndDoubleClick(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(1),true,3);
            var menu = new AccessoryMenu(116,f.owner.getInventory(),dragon);
            f.owner.containerMenu = menu;
            var positions = new java.util.HashSet<String>();
            for (var slot : menu.slots) {
                h.assertTrue(positions.add(slot.x + "," + slot.y), "Visible slots overlap");
            }
            for (int i = AccessoryMenu.PLAYER_START; i < AccessoryMenu.PLAYER_END; i++) {
                var slot = menu.getSlot(i);
                h.assertTrue(slot.isActive() && menu.canDragTo(slot)
                        && menu.canTakeItemForPickAll(new ItemStack(Items.DIAMOND),slot),
                        "Player inventory not interactive beside dragon storage");
            }
            f.owner.getInventory().clearContent();
            f.owner.getInventory().setItem(9,new ItemStack(Items.DIAMOND,7));
            DragonForms.state(dragon).dragonmaid$getStorage().setItem(0,new ItemStack(Items.DIAMOND,3));
            menu.setCarried(new ItemStack(Items.DIAMOND));
            menu.clicked(0,0,ClickType.PICKUP_ALL,f.owner);
            h.assertTrue(menu.getCarried().getCount()==11
                    && f.owner.getInventory().countItem(Items.DIAMOND)==0
                    && menu.storage().getItem(0).isEmpty(), "Combined double click lost or duplicated items");
        }
        h.succeed();
    }
    @GameTest(template = "empty", batch = "dragon_pages")
    public static void knowledgeRankMigratesOldPointsAndStoragePreservesLockedAndMalformedEntries(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(1),true,3); var state = DragonForms.state(dragon);
            state.dragonmaid$getStorage().setItem(0,new ItemStack(Items.DIAMOND,7)); state.dragonmaid$getStorage().setItem(26,new ItemStack(Items.BOOK,11));
            state.dragonmaid$getAccessories().setItem(4,new ItemStack(ModItems.GUARDIAN_TAG.get()));
            for (int[] sample : new int[][]{{0,0},{25,0},{299,0},{300,1},{1000,2},{2500,3},{5500,4},{10000,5}}) {
                var saved = dragon.saveWithoutId(new CompoundTag()); var custom = saved.getCompound("DragonMaid");
                custom.putInt("Version",4); custom.remove("KnowledgeLevel"); custom.putInt("Knowledge",sample[0]); dragon.load(saved);
                h.assertTrue(state.dragonmaid$getKnowledgeLevel() == sample[1] && DragonAccessories.unlockedSlots(dragon) == 2 + Math.min(3,sample[1]),
                        "Old explicit progression migration lost debug rank");
                h.assertTrue(state.dragonmaid$getStorage().getItem(26).getCount() == 11
                        && state.dragonmaid$getAccessories().getItem(4).is(ModItems.GUARDIAN_TAG.get()),"Migration removed locked historical contents");
            }
            state.dragonmaid$setKnowledgeLevel(1); state.dragonmaid$setKnowledge(10000);
            var current = dragon.saveWithoutId(new CompoundTag()); dragon.load(current);
            h.assertTrue(current.getCompound("DragonMaid").getInt("Version") == 6 && state.dragonmaid$getKnowledgeLevel() == 1,
                    "New explicit rank was recomputed from experience");
            var entries = state.dragonmaid$getStorage().save();
            var bad = new ItemStack(Items.NETHERITE_INGOT,3).save(new CompoundTag()); bad.putInt("Slot",27); entries.add(bad);
            var missing = new ItemStack(Items.EMERALD,4).save(new CompoundTag()); entries.add(missing);
            state.dragonmaid$getStorage().load(entries);
            h.assertTrue(state.dragonmaid$getStorage().save().size() == 2 && state.dragonmaid$getStorage().getItem(0).getCount() == 7
                    && state.dragonmaid$getStorage().getItem(26).getCount() == 11,"Malformed storage entries overwrote valid locked contents");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void zeroKnowledgeRequiresReadingBeforeTheFirstTransformation(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var type : types()) {
                var dragon = f.dragon(type,false,3,false); var state = DragonForms.state(dragon);
                h.assertTrue(state.dragonmaid$getKnowledge() == 0 && state.dragonmaid$getKnowledgeLevel() == 0
                        && !DragonForms.unlocked(dragon),"An unread, named stage-three dragon can transform");
                h.assertTrue(DragonAccessories.unlockedSlots(dragon) == 2,"Stage-three dragon must retain both growth slots");
                var menu = new KnowledgeMenu(130,f.owner.getInventory(),dragon); f.owner.containerMenu = menu;
                state.dragonmaid$setKnowledge(25); menu.broadcastChanges();
                h.assertTrue(menu.knowledgeLevel() == 0 && menu.knowledge() == 25 && menu.learningLimit() == 300
                        && menu.canLearn() && menu.nextLevel() == 1 && menu.nextAccessorySlots() == 3,
                        "First learning goal does not match level zero and 25 / 300");
                for (int i = 1; i <= 3; i++) h.assertTrue(!menu.getSlot(i).isActive()
                        && !menu.getSlot(i).mayPlace(enchanted(i == 3)),"Zero rank accepts advancement books");
                var injected = enchanted(false); menu.getSlot(1).set(injected);
                h.assertTrue(!menu.clickMenuButton(f.owner,4) && injected.getCount() == 1
                        && state.dragonmaid$getKnowledgeLevel() == 0,"Advance button bypasses first reading goal");
                menu.getSlot(1).set(ItemStack.EMPTY);
                state.dragonmaid$setKnowledge(299); menu.broadcastChanges();
                h.assertTrue(!DragonForms.unlocked(dragon),"299 knowledge grants human form early");
                menu.getSlot(0).set(new ItemStack(Items.BOOK,2));
                h.assertTrue(menu.clickMenuButton(f.owner,0) && state.dragonmaid$getKnowledge() == 304
                        && state.dragonmaid$getKnowledgeLevel() == 1 && menu.getSlot(0).getItem().getCount() == 1,
                        "First milestone must retain the last item's XP and the next unused book");
                h.assertTrue(DragonForms.unlocked(dragon) && DragonAccessories.unlockedSlots(dragon) == 3
                        && menu.learningLimit() == 1000 && menu.nextLevel() == 2 && menu.regularRequired() == 1,
                        "First rank fails to unlock human qualification and the next existing goal");
                dragon.setCustomName(null);
                h.assertTrue(!DragonForms.unlocked(dragon),"Knowledge bypasses name requirement");
                dragon.setCustomName(Component.literal("First lesson")); dragon.setAgeInDays(26); dragon.growDragon(0);
                h.assertTrue(!DragonForms.unlocked(dragon),"Knowledge bypasses stage-three requirement");
                dragon.setAgeInDays(51); dragon.growDragon(0);
                h.assertTrue(DragonForms.unlocked(dragon),"Named stage-three learned dragon remains locked");
                state.dragonmaid$setKnowledge(2500);
                h.assertTrue(state.dragonmaid$getKnowledgeLevel() == 1 && menu.regularRequired() == 1,
                        "Extra experience automatically bypasses later enchanted-book requirements");
                menu.removed(f.owner); f.owner.getInventory().clearContent();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void zeroRankMigrationPreservesEarnedRanksAndLockedBelongings(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var type : types()) {
                var dragon = f.dragon(type,false,3,false); var state = DragonForms.state(dragon);
                state.dragonmaid$getAccessories().setItem(0,new ItemStack(ModItems.GUARDIAN_TAG.get()));
                state.dragonmaid$getAccessories().setItem(4,new ItemStack(ModItems.GUARDIAN_TAG.get()));
                state.dragonmaid$getStorage().setItem(26,new ItemStack(Items.DIAMOND,7));
                var accessories = state.dragonmaid$getAccessories().save(); var storage = state.dragonmaid$getStorage().save();
                for (int total : new int[]{0,25,299,300,1000,2500}) for (int rank : new int[]{0,1,2,3,4,5}) {
                    var saved = dragon.saveWithoutId(new CompoundTag()); var custom = saved.getCompound("DragonMaid");
                    custom.putInt("Knowledge",total); custom.putInt("KnowledgeLevel",rank); dragon.load(saved);
                    int expected = rank >= 2 ? rank : total < 300 ? 0 : 1;
                    h.assertTrue(state.dragonmaid$getKnowledgeLevel() == expected && state.dragonmaid$getKnowledge() == total,
                            "Saved zero/first rank normalization or earned higher rank protection failed");
                    h.assertTrue(state.dragonmaid$getAccessories().save().equals(accessories)
                            && state.dragonmaid$getStorage().save().equals(storage),"Rank correction changed locked belongings");
                }
                var saved = dragon.saveWithoutId(new CompoundTag());
                saved.getCompound("DragonMaid").putInt("Knowledge",25);
                saved.getCompound("DragonMaid").putInt("KnowledgeLevel",1); dragon.load(saved);
                h.assertTrue(state.dragonmaid$getKnowledgeLevel() == 0 && DragonAccessories.blocksOwnerDamage(dragon,
                        dragon.damageSources().playerAttack(f.owner)),"Corrected zero rank lost its growth-granted guardian tag");
                var equipment = new AccessoryMenu(131,f.owner.getInventory(),dragon);
                var details = new ContainerDragon(132,dragon.dragonInventory,f.owner.getInventory(),dragon);
                h.assertTrue(equipment.getSlot(5).isActive() && equipment.getSlot(5).mayPickup(f.owner)
                        && details.getSlot(41).isActive() && details.getSlot(41).mayPickup(f.owner),
                        "Growth slots must remain available before knowledge level one");
                state.dragonmaid$setKnowledge(300);
                h.assertTrue(DragonAccessories.blocksOwnerDamage(dragon,dragon.damageSources().playerAttack(f.owner))
                        && equipment.getSlot(5).isActive() && equipment.getSlot(5).mayPickup(f.owner),
                        "Reaching first rank fails to reactivate the preserved original guardian tag");
                h.assertTrue(state.dragonmaid$getAccessories().save().equals(accessories)
                        && state.dragonmaid$getStorage().save().equals(storage),"Reactivation loses or duplicates belongings");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void approvedBookUpgradeKeepsPointsAndRequiresEachPhysicalBook(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(1),true,3); var state = DragonForms.state(dragon);
            state.dragonmaid$setKnowledge(1000); var curse = enchanted(true);
            h.assertTrue(KnowledgeUpgrades.available(dragon) && KnowledgeUpgrades.learningLimit(dragon) == 1000,
                    "Rank two policy missing from normal setup");
            h.assertTrue(!KnowledgeUpgrades.tryUpgrade(dragon,curse) && curse.getCount() == 1,
                    "Curse substituted for rank two non-curse book");
            var book = enchanted(false); state.dragonmaid$setKnowledge(999);
            h.assertTrue(!KnowledgeUpgrades.tryUpgrade(dragon,book) && book.getCount() == 1,"Under-threshold input consumed");
            state.dragonmaid$setKnowledge(1000);
            h.assertTrue(KnowledgeUpgrades.tryUpgrade(dragon,book) && book.isEmpty()
                    && state.dragonmaid$getKnowledge() == 1000 && state.dragonmaid$getKnowledgeLevel() == 2,
                    "Rank two did not retain cumulative knowledge");
            state.dragonmaid$setKnowledge(2500); var extra = enchanted(false);
            h.assertTrue(!KnowledgeUpgrades.tryUpgrade(dragon,extra) && extra.getCount() == 1
                    && state.dragonmaid$getKnowledgeLevel() == 2,"Single-book compatibility bypassed rank-three materials");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void knowledgeMenuSeparatesLearningAndThreeUpgradeInputsAndReturnsRemainders(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(1),true,3); var state = DragonForms.state(dragon);
            var menu = new KnowledgeMenu(107,f.owner.getInventory(),dragon); f.owner.containerMenu = menu;
            h.assertTrue(menu.slots.size() == 40 && menu.getSlot(1).isActive()
                    && !menu.getSlot(2).isActive() && !menu.getSlot(3).isActive(),"Rank one book slot layout wrong");
            menu.getSlot(0).set(new ItemStack(Items.BOOK,2)); menu.getSlot(1).set(enchanted(true));
            h.assertTrue(!menu.clickMenuButton(f.owner,4) && menu.getSlot(1).getItem().getCount() == 1,"Invalid forced book consumed");
            menu.removed(f.owner);
            h.assertTrue(f.owner.getInventory().countItem(Items.BOOK) == 2 && f.owner.getInventory().countItem(Items.ENCHANTED_BOOK) == 1,
                    "Closing lost learning or upgrade input"); f.owner.getInventory().clearContent();
            menu = new KnowledgeMenu(108,f.owner.getInventory(),dragon); f.owner.containerMenu = menu;
            state.dragonmaid$setKnowledge(995); menu.getSlot(0).set(new ItemStack(Items.BOOK,2)); menu.getSlot(1).set(enchanted(false));
            menu.broadcastChanges();
            h.assertTrue(!menu.getSlot(0).mayPlace(enchanted(true)) && !menu.getSlot(1).mayPlace(new ItemStack(Items.BOOK)),
                    "Learning and advancement inputs were mixed");
            h.assertTrue(menu.learningWillUpgrade() && menu.clickMenuButton(f.owner,0) && state.dragonmaid$getKnowledge() == 1000
                    && state.dragonmaid$getKnowledgeLevel() == 2 && menu.getSlot(0).getItem().getCount() == 1
                    && menu.getSlot(1).getItem().isEmpty(),
                    "Ready task book and final XP must advance once while retaining unused XP materials");
            h.assertTrue(!menu.clickMenuButton(f.owner,4),"An old advancement click advanced again without books");
            state.dragonmaid$setKnowledge(2500); menu.getSlot(1).set(enchanted(false));
            menu.getSlot(2).set(enchanted(false)); menu.getSlot(3).set(enchanted(true)); menu.broadcastChanges();
            h.assertTrue(menu.clickMenuButton(f.owner,4) && state.dragonmaid$getKnowledgeLevel() == 3
                    && state.dragonmaid$getKnowledge() == 2500,"Menu rank-three upgrade failed");
            h.assertTrue(!menu.clickMenuButton(f.owner,4) && !menu.clickMenuButton(f.owner,0),"Maximum rank still consumed materials");
            menu.removed(f.owner); h.assertTrue(f.owner.getInventory().countItem(Items.BOOK) == 1,"Closing lost the unused milestone book");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void nativeHornPreservesRankAllFiveHistoricalAccessoriesAndAllStorage(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var type : types()) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(type,human,3); var state = DragonForms.state(dragon); state.dragonmaid$setKnowledgeLevel(4);
                state.dragonmaid$getAccessories().setItem(4,new ItemStack(ModItems.GUARDIAN_TAG.get()));
                state.dragonmaid$getStorage().setItem(0,new ItemStack(Items.DIAMOND,7)); state.dragonmaid$getStorage().setItem(26,new ItemStack(Items.BOOK,11));
                state.dragonmaid$getStorage().setPickupMode(DragonStorage.PickupMode.MATCHING);
                var hands = com.example.dragonmaid.accessory.DragonHands.inventory(dragon);
                hands.setItem(0, new ItemStack(Items.IRON_SWORD));
                hands.setItem(1, new ItemStack(Items.SHIELD));
                var accessories = state.dragonmaid$getAccessories().save(); var storage = state.dragonmaid$getStorage().save();
                var uuid = dragon.getUUID(); var horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get()); f.owner.setItemInHand(InteractionHand.MAIN_HAND,horn);
                h.assertTrue(horn.getItem().interactLivingEntity(horn,f.owner,dragon,InteractionHand.MAIN_HAND).consumesAction() && dragon.isRemoved(),"Native horn failed capture");
                horn = ItemStack.of(horn.save(new CompoundTag())); f.owner.setItemInHand(InteractionHand.MAIN_HAND,horn);
                var floor = BlockPos.containing(f.owner.position().add(4,-2,0)); h.getLevel().setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
                horn.useOn(new UseOnContext(f.owner,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(floor),Direction.UP,floor,false)));
                var entity = h.getLevel().getEntity(uuid); h.assertTrue(entity instanceof EntityDragonBase,"Native horn lost identity");
                var restored = (EntityDragonBase)entity; f.dragons.add(restored); var loaded = DragonForms.state(restored);
                h.assertTrue(DragonStorage.pickupMode(restored) == DragonStorage.PickupMode.MATCHING
                        && com.example.dragonmaid.accessory.DragonHands.mainHand(restored).is(Items.IRON_SWORD)
                        && com.example.dragonmaid.accessory.DragonHands.offHand(restored).is(Items.SHIELD),
                        "Horn discarded hands or pickup setting");
                h.assertTrue(loaded.dragonmaid$getKnowledgeLevel() == 4 && loaded.dragonmaid$getAccessories().save().equals(accessories)
                        && loaded.dragonmaid$getStorage().save().equals(storage) && DragonForms.isHumanoid(restored) == human,
                        "Native horn lost rank, locked equipment, storage or form");
                h.assertTrue(DragonAccessories.unlockedSlots(restored) == 5 && DragonStorage.unlockedSlots(restored) == 27,
                        "Native horn changed the capacity at the preserved legacy rank");
                h.getLevel().setBlockAndUpdate(floor,Blocks.AIR.defaultBlockState()); restored.discard();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void injuryRetainsStorageAndExecutionDropsLockedStorageAndAccessoriesExactlyOnce(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(1),true,3); var state = DragonForms.state(dragon);
            String marker = UUID.randomUUID().toString(); var diamonds = new ItemStack(Items.DIAMOND,7); diamonds.getOrCreateTag().putString("DragonPagesDrop",marker);
            var tag = new ItemStack(ModItems.GUARDIAN_TAG.get()); tag.getOrCreateTag().putString("DragonPagesDrop",marker);
            state.dragonmaid$getStorage().setItem(26,diamonds); state.dragonmaid$getAccessories().setItem(4,tag);
            dragon.setHealth(0); dragon.setModelDead(true);
            h.assertTrue(state.dragonmaid$getStorage().getItem(26).getCount() == 7 && dropped(h,dragon,marker) == 0,
                    "Recoverable injury dropped locked equipment/storage");
            state.dragonmaid$setExecuted(true);
            h.assertTrue(state.dragonmaid$getStorage().isEmpty() && state.dragonmaid$getAccessories().isEmpty()
                    && dropped(h,dragon,marker) == 8,"Execution did not drop preserved storage and legacy accessory once");
            dragon.remove(Entity.RemovalReason.KILLED);
            h.assertTrue(dropped(h,dragon,marker) == 8,"Final native removal duplicated storage drops");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void allPageTransformPathsRequireCurrentOwnedMatchingMenuAndCloseAfterSuccess(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(1),false,3);
            for (int page = 0; page < 3; page++) {
                DragonForms.state(dragon).dragonmaid$setHumanoid(false); dragon.setOnGround(true);
                AbstractContainerMenu menu = page == 0 ? new ContainerDragon(110,dragon.dragonInventory,f.owner.getInventory(),dragon)
                        : page == 1 ? new AccessoryMenu(111,f.owner.getInventory(),dragon) : new KnowledgeMenu(112,f.owner.getInventory(),dragon);
                f.owner.containerMenu = menu;
                if (page == 0) {
                    h.assertTrue(!new DragonNetwork.Action(menu.containerId,dragon.getId(),UUID.randomUUID(),false).applyFor(f.owner)
                            && !new DragonNetwork.Action(menu.containerId+1,dragon.getId(),dragon.getUUID(),false).applyFor(f.owner),"Forged native transformation request succeeded");
                }
                f.owner.setGameMode(GameType.SPECTATOR);
                h.assertTrue(!(page == 0 ? new DragonNetwork.Action(menu.containerId,dragon.getId(),dragon.getUUID(),false).applyFor(f.owner)
                        : menu.clickMenuButton(f.owner,3)) && !DragonForms.isHumanoid(dragon),"Spectator transformed dragon through page");
                f.owner.setGameMode(GameType.SURVIVAL); f.owner.containerMenu = f.owner.inventoryMenu;
                h.assertTrue(!(page == 0 ? new DragonNetwork.Action(menu.containerId,dragon.getId(),dragon.getUUID(),false).applyFor(f.owner)
                        : menu.clickMenuButton(f.owner,3)) && !DragonForms.isHumanoid(dragon),"Stale menu transformed dragon");
                f.owner.containerMenu = menu;
                h.assertTrue(page == 0 ? new DragonNetwork.Action(menu.containerId,dragon.getId(),dragon.getUUID(),false).applyFor(f.owner)
                        : menu.clickMenuButton(f.owner,3),"Valid current owned page could not transform");
                h.assertTrue(DragonForms.isHumanoid(dragon) && f.owner.containerMenu == f.owner.inventoryMenu,"Successful transformation did not close page");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void actualPageNavigationPreservesDragonContainersAndRejectsStaleSource(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(1),true,3);
            var details = new ContainerDragon(113,dragon.dragonInventory,f.owner.getInventory(),dragon); f.owner.containerMenu = details;
            h.assertTrue(new AccessoryMenuAction(details.containerId,dragon.getId(),dragon.getUUID()).openFor(f.owner)
                    && f.owner.containerMenu instanceof AccessoryMenu,"Details could not open equipment through actual request");
            var equipment = (AccessoryMenu)f.owner.containerMenu;
            h.assertTrue(equipment.clickMenuButton(f.owner,2) && f.owner.containerMenu instanceof KnowledgeMenu,"Equipment could not open knowledge page");
            var knowledge = (KnowledgeMenu)f.owner.containerMenu;
            h.assertTrue(knowledge.clickMenuButton(f.owner,2) && f.owner.containerMenu instanceof AccessoryMenu,"Knowledge could not return to equipment");
            h.assertTrue(!equipment.clickMenuButton(f.owner,2),"Stale equipment object opened a page");
            var returned = (AccessoryMenu)f.owner.containerMenu;
            h.assertTrue(returned.clickMenuButton(f.owner,1) && f.owner.containerMenu instanceof ContainerDragon,"Equipment could not return to original details");
            var finalDetails = (DragonDetailsMenu)f.owner.containerMenu;
            h.assertTrue(finalDetails.dragonmaid$viewDragon() == dragon && finalDetails.dragonmaid$accessories()
                    == DragonForms.state(dragon).dragonmaid$getAccessories(),"Navigation changed the dragon or its equipment container");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "dragon_pages")
    public static void futureStorageAdapterActivatesExactlyItsLocalSlotsAndPreservesContentsOnRemoval(GameTestHelper h) throws Exception {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(1),true,3); var state = DragonForms.state(dragon); state.dragonmaid$setKnowledgeLevel(2);
            var adapterId = new ResourceLocation("dragonmaid","gametest_storage_"+UUID.randomUUID().toString().replace("-",""));
            String marker = adapterId.toString();
            DragonAccessories.registerAdapter(adapterId,stack -> stack.is(Items.LEATHER) && stack.hasTag()
                    && marker.equals(stack.getTag().getString("DragonPagesStorage"))
                    ? new com.example.dragonmaid.accessory.DragonAccessoryBehavior() {
                        @Override public int storageSlots(ItemStack stack,EntityDragonBase target) { return 2; }
                    } : null);
            try {
                var capacity = new ItemStack(Items.LEATHER); capacity.getOrCreateTag().putString("DragonPagesStorage",marker);
                state.dragonmaid$getAccessories().setItem(0,capacity);
                var menu = new AccessoryMenu(115,f.owner.getInventory(),dragon); f.owner.containerMenu = menu;
                h.assertTrue(DragonStorage.unlockedSlots(dragon) == 20,"Storage adapter did not add slots beyond the knowledge rows");
                for (int slot = 0; slot < 27; slot++) h.assertTrue(menu.getSlot(AccessoryMenu.STORAGE_START+slot).isActive() == (slot < 20),
                        "Future storage used global menu index rather than its local slot index");
                h.assertTrue(!menu.getSlot(6).mayPlace(capacity.copy()),"Two future capacity effects bypassed storage mutual exclusion");
                f.owner.getInventory().clearContent(); menu.setCarried(new ItemStack(Items.DIAMOND,7)); menu.clicked(AccessoryMenu.STORAGE_START,0,ClickType.PICKUP,f.owner);
                h.assertTrue(menu.getCarried().isEmpty() && state.dragonmaid$getStorage().getItem(0).getCount() == 7,"Actual storage click failed positive capacity control");
                menu.quickMoveStack(f.owner,AccessoryMenu.STORAGE_START);
                h.assertTrue(state.dragonmaid$getStorage().getItem(0).isEmpty() && f.owner.getInventory().countItem(Items.DIAMOND) == 7,
                        "Actual storage Shift did not preserve item count");
                state.dragonmaid$getStorage().setItem(0,new ItemStack(Items.DIAMOND,3));
                menu.setCarried(new ItemStack(Items.DIAMOND)); menu.clicked(0,0,ClickType.PICKUP_ALL,f.owner);
                h.assertTrue(menu.getCarried().getCount() == 11 && state.dragonmaid$getStorage().getItem(0).isEmpty()
                        && f.owner.getInventory().countItem(Items.DIAMOND) == 0,
                        "Double click did not collect matching items from both visible inventories");
                menu.clicked(AccessoryMenu.STORAGE_START,0,ClickType.PICKUP,f.owner); menu.quickMoveStack(f.owner,AccessoryMenu.STORAGE_START);
                h.assertTrue(menu.getCarried().isEmpty() && f.owner.getInventory().countItem(Items.DIAMOND) == 11,
                        "Active storage click/Shift round trip lost or duplicated double-clicked items");
                state.dragonmaid$getStorage().setItem(19,new ItemStack(Items.BOOK,4));
                state.dragonmaid$getAccessories().setItem(0,ItemStack.EMPTY);
                h.assertTrue(DragonStorage.unlockedSlots(dragon) == 18 && !menu.getSlot(AccessoryMenu.STORAGE_START+19).isActive()
                        && state.dragonmaid$getStorage().getItem(19).getCount() == 4,"Removing capacity deleted stored contents or left access open");
                state.dragonmaid$getAccessories().setItem(0,capacity.copy());
                h.assertTrue(menu.getSlot(AccessoryMenu.STORAGE_START+19).isActive() && menu.getSlot(AccessoryMenu.STORAGE_START+19).mayPickup(f.owner),"Re-equipping capacity failed to restore stored item access");
                menu.quickMoveStack(f.owner,AccessoryMenu.STORAGE_START+19);
                h.assertTrue(f.owner.getInventory().countItem(Items.BOOK) == 4,"Reopened future storage lost preserved contents");
                state.dragonmaid$getAccessories().setItem(0,ItemStack.EMPTY); menu.removed(f.owner);
            } finally {
                var field = DragonAccessories.class.getDeclaredField("ADAPTERS"); field.setAccessible(true);
                var adapters = (java.util.List<?>)field.get(null);
                for (var entry : new java.util.ArrayList<>(adapters)) {
                    var id = entry.getClass().getDeclaredMethod("id"); id.setAccessible(true);
                    if (adapterId.equals(id.invoke(entry))) adapters.remove(entry);
                }
                DragonAccessories.refresh(dragon);
            }
        }
        h.succeed();
    }

    private static List<EntityType<? extends EntityDragonBase>> types() { return List.of(IafEntityRegistry.LIGHTNING_DRAGON.get(),IafEntityRegistry.FIRE_DRAGON.get(),IafEntityRegistry.ICE_DRAGON.get()); }
    private static ItemStack enchanted(boolean cursed) {
        var stack = new ItemStack(Items.ENCHANTED_BOOK);
        EnchantedBookItem.addEnchantment(stack,new EnchantmentInstance(cursed ? Enchantments.BINDING_CURSE : Enchantments.SHARPNESS,1)); return stack;
    }
    private static int dropped(GameTestHelper h,EntityDragonBase dragon,String marker) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class,dragon.getBoundingBox().inflate(12),
                e -> e.getItem().hasTag() && marker.equals(e.getItem().getTag().getString("DragonPagesDrop")))
                .stream().mapToInt(e -> e.getItem().getCount()).sum();
    }
    private static void drag(AbstractContainerMenu menu,ServerPlayer owner,int slot) {
        menu.clicked(-999,AbstractContainerMenu.getQuickcraftMask(0,0),ClickType.QUICK_CRAFT,owner);
        menu.clicked(slot,AbstractContainerMenu.getQuickcraftMask(1,0),ClickType.QUICK_CRAFT,owner);
        menu.clicked(-999,AbstractContainerMenu.getQuickcraftMask(2,0),ClickType.QUICK_CRAFT,owner);
    }

    private static final class DragonFixture implements AutoCloseable {
        private final GameTestHelper h;
        private final ServerPlayer owner;
        private final List<EntityDragonBase> dragons = new ArrayList<>();
        private final List<Zombie> targets = new ArrayList<>();
        private DragonFixture(GameTestHelper h) {
            this.h = h; owner = FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"SpeciesOwner"));
            owner.setGameMode(GameType.SURVIVAL); var horizontal = h.absoluteVec(new Vec3(4.5,0,4.5));
            owner.setPos(horizontal.x,h.getLevel().getMaxBuildHeight()-24,horizontal.z); h.getLevel().addNewPlayer(owner);
        }
        private EntityDragonBase dragon(EntityType<? extends EntityDragonBase> type,boolean human,int stage) {
            return dragon(type,human,stage,true);
        }
        private EntityDragonBase dragon(EntityType<? extends EntityDragonBase> type,boolean human,int stage,boolean learned) {
            var dragon = type.create(h.getLevel()); dragons.add(dragon);
            dragon.setAgeInDays((stage-1)*25+1); dragon.growDragon(0); dragon.tame(owner);
            dragon.setCustomName(Component.literal("Dragon pages test")); dragon.setNoAi(true); dragon.setNoGravity(true); dragon.setCommand(0);
            dragon.setPos(owner.position().add(1,0,0)); dragon.setOnGround(true);
            if (learned) DragonForms.state(dragon).dragonmaid$setKnowledge(300);
            DragonForms.state(dragon).dragonmaid$setHumanoid(human);
            h.getLevel().addFreshEntity(dragon); dragon.setHealth(dragon.getMaxHealth()); return dragon;
        }
        private Zombie target(EntityDragonBase dragon) {
            var target = EntityType.ZOMBIE.create(h.getLevel()); targets.add(target);
            target.setNoAi(true); target.setNoGravity(true); target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); target.setHealth(1000);
            var eye = dragon.getEyePosition(); target.setPos(eye.add(0,-target.getBbHeight()*0.5,5));
            h.getLevel().addFreshEntity(target); dragon.setTarget(target);
            h.assertTrue(BreathProfile.forDragon(dragon).canHit(dragon,target),"Fixture target is blocked or out of range"); return target;
        }
        @Override public void close() {
            targets.forEach(Entity::discard); dragons.forEach(Entity::discard);
            h.getLevel().removePlayerImmediately(owner,Entity.RemovalReason.DISCARDED);
        }
    }
}
