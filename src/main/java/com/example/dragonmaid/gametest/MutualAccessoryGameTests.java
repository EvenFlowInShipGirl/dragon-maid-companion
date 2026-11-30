package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.combat.BreathProfile;
import com.example.dragonmaid.combat.HumanoidCombat;
import com.example.dragonmaid.combat.MovingBreaths;
import com.example.dragonmaid.combat.SafeDragonCharges;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.ModItems;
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

/** Equipment conflicts are rejected through real native click paths, while legacy saves remain intact. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class MutualAccessoryGameTests {
    @GameTest(template = "empty", batch = "accessory_conflicts")
    public static void everyAccessoryPairUsesEffectConflictsAcrossAllSpeciesAndBothForms(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            int[] groups = {1,0,4,4,8,16,16,16,24,1};
            for (int kind = 0; kind < 3; kind++) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(types().get(kind),human,3); DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(2);
                var menu = new AccessoryMenu(91,f.owner.getInventory(),dragon); f.owner.containerMenu = menu;
                for (int current = 0; current < items().size(); current++) for (int candidate = 0; candidate < items().size(); candidate++) {
                    equip(dragon,0,items().get(current)); equip(dragon,1,null);
                    boolean expected = speciesAllows(candidate,kind)
                            && (!speciesAllows(current,kind) || (groups[current]&groups[candidate]) == 0);
                    var stack = new ItemStack(items().get(candidate));
                    h.assertTrue(DragonAccessories.accepts(stack,dragon) == expected
                                    && menu.getSlot(6).mayPlace(stack) == expected,
                            "Conflict API/slot mismatch: kind="+kind+", human="+human+", current="+current+", candidate="+candidate);
                    menu.setCarried(stack); menu.clicked(6,0,ClickType.PICKUP,f.owner);
                    h.assertTrue(menu.getCarried().isEmpty() == expected
                                    && menu.getSlot(6).getItem().isEmpty() != expected,
                            "Ordinary native click bypassed conflict or rejected compatible group");
                    h.assertTrue(menu.getSlot(5).getItem().is(items().get(current)),"Rejected insertion removed existing equipment");
                    menu.setCarried(ItemStack.EMPTY); equip(dragon,1,null);
                }
                equip(dragon,0,null); menu.removed(f.owner);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_conflicts")
    public static void shiftNumberKeyAndDragCannotBypassConflictsAndCompatibleDragWorks(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (int kind = 0; kind < 3; kind++) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(types().get(kind),human,3); DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(2);
                equip(dragon,0,ModItems.ULTIMATE_DRAGON_BREATH_DEVICE.get());
                var menu = new AccessoryMenu(92,f.owner.getInventory(),dragon); f.owner.containerMenu = menu;
                for (var conflict : List.of(speciesItems().get(kind),ModItems.DRAGON_BREATH_EMBLEM.get())) {
                    f.owner.getInventory().clearContent(); f.owner.getInventory().setItem(9,new ItemStack(conflict));
                    menu.quickMoveStack(f.owner,AccessoryMenu.PLAYER_START);
                    h.assertTrue(menu.getSlot(6).getItem().isEmpty() && count(menu,conflict) == 1
                                    && DragonForms.state(dragon).dragonmaid$getAccessories().countItem(conflict) == 0,
                            "Shift inserted conflicting item or lost it");
                    DragonForms.state(dragon).dragonmaid$getStorage().clearContent();
                    f.owner.getInventory().clearContent(); f.owner.getInventory().setItem(0,new ItemStack(conflict));
                    menu.clicked(6,0,ClickType.SWAP,f.owner);
                    h.assertTrue(menu.getSlot(6).getItem().isEmpty() && f.owner.getInventory().getItem(0).is(conflict)
                                    && count(menu,conflict) == 1,
                            "Number-key swap bypassed conflict restriction");
                    f.owner.getInventory().clearContent(); menu.setCarried(new ItemStack(conflict)); drag(menu,f.owner,6);
                    h.assertTrue(menu.getSlot(6).getItem().isEmpty() && menu.getCarried().is(conflict)
                                    && count(menu,conflict) == 1,
                            "Native drag inserted conflicting item or consumed it"); menu.setCarried(ItemStack.EMPTY);
                }
                menu.setCarried(new ItemStack(ModItems.GUARDIAN_TAG.get())); drag(menu,f.owner,6);
                h.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(6).getItem().is(ModItems.GUARDIAN_TAG.get())
                                && count(menu,ModItems.GUARDIAN_TAG.get()) == 1,
                        "Positive native drag control could not equip a distinct effect group");
                equip(dragon,0,null); equip(dragon,1,null); menu.removed(f.owner);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_conflicts")
    public static void sameSlotUpgradeReplacementIsAllowedUnlessAnotherSlotSharesAnEffect(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(types().get(1),human,3); DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(2);
                var menu = new AccessoryMenu(93,f.owner.getInventory(),dragon); f.owner.containerMenu = menu;
                equip(dragon,0,ModItems.WARDING_EMBLEM.get());
                var upgrade = new ItemStack(ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get());
                h.assertTrue(DragonAccessories.accepts(upgrade,dragon) && DragonAccessories.accepts(upgrade,dragon,0)
                        && menu.getSlot(5).mayPlace(upgrade),"Compatible armor items or same-slot replacement were rejected");
                menu.setCarried(upgrade); menu.clicked(5,0,ClickType.PICKUP,f.owner);
                h.assertTrue(menu.getSlot(5).getItem().is(ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get())
                        && menu.getCarried().is(ModItems.WARDING_EMBLEM.get()),"Native same-slot upgrade swap lost or duplicated items");
                menu.setCarried(ItemStack.EMPTY); equip(dragon,0,ModItems.WARDING_EMBLEM.get());
                equip(dragon,1,ModItems.NATURAL_DRAGON_HEART_NECKLACE.get());
                h.assertTrue(!DragonAccessories.accepts(upgrade,dragon,0) && !menu.getSlot(5).mayPlace(upgrade),
                        "Replacing slot ignored the other regeneration necklace");
                menu.setCarried(upgrade); menu.clicked(5,0,ClickType.PICKUP,f.owner);
                h.assertTrue(menu.getCarried().is(ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get())
                        && menu.getSlot(5).getItem().is(ModItems.WARDING_EMBLEM.get()),"Rejected upgrade changed equipped or carried item");
                menu.setCarried(ItemStack.EMPTY); equip(dragon,0,ModItems.STEAMING_DRINK.get()); equip(dragon,1,null);
                var ultimate = new ItemStack(ModItems.ULTIMATE_DRAGON_BREATH_DEVICE.get());
                h.assertTrue(menu.getSlot(5).mayPlace(ultimate),"Sole species-damage item could not be replaced by ultimate");
                equip(dragon,1,ModItems.DRAGON_BREATH_EMBLEM.get());
                h.assertTrue(!menu.getSlot(5).mayPlace(ultimate),"Ultimate replacement ignored another timing item");
                equip(dragon,0,null); equip(dragon,1,null); menu.removed(f.owner);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_conflicts")
    public static void armorBonusesStackWhileOtherSharedEffectsRemainExclusive(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var type : types()) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(type,human,3);
                DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(3);
                var menu = new AccessoryMenu(97,f.owner.getInventory(),dragon); f.owner.containerMenu = menu;
                equip(dragon,0,ModItems.WARDING_EMBLEM.get());
                var heart = new ItemStack(ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get());
                h.assertTrue(DragonAccessories.accepts(heart,dragon) && menu.getSlot(6).mayPlace(heart),
                        "Pure armor must coexist with armor plus regeneration");
                menu.setCarried(heart); menu.clicked(6,0,ClickType.PICKUP,f.owner);
                h.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(6).getItem().is(ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get()),
                        "Real menu click rejected compatible armor necklace");
                var pendant = new ItemStack(ModItems.GUARDIAN_PENDANT.get());
                h.assertTrue(DragonAccessories.accepts(pendant,dragon) && menu.getSlot(7).mayPlace(pendant),
                        "Armor plus owner protection must coexist with armor plus regeneration");
                menu.setCarried(pendant); menu.clicked(7,0,ClickType.PICKUP,f.owner);
                h.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(7).getItem().is(ModItems.GUARDIAN_PENDANT.get()),
                        "Real menu click rejected compatible armor pendant");
                for (int stage = 1; stage <= 5; stage++) {
                    dragon.setAgeInDays((stage-1)*25+1); dragon.growDragon(0);
                    var armor = dragon.getAttribute(Attributes.ARMOR).getModifier(UUID.fromString("ad50241b-983f-4b85-9134-e89459abe1e0"));
                    h.assertTrue(armor != null && armor.getAmount() == 3 * AccessoryTrioGameTests.expectedArmor(stage),
                            "Three armor bonuses did not sum at stage " + stage + ", human=" + human);
                    near(h, dragon.getAttributeValue(Attributes.ARMOR_TOUGHNESS),
                            3 * AccessoryTrioGameTests.expectedToughness(stage), "Three toughness bonuses did not sum");
                }
                h.assertTrue(!DragonAccessories.accepts(new ItemStack(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()),dragon,0),
                        "Shared regeneration should still block equipment");
                h.assertTrue(!DragonAccessories.accepts(new ItemStack(ModItems.GUARDIAN_TAG.get()),dragon,0),
                        "Shared owner protection should still block equipment");
                var before = DragonForms.state(dragon).dragonmaid$getAccessories().save();
                dragon.load(dragon.saveWithoutId(new CompoundTag()));
                h.assertTrue(DragonForms.state(dragon).dragonmaid$getAccessories().save().equals(before),
                        "Reload changed armor accessories");
                var armor = dragon.getAttribute(Attributes.ARMOR).getModifier(UUID.fromString("ad50241b-983f-4b85-9134-e89459abe1e0"));
                h.assertTrue(armor != null && armor.getAmount() == 3,"Reload lost additive armor bonuses");
                near(h, dragon.getAttributeValue(Attributes.ARMOR_TOUGHNESS), 9, "Reload changed additive toughness bonuses");
                equip(dragon,1,null);
                armor = dragon.getAttribute(Attributes.ARMOR).getModifier(UUID.fromString("ad50241b-983f-4b85-9134-e89459abe1e0"));
                h.assertTrue(armor != null && armor.getAmount() == 2,"Removing one piece removed the wrong armor amount");
                near(h, dragon.getAttributeValue(Attributes.ARMOR_TOUGHNESS), 6, "Removing one piece removed the wrong toughness amount");
                h.assertTrue(DragonAccessories.accepts(new ItemStack(ModItems.WARDING_EMBLEM.get()),dragon),
                        "A second pure armor item must be allowed");
                equip(dragon,0,null); equip(dragon,1,null); equip(dragon,2,null); menu.removed(f.owner);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_conflicts")
    public static void lockedSlotsAndWrongSpeciesRetainedItemsDoNotBlockValidEquipment(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (int kind = 0; kind < 3; kind++) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(types().get(kind),human,3); var candidate = new ItemStack(speciesItems().get(kind));
                equip(dragon,3,ModItems.ULTIMATE_DRAGON_BREATH_DEVICE.get());
                h.assertTrue(DragonAccessories.accepts(candidate,dragon,0),"Locked ultimate blocked active-slot equipment");
                DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(2);
                h.assertTrue(!DragonAccessories.accepts(candidate,dragon,0),"Newly unlocked ultimate did not block same effect");
                equip(dragon,3,speciesItems().get((kind+1)%3));
                h.assertTrue(DragonAccessories.accepts(candidate,dragon,0),"Wrong-species retained NBT blocked compatible equipment");
                var menu = new AccessoryMenu(94,f.owner.getInventory(),dragon); f.owner.containerMenu = menu;
                menu.setCarried(candidate); menu.clicked(5,0,ClickType.PICKUP,f.owner);
                h.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(5).getItem().is(speciesItems().get(kind))
                                && menu.getSlot(8).getItem().is(speciesItems().get((kind+1)%3)),
                        "Native click removed wrong-species retained item or refused valid insertion");
                equip(dragon,0,null); equip(dragon,3,null); menu.removed(f.owner);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_conflicts")
    public static void legacyConflictingNbtStaysIntactAndEffectsStillDoNotStack(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (int kind = 0; kind < 3; kind++) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(types().get(kind),human,3); DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(1);
                equip(dragon,0,ModItems.ULTIMATE_DRAGON_BREATH_DEVICE.get()); equip(dragon,1,speciesItems().get(kind));
                equip(dragon,2,ModItems.DRAGON_BREATH_EMBLEM.get()); equip(dragon,3,ModItems.WARDING_EMBLEM.get());
                equip(dragon,4,ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get());
                var before = DragonForms.state(dragon).dragonmaid$getAccessories().save();
                var saved = dragon.saveWithoutId(new CompoundTag()); dragon.load(saved);
                h.assertTrue(DragonForms.state(dragon).dragonmaid$getAccessories().save().equals(before),
                        "Loading legacy conflicting NBT deleted or moved equipment");
                near(h,DragonAccessories.breathDamageMultiplier(dragon),kind == 0 ? 1.3 : 1.5,
                        "Legacy conflicting damage effects stacked");
                var armor = dragon.getAttribute(Attributes.ARMOR).getModifier(UUID.fromString("ad50241b-983f-4b85-9134-e89459abe1e0"));
                h.assertTrue(armor == null,"Retained fourth/fifth legacy accessory slots remained active");
                equip(dragon,0,ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get());
                equip(dragon,1,ModItems.WARDING_EMBLEM.get());
                equip(dragon,2,ModItems.NATURAL_DRAGON_HEART_NECKLACE.get());
                var regenerationBefore = DragonForms.state(dragon).dragonmaid$getAccessories().save();
                dragon.load(dragon.saveWithoutId(new CompoundTag()));
                h.assertTrue(DragonForms.state(dragon).dragonmaid$getAccessories().save().equals(regenerationBefore),
                        "Loading two legacy regeneration necklaces removed equipment");
                armor = dragon.getAttribute(Attributes.ARMOR).getModifier(UUID.fromString("ad50241b-983f-4b85-9134-e89459abe1e0"));
                h.assertTrue(armor != null && armor.getAmount() == 6,"Legacy active armor bonuses did not stack");
                dragon.setHealth(dragon.getMaxHealth()-10); float health = dragon.getHealth();
                for (int tick = 0; tick < 50; tick++) DragonAccessories.serverTick(dragon);
                near(h,dragon.getHealth()-health,1,"Legacy regeneration necklace changed base regeneration amount");
                h.assertTrue(DragonForms.state(dragon).dragonmaid$getAccessories().save().equals(regenerationBefore),"Conflict refresh consumed legacy equipment");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_conflicts")
    public static void nativeHornRestorationStillRejectsFurtherMatchingEquipment(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (int kind = 0; kind < 3; kind++) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(types().get(kind),human,3); DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(2);
                equip(dragon,0,ModItems.ULTIMATE_DRAGON_BREATH_DEVICE.get()); var uuid = dragon.getUUID();
                var horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get()); f.owner.setItemInHand(InteractionHand.MAIN_HAND,horn);
                h.assertTrue(horn.getItem().interactLivingEntity(horn,f.owner,dragon,InteractionHand.MAIN_HAND).consumesAction()
                        && dragon.isRemoved(),"Native horn rejected test dragon");
                horn = ItemStack.of(horn.save(new CompoundTag())); f.owner.setItemInHand(InteractionHand.MAIN_HAND,horn);
                var floor = BlockPos.containing(f.owner.position().add(4,-2,0)); h.getLevel().setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
                horn.useOn(new UseOnContext(f.owner,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(floor),Direction.UP,floor,false)));
                var entity = h.getLevel().getEntity(uuid); h.assertTrue(entity instanceof EntityDragonBase,"Native horn lost identity");
                var restored = (EntityDragonBase)entity; f.dragons.add(restored); var menu = new AccessoryMenu(95,f.owner.getInventory(),restored); f.owner.containerMenu = menu;
                h.assertTrue(menu.getSlot(6).isActive() && DragonForms.isHumanoid(restored) == human,"Horn lost knowledge or form");
                for (var conflict : List.of(speciesItems().get(kind),ModItems.DRAGON_BREATH_EMBLEM.get(),ModItems.ULTIMATE_DRAGON_BREATH_DEVICE.get())) {
                    var stack = new ItemStack(conflict);
                    h.assertTrue(!DragonAccessories.accepts(stack,restored) && !menu.getSlot(6).mayPlace(stack),"Horn restore forgot existing effect conflicts");
                    menu.setCarried(stack); menu.clicked(6,0,ClickType.PICKUP,f.owner);
                    h.assertTrue(menu.getCarried().is(conflict) && menu.getSlot(6).getItem().isEmpty(),"Click bypassed restored conflict restriction");
                    menu.setCarried(ItemStack.EMPTY);
                }
                menu.removed(f.owner); h.getLevel().setBlockAndUpdate(floor,Blocks.AIR.defaultBlockState()); restored.discard();
            }
        }
        h.succeed();
    }

    private static List<Item> items() { return List.of(ModItems.GUARDIAN_TAG.get(),ModItems.WARDING_EMBLEM.get(),ModItems.NATURAL_DRAGON_HEART_NECKLACE.get(),ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get(),ModItems.DRAGON_BREATH_EMBLEM.get(),ModItems.LIGHTNING_DISCHARGE_DEVICE.get(),ModItems.STEAMING_DRINK.get(),ModItems.ICY_DRINK.get(),ModItems.ULTIMATE_DRAGON_BREATH_DEVICE.get(),ModItems.GUARDIAN_PENDANT.get()); }
    private static List<Item> speciesItems() { return List.of(ModItems.LIGHTNING_DISCHARGE_DEVICE.get(),ModItems.STEAMING_DRINK.get(),ModItems.ICY_DRINK.get()); }
    private static List<EntityType<? extends EntityDragonBase>> types() { return List.of(IafEntityRegistry.LIGHTNING_DRAGON.get(),IafEntityRegistry.FIRE_DRAGON.get(),IafEntityRegistry.ICE_DRAGON.get()); }
    private static boolean speciesAllows(int item,int kind) { return item < 5 || item > 7 || item-5 == kind; }
    private static void equip(EntityDragonBase dragon,int slot,Item item) { DragonForms.state(dragon).dragonmaid$getAccessories().setItem(slot,item == null ? ItemStack.EMPTY : new ItemStack(item)); }
    private static void near(GameTestHelper h,double actual,double expected,String message) { h.assertTrue(Math.abs(actual-expected) < 0.005,message+": actual="+actual+", expected="+expected); }
    private static int count(AccessoryMenu menu,Item item) {
        int total = menu.getCarried().is(item) ? menu.getCarried().getCount() : 0;
        for (var slot : menu.slots) if (slot.getItem().is(item)) total += slot.getItem().getCount();
        return total;
    }
    private static void drag(AccessoryMenu menu,ServerPlayer owner,int slot) {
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
            var dragon = type.create(h.getLevel()); dragons.add(dragon);
            dragon.setAgeInDays((stage-1)*25+1); dragon.growDragon(0); dragon.tame(owner);
            dragon.setNoAi(true); dragon.setNoGravity(true); dragon.setCommand(0);
            dragon.setPos(owner.position().add(1,0,0)); dragon.setOnGround(true);
            DragonForms.state(dragon).dragonmaid$setKnowledge(300); DragonForms.state(dragon).dragonmaid$setHumanoid(human);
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
