package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.learning.Knowledge;
import com.example.dragonmaid.menu.AccessoryMenu;
import com.example.dragonmaid.network.AccessoryMenuAction;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonPart;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.github.alexthe666.iceandfire.inventory.ContainerDragon;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class AccessoryGameTests {
    @GameTest(template = "empty", batch = "accessories")
    public static void slotsFollowRealGrowthAndThreeKnowledgeRanks(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            var dragon = f.dragon(IafEntityRegistry.FIRE_DRAGON.get(), false);
            var state = DragonForms.state(dragon);
            h.assertTrue(state.dragonmaid$getAccessories().getContainerSize() == DragonAccessories.MAX_SLOTS,
                    "Saved accessory capacity differs from the five-slot layout");
            for (int stage = 1; stage <= 5; stage++) {
                dragon.setAgeInDays((stage - 1) * 25);
                for (int rank = 0; rank <= 5; rank++) {
                    state.dragonmaid$setKnowledge(rank == 0 ? 0 : 300);
                    state.dragonmaid$setKnowledgeLevel(rank);
                    int expected = (stage >= 3 ? 2 : 1) + Math.min(3, rank);
                    h.assertTrue(dragon.getDragonStage() == stage && DragonAccessories.unlockedSlots(dragon) == expected,
                            "Wrong accessory capacity at stage " + stage + ", rank " + rank);
                }
            }
            h.assertTrue(DragonAccessories.accepts(guardian())
                            && !DragonAccessories.accepts(ItemStack.EMPTY)
                            && !DragonAccessories.accepts(new ItemStack(Items.NAME_TAG)),
                    "Accessory expansion accepted an unsupported item");
            h.assertTrue(guardian().getMaxStackSize() == 1 && state.dragonmaid$getAccessories().getMaxStackSize() == 1,
                    "Accessory expansion changed the stack cap");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessories")
    public static void guardianBlocksOwnerMeleeAndIndirectSourcesForEveryDragonForm(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            for (var type : species()) for (boolean human : new boolean[]{false, true}) {
                var dragon = f.dragon(type, human);
                equip(dragon);
                var arrow = new Arrow(h.getLevel(), f.owner);
                var trident = new ThrownTrident(h.getLevel(), f.owner, new ItemStack(Items.TRIDENT));
                var sources = List.of(dragon.damageSources().playerAttack(f.owner),
                        dragon.damageSources().arrow(arrow, f.owner),
                        dragon.damageSources().trident(trident, f.owner),
                        dragon.damageSources().explosion(arrow, f.owner),
                        dragon.damageSources().indirectMagic(arrow, f.owner));
                for (var source : sources) {
                    resetDamage(dragon);
                    dragon.setInSittingPose(true);
                    dragon.sleepProgress = 20;
                    dragon.setCommand(1);
                    float health = dragon.getHealth();
                    var armor = dragon.dragonInventory.createTag();
                    boolean hurt = dragon.hurt(source, 15);
                    h.assertTrue(!hurt && dragon.getHealth() == health && dragon.hurtTime == 0,
                            "Guardian allowed owner damage " + label(dragon) + " " + source.getMsgId());
                    h.assertTrue(dragon.isSleeping() && dragon.sleepProgress == 20 && dragon.getCommand() == 1
                                    && dragon.getTarget() == null && dragon.getLastHurtByMob() == null,
                            "Ignored damage woke/retaliated " + label(dragon) + " " + source.getMsgId());
                    h.assertTrue(dragon.dragonInventory.createTag().equals(armor),
                            "Ignored owner damage changed dragon armor");
                }
                arrow.discard();
                trident.discard();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessories")
    public static void protectionEndsOnRemovalAndDoesNotBlockForeignOrEnvironmentalDamage(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            var dragon = f.dragon(IafEntityRegistry.ICE_DRAGON.get(), true);
            equip(dragon);
            var arrow = new Arrow(h.getLevel(), f.stranger);
            var sources = List.of(dragon.damageSources().playerAttack(f.stranger),
                    dragon.damageSources().arrow(arrow, f.stranger), dragon.damageSources().magic());
            for (var source : sources) assertDamages(h, dragon, source, "Foreign/environment damage was blocked");
            DragonForms.state(dragon).dragonmaid$getAccessories().removeItemNoUpdate(0);
            assertDamages(h, dragon, dragon.damageSources().playerAttack(f.owner),
                    "Removing guardian did not immediately restore owner damage");
            equip(dragon);
            dragon.tame(f.stranger);
            assertDamages(h, dragon, dragon.damageSources().playerAttack(f.owner),
                    "Old owner retained protection after ownership changed");
            resetDamage(dragon);
            h.assertTrue(!dragon.hurt(dragon.damageSources().playerAttack(f.stranger), 10),
                    "New owner did not receive protection");
            arrow.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessories")
    public static void nativeDragonPartForwardsToGuardianProtection(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            var dragon = f.dragon(IafEntityRegistry.FIRE_DRAGON.get(), false);
            equip(dragon);
            var part = new EntityDragonPart(dragon, 1, 0, 0, 1, 1, 1);
            try {
                float health = dragon.getHealth();
                h.assertTrue(!part.hurt(dragon.damageSources().playerAttack(f.owner), 10)
                                && dragon.getHealth() == health,
                        "Multipart hit bypassed owner protection");
                resetDamage(dragon);
                h.assertTrue(part.hurt(dragon.damageSources().playerAttack(f.stranger), 10)
                                && dragon.getHealth() < health,
                        "Multipart protection also blocked foreign damage");
            } finally { part.discard(); }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessories")
    public static void accessoriesAndCustomDataSurviveReloadFormChangesAndRecovery(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            for (var type : species()) for (boolean human : new boolean[]{false, true}) {
                var original = f.dragon(type, human);
                var stack = guardian();
                stack.setHoverName(Component.literal("My dragon's guardian"));
                stack.getOrCreateTag().putString("AccessoryQa", UUID.randomUUID().toString());
                DragonForms.state(original).dragonmaid$getAccessories().setItem(0, stack);
                original.setHealth(1);
                original.hurt(original.damageSources().magic(), 1000);
                h.assertTrue(HumanoidLife.isInjured(original)
                                && ItemStack.isSameItemSameTags(accessory(original), stack),
                        "Recoverable injury dropped/lost accessory " + label(original));
                var restored = type.create(h.getLevel());
                f.dragons.add(restored);
                restored.load(original.saveWithoutId(new CompoundTag()));
                h.assertTrue(HumanoidLife.isInjured(restored)
                                && ItemStack.isSameItemSameTags(accessory(restored), stack)
                                && accessory(restored).getCount() == 1,
                        "Entity reload lost injury/accessory/custom data " + label(restored));
                for (boolean form : new boolean[]{!human, human}) {
                    DragonForms.state(restored).dragonmaid$setHumanoid(form);
                    h.assertTrue(ItemStack.isSameItemSameTags(accessory(restored), stack),
                            "Changing form reset equipped accessory");
                }
                restored.setHealth(10);
                h.assertTrue(!restored.hurt(restored.damageSources().playerAttack(f.owner), 5)
                                && restored.getHealth() == 10,
                        "Guardian stopped protecting a recovering dragon");
                assertDamages(h, restored, restored.damageSources().playerAttack(f.stranger),
                        "Recovering guardian made dragon immune to everyone");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessories", timeoutTicks = 40)
    public static void nativeHornRoundTripPreservesAccessoryInBothForms(GameTestHelper h) {
        var f = new Fixture(h);
        var horns = new ArrayList<ItemStack>();
        var uuids = new ArrayList<UUID>();
        var forms = new ArrayList<Boolean>();
        try {
            for (var type : species()) for (boolean human : new boolean[]{false, true}) {
                var dragon = f.dragon(type, human);
                equip(dragon);
                var fifth = new ItemStack(ModItems.WARDING_EMBLEM.get());
                fifth.getOrCreateTag().putString("FifthSlot", dragon.getUUID().toString());
                DragonForms.state(dragon).dragonmaid$getAccessories().setItem(4, fifth);
                var nativeParts = new ArrayList<EntityDragonPart>();
                if (!human) {
                    dragon.resetParts(dragon.getRenderSize() / 3F);
                    for (var field : EntityDragonBase.class.getDeclaredFields()) {
                        if (!EntityDragonPart.class.isAssignableFrom(field.getType())) continue;
                        field.setAccessible(true);
                        try {
                            if (field.get(dragon) instanceof EntityDragonPart part) nativeParts.add(part);
                        } catch (IllegalAccessException e) { throw new AssertionError(e); }
                    }
                    h.assertTrue(!nativeParts.isEmpty(), "Horn regression needs real native dragon parts");
                }
                var horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get());
                f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
                var result = horn.getItem().interactLivingEntity(horn, f.owner, dragon, InteractionHand.MAIN_HAND);
                h.assertTrue(result.consumesAction() && dragon.isRemoved(),
                        "Native horn did not capture accessory dragon " + label(dragon));
                h.assertTrue(nativeParts.stream().allMatch(Entity::isRemoved),
                        "Accessory removal hook skipped native multipart cleanup during horn capture");
                horns.add(ItemStack.of(horn.save(new CompoundTag())));
                uuids.add(dragon.getUUID());
                forms.add(human);
            }
        } catch (Throwable error) { f.close(); throw error; }
        h.runAfterDelay(5, () -> {
            try (f) {
                for (int i = 0; i < horns.size(); i++) {
                    var horn = horns.get(i);
                    f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
                    var floor = h.absolutePos(new BlockPos(4 + i * 3, 18, 4));
                    h.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                    horn.useOn(new UseOnContext(f.owner, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false)));
                    var entity = h.getLevel().getEntity(uuids.get(i));
                    h.assertTrue(entity instanceof EntityDragonBase, "Horn did not restore the same dragon UUID");
                    var restored = (EntityDragonBase) entity;
                    f.dragons.add(restored);
                    h.assertTrue(DragonForms.isHumanoid(restored) == forms.get(i)
                                    && accessory(restored).is(ModItems.GUARDIAN_TAG.get())
                                    && accessory(restored).getCount() == 1 && restored.isOwnedBy(f.owner),
                            "Horn lost accessory, owner or form");
                    var fifth = DragonForms.state(restored).dragonmaid$getAccessories().getItem(4);
                    h.assertTrue(fifth.is(ModItems.WARDING_EMBLEM.get()) && fifth.getCount() == 1
                                    && fifth.getOrCreateTag().getString("FifthSlot").equals(uuids.get(i).toString()),
                            "Horn lost or rewrote the locked fifth accessory");
                    resetDamage(restored);
                    h.assertTrue(!restored.hurt(restored.damageSources().playerAttack(f.owner), 10),
                            "Restored horn accessory did not protect its owner");
                    h.getLevel().setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState());
                }
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "accessories")
    public static void lockedAndUnknownItemsRemainSavedButInactive(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            var dragon = f.dragon(IafEntityRegistry.FIRE_DRAGON.get(), true);
            var inventory = DragonForms.state(dragon).dragonmaid$getAccessories();
            var entries = new ListTag();
            var reserved = guardian().save(new CompoundTag());
            reserved.putByte("Slot", (byte) 3);
            reserved.putByte("Count", (byte) 32);
            entries.add(reserved);
            var unknown = new ItemStack(Items.NAME_TAG).save(new CompoundTag());
            unknown.putByte("Slot", (byte) 0);
            entries.add(unknown);
            var invalid = guardian().save(new CompoundTag());
            invalid.putByte("Slot", (byte) 255);
            entries.add(invalid);
            var missingSlot = guardian().save(new CompoundTag());
            entries.add(missingSlot);
            inventory.load(entries);
            h.assertTrue(inventory.getItem(0).is(Items.NAME_TAG) && inventory.getItem(3).is(ModItems.GUARDIAN_TAG.get())
                            && inventory.getItem(3).getCount() == 1 && inventory.save().size() == 2,
                    "Malformed slot/count handling lost retained unknown items or created extras");
            assertDamages(h, dragon, dragon.damageSources().playerAttack(f.owner),
                    "Locked/unsupported accessory incorrectly protected owner damage");
            var saved = dragon.saveWithoutId(new CompoundTag());
            var restored = IafEntityRegistry.FIRE_DRAGON.get().create(h.getLevel());
            f.dragons.add(restored);
            restored.load(saved);
            var restoredInventory = DragonForms.state(restored).dragonmaid$getAccessories();
            h.assertTrue(restoredInventory.save().equals(inventory.save()),
                    "Entity reload omitted locked or unknown accessory data");
            DragonForms.state(restored).dragonmaid$setKnowledgeLevel(2);
            resetDamage(restored);
            h.assertTrue(!restored.hurt(restored.damageSources().playerAttack(f.owner), 8),
                    "Knowledge expansion did not activate the saved fourth slot");
            DragonForms.state(restored).dragonmaid$setKnowledgeLevel(1);
            assertDamages(h, restored, restored.damageSources().playerAttack(f.owner),
                    "Relocked accessory continued protecting owner damage");
            inventory.clearContent();
            inventory.setItem(0, new ItemStack(ModItems.GUARDIAN_TAG.get(), 64));
            h.assertTrue(inventory.getItem(0).getCount() == 1, "Direct inventory insertion escaped stack cap");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessories")
    public static void menuMovesExactlyOneAccessoryAndKeepsItWhenClosed(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            var dragon = f.dragon(IafEntityRegistry.ICE_DRAGON.get(), false);
            var menu = new AccessoryMenu(31, f.owner.getInventory(), dragon); f.owner.containerMenu = menu;
            h.assertTrue(menu.slots.size() == AccessoryMenu.HAND_END && menu.stillValid(f.owner), "Accessory menu lost slots/owner permission");
            for (int slot = 5; slot < AccessoryMenu.ACCESSORY_END; slot++) {
                h.assertTrue(menu.getSlot(slot).isActive() == (slot < 8)
                                && menu.getSlot(slot).getMaxStackSize(guardian()) == 1,
                        "Current accessory menu unlock/stack limits changed");
                h.assertTrue(!menu.getSlot(slot).mayPlace(new ItemStack(Items.NAME_TAG))
                                && !menu.getSlot(slot).mayPlace(new ItemStack(IafItemRegistry.DRAGON_BONE.get())),
                        "Menu accepts unsupported vanilla/external item");
            }
            f.owner.getInventory().setItem(0, guardian());
            f.owner.getInventory().setItem(1, guardian());
            menu.clicked(5, 0, ClickType.SWAP, f.owner);
            h.assertTrue(accessory(dragon).getCount() == 1 && f.owner.getInventory().getItem(0).isEmpty()
                            && playerGuardianCount(f.owner) == 1,
                    "Visible accessory hotkey did not equip exactly one accessory");
            menu.clicked(8, 1, ClickType.SWAP, f.owner);
            h.assertTrue(accessory(dragon).getCount() == 1 && playerGuardianCount(f.owner) == 1
                            && f.owner.getInventory().getItem(1).is(ModItems.GUARDIAN_TAG.get()) && menu.getSlot(8).getItem().isEmpty(),
                    "Locked accessory hotkey equipped or consumed the second item");
            h.assertTrue(!menu.quickMoveStack(f.owner, 5).isEmpty() && accessory(dragon).isEmpty()
                            && playerGuardianCount(f.owner) == 2,
                    "Shift-click removal lost/duplicated accessory");
            menu.setCarried(guardian());
            menu.clicked(8, 0, ClickType.PICKUP, f.owner);
            h.assertTrue(menu.getCarried().getCount() == 1 && menu.getSlot(8).getItem().isEmpty(),
                    "Ordinary click equipped a locked accessory slot");
            DragonForms.state(dragon).dragonmaid$getAccessories().setItem(3, guardian());
            menu.setCarried(ItemStack.EMPTY);
            f.owner.setGameMode(GameType.CREATIVE);
            menu.clicked(8, 2, ClickType.CLONE, f.owner);
            h.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(8).getItem().getCount() == 1,
                    "Creative clone exposed a locked retained accessory");
            f.owner.setGameMode(GameType.SURVIVAL);
            DragonForms.state(dragon).dragonmaid$getAccessories().removeItemNoUpdate(3);
            menu.setCarried(guardian());
            menu.clicked(5, 0, ClickType.PICKUP, f.owner);
            h.assertTrue(menu.getCarried().isEmpty() && accessory(dragon).getCount() == 1,
                    "Ordinary click did not equip the unlocked slot");
            menu.removed(f.owner);
            h.assertTrue(accessory(dragon).getCount() == 1 && playerGuardianCount(f.owner) == 2,
                    "Closing menu returned/duplicated the dragon-owned accessory");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessories")
    public static void menuRevokesUnsafeAccessAndAcceptsRecoverableInjury(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            var dragon = f.dragon(IafEntityRegistry.LIGHTNING_DRAGON.get(), true);
            equip(dragon);
            var menu = new AccessoryMenu(32, f.owner.getInventory(), dragon); f.owner.containerMenu = menu;
            h.assertTrue(!menu.stillValid(f.stranger) && menu.quickMoveStack(f.stranger, 5).isEmpty(),
                    "Foreign player could take an accessory");
            f.owner.setGameMode(GameType.SPECTATOR);
            assertCannotTake(h, menu, f.owner, dragon, "Spectator");
            f.owner.setGameMode(GameType.SURVIVAL);
            var near = f.owner.position();
            f.owner.setPos(near.add(20, 0, 0));
            assertCannotTake(h, menu, f.owner, dragon, "Distant owner");
            f.owner.setPos(near);
            f.owner.setHealth(0);
            assertCannotTake(h, menu, f.owner, dragon, "Dead owner");
            f.owner.setHealth(f.owner.getMaxHealth());
            dragon.setHealth(0);
            dragon.setModelDead(true);
            h.assertTrue(HumanoidLife.isInjured(dragon) && menu.stillValid(f.owner)
                            && !menu.quickMoveStack(f.owner, 5).isEmpty() && accessory(dragon).isEmpty(),
                    "Recoverable zero-health injury prevented accessory management");
            equip(dragon);
            DragonForms.state(dragon).dragonmaid$setExecuted(true);
            h.assertTrue(!menu.stillValid(f.owner) && menu.quickMoveStack(f.owner, 5).isEmpty(),
                    "Fully dead dragon retained accessory management");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessories")
    public static void openingPacketRequiresExactNativeMenuEntityAndUuid(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            var dragon = f.dragon(IafEntityRegistry.FIRE_DRAGON.get(), false);
            var source = new ContainerDragon(33, dragon.dragonInventory, f.owner.getInventory(), dragon);
            f.owner.containerMenu = source;
            h.assertTrue(!new AccessoryMenuAction(34, dragon.getId(), dragon.getUUID()).openFor(f.owner),
                    "Wrong container id opened accessories");
            h.assertTrue(!new AccessoryMenuAction(33, dragon.getId() + 10000, dragon.getUUID()).openFor(f.owner),
                    "Wrong entity id opened accessories");
            h.assertTrue(!new AccessoryMenuAction(33, dragon.getId(), UUID.randomUUID()).openFor(f.owner),
                    "Wrong entity UUID opened accessories");
            f.owner.setGameMode(GameType.SPECTATOR);
            h.assertTrue(!new AccessoryMenuAction(33, dragon.getId(), dragon.getUUID()).openFor(f.owner),
                    "Spectator packet opened accessories");
            f.owner.setGameMode(GameType.SURVIVAL);
            var request = new AccessoryMenuAction(33, dragon.getId(), dragon.getUUID());
            h.assertTrue(request.openFor(f.owner) && f.owner.containerMenu instanceof AccessoryMenu,
                    "Valid native inventory request failed to open accessories");
            h.assertTrue(!request.openFor(f.owner), "Stale source-container request was replayed");
            f.owner.closeContainer();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessories")
    public static void recoverableInjuryKeepsAccessoriesAndTrueDeathDropsOnlyOnce(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            for (boolean human : new boolean[]{false, true}) {
                var dragon = f.dragon(IafEntityRegistry.ICE_DRAGON.get(), human);
                var marker = UUID.randomUUID().toString();
                var stack = guardian();
                stack.getOrCreateTag().putString("AccessoryDropQa", marker);
                DragonForms.state(dragon).dragonmaid$getAccessories().setItem(0, stack);
                dragon.hurt(dragon.damageSources().magic(), 1000);
                h.assertTrue(HumanoidLife.isInjured(dragon) && accessory(dragon).getCount() == 1
                                && drops(h, dragon, marker) == 0,
                        "Recoverable injury dropped accessory");
                DragonForms.state(dragon).dragonmaid$setExecuted(true);
                h.assertTrue(accessory(dragon).isEmpty() && drops(h, dragon, marker) == 1,
                        "Execution did not drain/drop exactly one accessory");
                DragonForms.state(dragon).dragonmaid$setExecuted(true);
                dragon.remove(Entity.RemovalReason.KILLED);
                h.assertTrue(drops(h, dragon, marker) == 1,
                        "Repeated execution/final corpse removal duplicated accessory");
            }
            var corpse = f.dragon(IafEntityRegistry.FIRE_DRAGON.get(), false);
            var marker = UUID.randomUUID().toString();
            var stack = guardian();
            stack.getOrCreateTag().putString("AccessoryDropQa", marker);
            DragonForms.state(corpse).dragonmaid$getAccessories().setItem(0, stack);
            var saved = corpse.saveWithoutId(new CompoundTag());
            saved.getCompound("DragonMaid").putBoolean("Executed", true);
            saved.getCompound("DragonMaid").putBoolean("LifeTracked", true);
            saved.putBoolean("ModelDead", true);
            corpse.load(saved);
            h.assertTrue(accessory(corpse).getCount() == 1 && drops(h, corpse, marker) == 0,
                    "Loading a pre-existing corpse spawned/lost its saved accessory");
            corpse.remove(Entity.RemovalReason.KILLED);
            h.assertTrue(accessory(corpse).isEmpty() && drops(h, corpse, marker) == 1,
                    "Final corpse removal did not recover saved accessory");
        }
        h.succeed();
    }

    private static int playerGuardianCount(ServerPlayer player) {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var stack = player.getInventory().getItem(i);
            if (stack.is(ModItems.GUARDIAN_TAG.get())) count += stack.getCount();
        }
        return count;
    }

    private static void assertCannotTake(GameTestHelper h, AccessoryMenu menu, ServerPlayer player,
                                         EntityDragonBase dragon, String reason) {
        h.assertTrue(!menu.stillValid(player) && menu.quickMoveStack(player, 5).isEmpty(),
                reason + " retained direct quick-move access");
        menu.clicked(5, 0, ClickType.PICKUP, player);
        h.assertTrue(accessory(dragon).getCount() == 1 && menu.getCarried().isEmpty(),
                reason + " stole accessory through an ordinary click");
    }

    private static int drops(GameTestHelper h, EntityDragonBase dragon, String marker) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, dragon.getBoundingBox().inflate(8),
                item -> item.getItem().hasTag()
                        && marker.equals(item.getItem().getTag().getString("AccessoryDropQa")))
                .stream().mapToInt(item -> item.getItem().getCount()).sum();
    }

    private static void assertDamages(GameTestHelper h, EntityDragonBase dragon, DamageSource source, String message) {
        resetDamage(dragon);
        float health = dragon.getHealth();
        h.assertTrue(dragon.hurt(source, 8) && dragon.getHealth() < health, message + " " + source.getMsgId());
    }

    private static void resetDamage(EntityDragonBase dragon) {
        dragon.invulnerableTime = 0;
        dragon.hurtTime = 0;
        dragon.setHealth(Math.min(80, dragon.getMaxHealth()));
        dragon.setInSittingPose(false);
        dragon.setCommand(0);
        dragon.setTarget(null);
        dragon.setLastHurtByMob(null);
    }

    private static ItemStack guardian() { return new ItemStack(ModItems.GUARDIAN_TAG.get()); }
    private static void equip(EntityDragonBase dragon) {
        DragonForms.state(dragon).dragonmaid$getAccessories().setItem(0, guardian());
    }
    private static ItemStack accessory(EntityDragonBase dragon) {
        return DragonForms.state(dragon).dragonmaid$getAccessories().getItem(0);
    }
    private static List<EntityType<? extends EntityDragonBase>> species() {
        return List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get(),
                IafEntityRegistry.LIGHTNING_DRAGON.get());
    }
    private static String label(EntityDragonBase dragon) {
        return dragon.getType() + (DragonForms.isHumanoid(dragon) ? " humanoid" : " dragon");
    }

    private static final class Fixture implements AutoCloseable {
        private final GameTestHelper h;
        private final List<ServerPlayer> players = new ArrayList<>();
        private final List<EntityDragonBase> dragons = new ArrayList<>();
        private final ServerPlayer owner;
        private final ServerPlayer stranger;

        private Fixture(GameTestHelper h) {
            this.h = h;
            owner = player("AccessoryOwner");
            stranger = player("AccessoryOther");
        }
        private ServerPlayer player(String name) {
            var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), name));
            players.add(player);
            player.setPos(h.absoluteVec(new Vec3(4.5, 20, 4.5)));
            player.setGameMode(GameType.SURVIVAL);
            h.getLevel().addNewPlayer(player);
            return player;
        }
        private EntityDragonBase dragon(EntityType<? extends EntityDragonBase> type, boolean human) {
            var dragon = type.create(h.getLevel());
            dragons.add(dragon);
            dragon.setAgeInDays(60);
            dragon.growDragon(0);
            dragon.tame(owner);
            dragon.setNoAi(true);
            dragon.setNoGravity(true);
            dragon.setCommand(0);
            dragon.setCustomName(Component.literal("Accessory test"));
            dragon.setPos(owner.position().add(1, 0, 0));
            dragon.setOnGround(true);
            DragonForms.state(dragon).dragonmaid$setKnowledge(300);
            DragonForms.state(dragon).dragonmaid$setHumanoid(human);
            h.getLevel().addFreshEntity(dragon);
            resetDamage(dragon);
            return dragon;
        }
        @Override public void close() {
            dragons.forEach(Entity::discard);
            players.forEach(player -> h.getLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED));
        }
    }
}
