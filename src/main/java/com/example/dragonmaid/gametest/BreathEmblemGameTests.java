package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.combat.BreathProfile;
import com.example.dragonmaid.combat.HumanoidCombatState;
import com.example.dragonmaid.combat.HumanoidGoal;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.recipe.DragonBreathEmblemRecipe;
import com.example.dragonmaid.recipe.ModRecipes;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.advancements.AdvancementRewards;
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
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.network.NetworkHooks;

/** Crafting, actual humanoid goal timing, equipment state and persisted fractional consumption. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class BreathEmblemGameTests {
    private static final ResourceLocation RECIPE = id("dragon_breath_emblem");
    private static final ResourceLocation BOOK = id("book/dragon_breath_emblem");
    private static final int[][] PERMUTATIONS = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2},
            {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void recipeAcceptsExactlySixBloodPermutations(GameTestHelper h) {
        h.assertTrue(recipe(h) instanceof DragonBreathEmblemRecipe
                        && recipe(h).getSerializer() == ModRecipes.DRAGON_BREATH_EMBLEM.get(),
                "Recipe did not load the distinct-species shaped serializer");
        for (var order : PERMUTATIONS) {
            var input = recipeGrid(order, 1);
            var found = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, h.getLevel());
            h.assertTrue(found.isPresent() && found.get().getId().equals(RECIPE), "Blood permutation failed");
            var output = found.orElseThrow().assemble(input, h.getLevel().registryAccess());
            h.assertTrue(output.is(ModItems.DRAGON_BREATH_EMBLEM.get()) && output.getCount() == 1
                            && output.getMaxStackSize() == 1, "Wrong emblem output or stack limit");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void recipeRejectsDuplicateMissingExtraAndWrongPositions(GameTestHelper h) {
        for (int first = 0; first < 3; first++) for (int second = 0; second < 3; second++)
            for (int third = 0; third < 3; third++) {
                if (first != second && first != third && second != third) continue;
                reject(h, recipeGrid(new int[]{first, second, third}, 1), "repeated blood species");
            }
        for (int slot : new int[]{1, 3, 4, 5, 7}) {
            var missing = recipeGrid(PERMUTATIONS[0], 1);
            missing.setItem(slot, ItemStack.EMPTY);
            reject(h, missing, "missing ingredient at " + slot);
        }
        for (int slot : new int[]{0, 2, 6, 8}) {
            var extra = recipeGrid(PERMUTATIONS[0], 1);
            extra.setItem(slot, new ItemStack(Items.STONE));
            reject(h, extra, "extra corner ingredient");
        }
        for (int slot : new int[]{3, 5, 7}) {
            var wrongBlood = recipeGrid(PERMUTATIONS[0], 1);
            wrongBlood.setItem(slot, new ItemStack(Items.POTION));
            reject(h, wrongBlood, "ordinary potion instead of dragon blood");
        }
        var reverse = recipeGrid(PERMUTATIONS[0], 1);
        var tag = reverse.getItem(1);
        reverse.setItem(1, reverse.getItem(7));
        reverse.setItem(7, tag);
        reject(h, reverse, "upside-down pattern");
        var swapped = recipeGrid(PERMUTATIONS[0], 1);
        swapped.setItem(1, new ItemStack(Items.DRAGON_BREATH));
        swapped.setItem(4, new ItemStack(Items.NAME_TAG));
        reject(h, swapped, "swapped central breath and top name tag");
        h.assertTrue(!recipe(h).canCraftInDimensions(2, 2)
                        && !recipe(h).matches(grid(2, 2), h.getLevel()), "Recipe fitted into player crafting grid");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void recipeJsonAndNetworkRoundTripKeepDistinctSpeciesRule(GameTestHelper h) {
        var serializer = ModRecipes.DRAGON_BREATH_EMBLEM.get();
        var parsed = serializer.fromJson(RECIPE, JsonParser.parseString("""
                {"type":"dragonmaid:dragon_breath_emblem","category":"misc","pattern":[" N ","BDB"," B "],
                 "key":{"N":{"item":"minecraft:name_tag"},"D":{"item":"minecraft:dragon_breath"},
                        "B":{"tag":"iceandfire:dragon_bloods"}},
                 "result":{"item":"dragonmaid:dragon_breath_emblem","count":1}}
                """).getAsJsonObject());
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            serializer.toNetwork(buffer, (DragonBreathEmblemRecipe) recipe(h));
            var received = serializer.fromNetwork(RECIPE, buffer);
            h.assertTrue(buffer.readableBytes() == 0, "Recipe network deserializer left unread bytes");
            for (var candidate : List.of(parsed, received)) {
                h.assertTrue(candidate.getSerializer() == serializer && candidate.getWidth() == 3
                                && candidate.getHeight() == 3, "Serializer lost native recipe metadata");
                for (var order : PERMUTATIONS) h.assertTrue(candidate.matches(recipeGrid(order, 1), h.getLevel()),
                        "Round trip rejected a valid blood permutation");
                h.assertTrue(!candidate.matches(recipeGrid(new int[]{0, 0, 2}, 1), h.getLevel()),
                        "Round trip turned custom recipe into an unrestricted blood-tag recipe");
            }
        } finally { buffer.release(); }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void actualCraftingConsumesOneEachAndReturnsOnlyBreathBottle(GameTestHelper h) {
        try (var f = new PlayerFixture(h)) {
            for (int count : new int[]{1, 3}) {
                f.player.getInventory().clearContent();
                var input = recipeGrid(PERMUTATIONS[0], count);
                var menu = new CraftingMenu(1, f.player.getInventory(),
                        ContainerLevelAccess.create(h.getLevel(), h.absolutePos(BlockPos.ZERO)));
                var remainder = recipe(h).getRemainingItems(input);
                h.assertTrue(remainder.get(4).is(Items.GLASS_BOTTLE) && remainder.get(4).getCount() == 1,
                        "Vanilla dragon breath did not return a glass bottle");
                for (int slot : new int[]{1, 3, 5, 7}) h.assertTrue(remainder.get(slot).isEmpty(),
                        "Name tag or native IAF dragon blood invented a crafting remainder");
                for (int i = 0; i < 9; i++) menu.getSlot(i + 1).set(input.getItem(i).copy());
                var output = menu.getSlot(0).remove(1);
                h.assertTrue(output.is(ModItems.DRAGON_BREATH_EMBLEM.get()) && output.getCount() == 1,
                        "Actual crafting menu did not produce one emblem");
                menu.getSlot(0).onTake(f.player, output);
                for (int i = 0; i < 9; i++) {
                    var before = input.getItem(i);
                    var after = menu.getSlot(i + 1).getItem();
                    if (before.isEmpty()) h.assertTrue(after.isEmpty(), "Empty recipe slot acquired an item");
                    else if (count > 1) h.assertTrue(after.is(before.getItem()) && after.getCount() == count - 1,
                            "Craft did not consume exactly one of each ingredient");
                    else h.assertTrue(ItemStack.isSameItemSameTags(after, remainder.get(i)),
                            "Single ingredient did not retain its native remainder");
                }
                h.assertTrue(f.player.getInventory().countItem(Items.GLASS_BOTTLE) == (count > 1 ? 1 : 0),
                        "Craft duplicated or lost the one vanilla breath bottle");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void nativeRecipeBookPlacesThreeDistinctBloodsAndRejectsMissingSpecies(GameTestHelper h) {
        try (var f = new PlayerFixture(h)) {
            var recipe = recipe(h);
            f.player.awardRecipes(List.of(recipe));
            for (int count : new int[]{1, 3}) for (boolean all : new boolean[]{false, true}) {
                f.player.getInventory().clearContent();
                f.player.getInventory().setItem(0, new ItemStack(Items.NAME_TAG, count));
                f.player.getInventory().setItem(1, new ItemStack(Items.DRAGON_BREATH, count));
                var bloods = bloods();
                for (int i = 0; i < bloods.size(); i++)
                    f.player.getInventory().setItem(i + 2, new ItemStack(bloods.get(i), count));
                var menu = new CraftingMenu(1, f.player.getInventory(),
                        ContainerLevelAccess.create(h.getLevel(), h.absolutePos(BlockPos.ZERO)));
                // This is the actual ServerPlaceRecipe entry used by a clicked recipe-book button.
                menu.handlePlacement(all, recipe, f.player);
                int placed = all ? count : 1;
                h.assertTrue(menu.recipeMatches(recipe) && menu.getSlot(0).getItem().is(ModItems.DRAGON_BREATH_EMBLEM.get()),
                        "Native recipe-book placement produced a non-matching blood combination");
                h.assertTrue(menu.getSlot(2).getItem().is(Items.NAME_TAG)
                                && menu.getSlot(5).getItem().is(Items.DRAGON_BREATH),
                        "Native recipe book moved top name tag or central breath");
                for (int i = 0; i < bloods.size(); i++) {
                    var stack = menu.getSlot(new int[]{4, 6, 8}[i]).getItem();
                    h.assertTrue(stack.is(bloods.get(i)) && stack.getCount() == placed
                                    && f.player.getInventory().countItem(bloods.get(i)) == count - placed,
                            "Native recipe book duplicated a blood species or lost inventory items");
                }
                h.assertTrue(f.player.getInventory().countItem(Items.NAME_TAG) == count - placed
                                && f.player.getInventory().countItem(Items.DRAGON_BREATH) == count - placed,
                        "Native recipe-book placement lost non-blood materials");
            }
            f.player.getInventory().clearContent();
            f.player.getInventory().setItem(0, new ItemStack(Items.NAME_TAG, 3));
            f.player.getInventory().setItem(1, new ItemStack(Items.DRAGON_BREATH, 3));
            f.player.getInventory().setItem(2, new ItemStack(bloods().get(0), 3));
            var missing = new CraftingMenu(1, f.player.getInventory(),
                    ContainerLevelAccess.create(h.getLevel(), h.absolutePos(BlockPos.ZERO)));
            missing.handlePlacement(false, recipe, f.player);
            for (int i = 0; i < 10; i++) h.assertTrue(missing.getSlot(i).getItem().isEmpty(),
                    "Native recipe book filled an invalid recipe using three bottles of one species");
            h.assertTrue(f.player.getInventory().countItem(bloods().get(0)) == 3
                            && f.player.getInventory().countItem(Items.NAME_TAG) == 3
                            && f.player.getInventory().countItem(Items.DRAGON_BREATH) == 3,
                    "Rejected native placement consumed materials");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void eachDirectMaterialUnlocksSilentBookGateAndRecipePermanently(GameTestHelper h) {
        var materials = new ArrayList<>(bloods());
        materials.add(Items.NAME_TAG);
        materials.add(Items.DRAGON_BREATH);
        try (var f = new PlayerFixture(h)) {
            for (var material : materials) {
                resetDiscovery(f.player);
                f.player.getInventory().setItem(0, new ItemStack(material));
                f.player.inventoryMenu.broadcastChanges();
                h.assertTrue(done(f.player) && f.player.getRecipeBook().contains(RECIPE),
                        "Sole direct material did not unlock chapter and recipe: " + material);
                f.player.getInventory().clearContent();
                f.player.inventoryMenu.broadcastChanges();
                h.assertTrue(done(f.player), "Taking away a material relocked the chapter");
            }
            resetDiscovery(f.player);
            f.player.getInventory().setItem(0, new ItemStack(ModItems.DRAGON_BREATH_EMBLEM.get()));
            f.player.inventoryMenu.broadcastChanges();
            h.assertTrue(!done(f.player), "Finished emblem bypassed discovery of its ingredients");
            resetDiscovery(f.player);
            f.player.awardRecipesByKey(new ResourceLocation[]{RECIPE});
            h.assertTrue(!done(f.player), "Recipe command bypassed the material gate");
        }
        var manager = h.getLevel().getServer().getAdvancements();
        var gate = manager.getAdvancement(BOOK);
        h.assertTrue(gate != null && gate.getDisplay() == null && gate.getParent() == null
                        && gate.getRewards() == AdvancementRewards.EMPTY, "Chapter gate is not silent and independent");
        h.assertTrue(manager.getAllAdvancements().stream().filter(a -> a.getId().getNamespace().equals(DragonMaid.MODID)
                && a.getDisplay() != null).count() == 4, "Book gate changed visible milestone count");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void equipmentCacheUsesUnlockedSlotsAndDoesNotStackBreathBenefit(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var type : species()) for (boolean human : new boolean[]{false, true}) {
                var dragon = f.dragon(type, human, 3);
                h.assertTrue(!DragonAccessories.enhancesBreath(dragon), "Empty dragon gained breath benefit");
                equip(dragon, 3, ModItems.DRAGON_BREATH_EMBLEM.get());
                h.assertTrue(!DragonAccessories.enhancesBreath(dragon)
                                && DragonAccessories.breathRecoveryTicks(dragon, 60) == 60,
                        "Locked slot granted breath benefit");
                DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(2);
                boolean reducedRecovery = type != IafEntityRegistry.LIGHTNING_DRAGON.get();
                h.assertTrue(DragonAccessories.enhancesBreath(dragon)
                                && DragonAccessories.breathRecoveryTicks(dragon, 60) == (reducedRecovery ? 51 : 60),
                        "Unlocking the equipped slot did not update cached benefit");
                equip(dragon, 0, ModItems.DRAGON_BREATH_EMBLEM.get());
                h.assertTrue(DragonAccessories.breathRecoveryTicks(dragon, 60) == (reducedRecovery ? 51 : 60),
                        "Multiple emblems multiplied the reduction");
                h.assertTrue(DragonAccessories.breathRecoveryTicks(dragon, 10) == (reducedRecovery ? 9 : 10)
                                && DragonAccessories.breathRecoveryTicks(dragon, 61) == (reducedRecovery ? 52 : 61),
                        "Cooldown rounding exceeded the requested 15 percent reduction");
                DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(1);
                unequip(dragon, 0);
                h.assertTrue(!DragonAccessories.enhancesBreath(dragon), "Taking off the only unlocked emblem kept benefit");
                for (var other : List.of(ModItems.GUARDIAN_TAG.get(), ModItems.WARDING_EMBLEM.get(),
                        ModItems.NATURAL_DRAGON_HEART_NECKLACE.get(), ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get())) {
                    equip(dragon, 0, other);
                    h.assertTrue(!DragonAccessories.enhancesBreath(dragon), "Unrelated accessory enhanced breath");
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void fireIceFinishedBurstsAndPendingSavesUseReducedRecovery(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            int base = DragonMaidConfig.BREATH_RECOVERY.get(), reduced = (base * 85 + 99) / 100;
            for (var type : List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get()))
                for (int stage = 3; stage <= 5; stage++) {
                    var dragon = f.dragon(type, true, stage);
                    equip(dragon, 0, ModItems.DRAGON_BREATH_EMBLEM.get());
                    var enemy = f.target(dragon);
                    var goal = new HumanoidGoal(dragon);
                    goal.tick();
                    h.assertTrue(DragonForms.state(dragon).dragonmaid$getAction() == 3,
                            "Fixture did not start fire/ice preparation");
                    var pending = goal.saveCombatState();
                    h.assertTrue(pending.getInt("BreathCooldown") == reduced,
                            "Saving prepared burst bypassed the reduced recovery");
                    int remaining = DragonMaidConfig.BREATH_WINDUP.get() + BreathProfile.forDragon(dragon).duration() - 1;
                    for (int i = 0; i < remaining; i++) goal.tick();
                    h.assertTrue(goal.saveCombatState().getInt("BreathCooldown") == reduced,
                            "A completed fire/ice burst did not enter reduced recovery");
                    goal.loadCombatState(parent(pending));
                    h.assertTrue(dragon.getTarget() == null && DragonForms.state(dragon).dragonmaid$getAction() == 0,
                            "Loading pending attack resumed its old phase");
                    dragon.setTarget(enemy);
                    goal.tick();
                    h.assertTrue(goal.saveCombatState().getInt("BreathCooldown") == reduced - 1
                                    && DragonForms.state(dragon).dragonmaid$getAction() == 0,
                            "Loaded recovery was bypassed or scaled a second time");
                    h.assertTrue(BreathProfile.EMIT_INTERVAL == 14,
                            "Emblem changed the within-burst wave interval");
                }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void cancelledFireIceBurstsUseCurrentEquipmentAndPreserveStoredCooldown(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            int base = DragonMaidConfig.BREATH_RECOVERY.get(), reduced = (base * 85 + 99) / 100;
            for (var type : List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get())) {
                var dragon = f.dragon(type, true, 3);
                equip(dragon, 0, ModItems.DRAGON_BREATH_EMBLEM.get());
                var enemy = f.target(dragon);
                var stopped = new HumanoidGoal(dragon);
                stopped.tick();
                stopped.stop();
                h.assertTrue(stopped.saveCombatState().getInt("BreathCooldown") == reduced,
                        "Goal stop cancelled a burst without reduced recovery");
                var lostTarget = new HumanoidGoal(dragon);
                lostTarget.tick();
                dragon.setTarget(null);
                lostTarget.tick();
                h.assertTrue(lostTarget.saveCombatState().getInt("BreathCooldown") == reduced,
                        "Target-loss cancellation bypassed reduced recovery");
                dragon.setTarget(enemy);
                var removed = new HumanoidGoal(dragon);
                removed.tick();
                unequip(dragon, 0);
                removed.stop();
                h.assertTrue(removed.saveCombatState().getInt("BreathCooldown") == base,
                        "Removed emblem still reduced the next assigned recovery");
                equip(dragon, 0, ModItems.DRAGON_BREATH_EMBLEM.get());
                h.assertTrue(removed.saveCombatState().getInt("BreathCooldown") == base,
                        "Equipping an emblem retroactively shortened an already assigned cooldown");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void lightningTenTicksSpendNineAndFractionSurvivesReloadAndUnequip(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(IafEntityRegistry.LIGHTNING_DRAGON.get(), true, 3);
            equip(dragon, 0, ModItems.DRAGON_BREATH_EMBLEM.get());
            var enemy = f.target(dragon);
            var goal = new HumanoidGoal(dragon);
            for (int i = 0; i < 10; i++) goal.tick();
            h.assertTrue(units(goal.saveCombatState()) == 510, "Ten enhanced lightning ticks did not consume nine reserve");
            goal.loadCombatState(parent(new HumanoidCombatState(0, 0, 0, 60, false).save(3)));
            dragon.setTarget(enemy);
            for (int i = 0; i < 3; i++) goal.tick();
            var partial = goal.saveCombatState();
            h.assertTrue(partial.getInt("LightningReserve") == 58 && partial.getInt("LightningUseRemainder") == 7,
                    "Three enhanced ticks lost fractional consumption");
            goal.loadCombatState(parent(partial));
            dragon.setTarget(enemy);
            goal.tick();
            h.assertTrue(units(goal.saveCombatState()) == 564, "Loading fractional reserve granted a free shot");
            unequip(dragon, 0);
            goal.tick();
            h.assertTrue(units(goal.saveCombatState()) == 554, "Taking emblem off lost remainder or kept reduced consumption");
            equip(dragon, 0, ModItems.DRAGON_BREATH_EMBLEM.get());
            goal.tick();
            h.assertTrue(units(goal.saveCombatState()) == 545, "Re-equipping reset or duplicated fractional reserve");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void lightningPartialRecoveryAndExhaustionUseExactTenths(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(IafEntityRegistry.LIGHTNING_DRAGON.get(), true, 3);
            equip(dragon, 0, ModItems.DRAGON_BREATH_EMBLEM.get());
            var enemy = f.target(dragon);
            var goal = new HumanoidGoal(dragon);
            for (int i = 0; i < 3; i++) goal.tick();
            dragon.setTarget(null);
            goal.tick();
            h.assertTrue(units(goal.saveCombatState()) == 583,
                    "Idle lightning recovery rounded a partial reserve into free energy");
            goal.tick();
            h.assertTrue(units(goal.saveCombatState()) == 593, "Idle recovery lost fractional reserve");
            goal.tick();
            h.assertTrue(units(goal.saveCombatState()) == 600,
                    "Capped lightning recovery did not restore exactly capacity");
            dragon.setTarget(enemy);
            for (int i = 0; i < 66; i++) goal.tick();
            h.assertTrue(units(goal.saveCombatState()) == 6 && !goal.saveCombatState().getBoolean("LightningExhausted"),
                    "Enhanced beam exhausted before its last fractional reserve");
            goal.tick();
            var depleted = goal.saveCombatState();
            h.assertTrue(units(depleted) == 0 && depleted.getBoolean("LightningExhausted")
                            && depleted.getInt("LightningUseRemainder") == 0,
                    "Last enhanced beam tick did not exhaust or left negative/fractional reserve");
            goal.loadCombatState(parent(depleted));
            dragon.setTarget(enemy);
            goal.tick();
            h.assertTrue(units(goal.saveCombatState()) == 10 && goal.saveCombatState().getBoolean("LightningExhausted"),
                    "Exhausted load fired immediately or changed the normal recharge speed");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void oldCombatNbtAndMalformedRemaindersCannotRefillReserve(GameTestHelper h) {
        var old = new HumanoidCombatState(2, 31, 77, 42, false).save(3);
        old.remove("LightningUseRemainder");
        old.putInt("Version", 1);
        var state = HumanoidCombatState.read(parent(old), 3);
        h.assertTrue(state.lightningReserve() == 42 && state.lightningUseRemainder() == 0
                        && !state.lightningExhausted() && state.breathCooldown() == 31,
                "Old whole-tick combat save gained/lost reserve or cooldown");
        var current = new HumanoidCombatState(2, 31, 77, 42, false, 6).save(3);
        h.assertTrue(HumanoidCombatState.read(parent(current), 3).save(3).equals(current),
                "Current fractional record did not round trip");
        for (boolean wrongType : new boolean[]{false, true}) {
            var malformed = current.copy();
            if (wrongType) malformed.putString("LightningUseRemainder", "invalid");
            else malformed.putInt("LightningUseRemainder", Integer.MAX_VALUE);
            h.assertTrue(HumanoidCombatState.read(parent(malformed), 3).lightningUseRemainder() == 9,
                    "Malformed fractional use gained reserve");
        }
        current.putInt("LightningReserve", 0);
        h.assertTrue(HumanoidCombatState.read(parent(current), 3).lightningUseRemainder() == 0
                        && HumanoidCombatState.read(parent(current), 3).lightningExhausted(),
                "Empty lightning reserve retained fractional debt or became ready");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "breath_emblem")
    public static void nativeHornRoundTripPreservesEmblemAndFractionInBothForms(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (boolean human : new boolean[]{false, true}) {
                var dragon = f.dragon(IafEntityRegistry.LIGHTNING_DRAGON.get(), human, 3);
                equip(dragon, 0, ModItems.DRAGON_BREATH_EMBLEM.get());
                var fractional = new HumanoidCombatState(3, 29, 101, 58, false, 7).save(3);
                fractional.putInt("ArmedTailCooldown", 31);
                fractional.putInt("WaterfowlCooldown", 73);
                var saved = dragon.saveWithoutId(new CompoundTag());
                saved.getCompound("DragonMaid").put(HumanoidCombatState.KEY, fractional);
                dragon.load(saved);
                var uuid = dragon.getUUID();
                var horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get());
                f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
                var capture = horn.getItem().interactLivingEntity(horn, f.owner, dragon, InteractionHand.MAIN_HAND);
                h.assertTrue(capture.consumesAction() && dragon.isRemoved(), "Native horn did not capture equipped dragon");
                h.assertTrue(horn.getTag().getCompound("EntityTag").getCompound("DragonMaid")
                                .getCompound(HumanoidCombatState.KEY).equals(fractional),
                        "Horn omitted the exact fractional consumption or cooldown");
                horn = ItemStack.of(horn.save(new CompoundTag()));
                f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
                var floor = BlockPos.containing(f.owner.position().add(human ? 4 : 0, -2, 0));
                h.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                horn.useOn(new UseOnContext(f.owner, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false)));
                var restoredEntity = h.getLevel().getEntity(uuid);
                h.assertTrue(restoredEntity instanceof EntityDragonBase, "Native horn changed dragon identity");
                var restored = (EntityDragonBase) restoredEntity;
                f.dragons.add(restored);
                h.assertTrue(DragonForms.isHumanoid(restored) == human
                                && DragonForms.state(restored).dragonmaid$getAccessories().getItem(0)
                                        .is(ModItems.DRAGON_BREATH_EMBLEM.get())
                                && DragonAccessories.enhancesBreath(restored)
                                && restored.saveWithoutId(new CompoundTag()).getCompound("DragonMaid")
                                        .getCompound(HumanoidCombatState.KEY).equals(fractional),
                        "Native horn lost form, emblem effect or exact fractional combat resources");
                h.getLevel().setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState());
            }
        }
        h.succeed();
    }

    private static int units(CompoundTag combat) {
        return combat.getInt("LightningReserve") * 10 - combat.getInt("LightningUseRemainder");
    }
    private static CompoundTag parent(CompoundTag combat) {
        var parent = new CompoundTag();
        parent.put(HumanoidCombatState.KEY, combat);
        return parent;
    }
    private static ResourceLocation id(String path) { return new ResourceLocation(DragonMaid.MODID, path); }
    private static List<Item> bloods() {
        return List.of("fire_dragon_blood", "ice_dragon_blood", "lightning_dragon_blood").stream()
                .map(path -> BuiltInRegistries.ITEM.get(new ResourceLocation("iceandfire", path))).toList();
    }
    private static List<EntityType<? extends EntityDragonBase>> species() {
        return List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get(),
                IafEntityRegistry.LIGHTNING_DRAGON.get());
    }
    private static CraftingRecipe recipe(GameTestHelper h) {
        return (CraftingRecipe) h.getLevel().getRecipeManager().byKey(RECIPE).orElseThrow();
    }
    private static void reject(GameTestHelper h, TransientCraftingContainer grid, String reason) {
        h.assertTrue(!recipe(h).matches(grid, h.getLevel()), "Breath emblem accepted " + reason);
    }
    private static TransientCraftingContainer recipeGrid(int[] order, int count) {
        var grid = grid(3, 3);
        grid.setItem(1, new ItemStack(Items.NAME_TAG, count));
        grid.setItem(4, new ItemStack(Items.DRAGON_BREATH, count));
        var blood = bloods();
        for (int i = 0; i < 3; i++) grid.setItem(new int[]{3, 5, 7}[i], new ItemStack(blood.get(order[i]), count));
        return grid;
    }
    private static TransientCraftingContainer grid(int width, int height) {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        }, width, height);
    }
    private static void equip(EntityDragonBase dragon, int slot, Item item) {
        DragonForms.state(dragon).dragonmaid$getAccessories().setItem(slot, new ItemStack(item));
    }
    private static void unequip(EntityDragonBase dragon, int slot) {
        DragonForms.state(dragon).dragonmaid$getAccessories().removeItem(slot, 1);
    }
    private static void resetDiscovery(ServerPlayer player) {
        player.getInventory().clearContent();
        player.inventoryMenu.broadcastChanges();
        player.resetRecipes(List.of(player.server.getRecipeManager().byKey(RECIPE).orElseThrow()));
        for (var path : List.of(BOOK, id("recipes/misc/dragon_breath_emblem"))) {
            var advancement = player.server.getAdvancements().getAdvancement(path);
            if (advancement == null) throw new AssertionError("Missing discovery " + path);
            for (var criterion : advancement.getCriteria().keySet()) player.getAdvancements().revoke(advancement, criterion);
        }
    }
    private static boolean done(ServerPlayer player) {
        var advancement = player.server.getAdvancements().getAdvancement(BOOK);
        if (advancement == null) throw new AssertionError("Missing chapter gate " + BOOK);
        return player.getAdvancements().getOrStartProgress(advancement).isDone();
    }
    private static final class DragonFixture implements AutoCloseable {
        private final GameTestHelper h;
        private final ServerPlayer owner;
        private final List<EntityDragonBase> dragons = new ArrayList<>();
        private final List<Zombie> targets = new ArrayList<>();
        private DragonFixture(GameTestHelper h) {
            this.h = h;
            owner = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "BreathOwner"));
            owner.setGameMode(GameType.SURVIVAL);
            var horizontal = h.absoluteVec(new Vec3(4.5, 0, 4.5));
            owner.setPos(horizontal.x, h.getLevel().getMaxBuildHeight() - 24, horizontal.z);
            h.getLevel().addNewPlayer(owner);
        }
        private EntityDragonBase dragon(EntityType<? extends EntityDragonBase> type, boolean human, int stage) {
            var dragon = type.create(h.getLevel());
            dragons.add(dragon);
            dragon.setAgeInDays((stage - 1) * 25 + 1);
            dragon.growDragon(0);
            dragon.tame(owner);
            dragon.setNoAi(true);
            dragon.setNoGravity(true);
            dragon.setCommand(0);
            dragon.setPos(owner.position().add(1, 0, 0));
            dragon.setOnGround(true);
            DragonForms.state(dragon).dragonmaid$setKnowledge(300);
            DragonForms.state(dragon).dragonmaid$setHumanoid(human);
            h.getLevel().addFreshEntity(dragon);
            dragon.setHealth(dragon.getMaxHealth());
            return dragon;
        }
        private Zombie target(EntityDragonBase dragon) {
            var target = EntityType.ZOMBIE.create(h.getLevel());
            targets.add(target);
            target.setNoAi(true);
            target.setNoGravity(true);
            target.setInvulnerable(true);
            // Aim uses the cached native eye position, not the dragon's feet. Keep the
            // target center level with that actual origin and comfortably inside range.
            var eye = dragon.getEyePosition();
            double distance = Math.min(5, BreathProfile.forDragon(dragon).range() * 0.5);
            target.setPos(eye.add(0, -target.getBbHeight() * 0.5, distance));
            h.getLevel().addFreshEntity(target);
            dragon.setTarget(target);
            var end = target.getBoundingBox().getCenter();
            var hit = h.getLevel().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, dragon));
            h.assertTrue(BreathProfile.forDragon(dragon).canHit(dragon, target),
                    "Fixture breath path is not clear: eye=" + eye + ", center=" + end
                            + ", distance=" + eye.distanceTo(end) + ", range=" + BreathProfile.forDragon(dragon).range()
                            + ", clip=" + hit.getType() + " at " + hit.getBlockPos()
                            + ", block=" + h.getLevel().getBlockState(hit.getBlockPos()));
            return target;
        }
        @Override public void close() {
            targets.forEach(Entity::discard);
            dragons.forEach(Entity::discard);
            h.getLevel().removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
        }
    }
    private static final class PlayerFixture implements AutoCloseable {
        private final ServerPlayer player;
        private final EmbeddedChannel channel;
        private PlayerFixture(GameTestHelper h) {
            var uuid = UUID.randomUUID();
            player = new ServerPlayer(h.getLevel().getServer(), h.getLevel(),
                    new GameProfile(uuid, "breath-" + uuid.toString().substring(0, 8)));
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(new ChannelInitializer<Channel>() {
                @Override protected void initChannel(Channel ch) { ch.pipeline().addLast("packet_handler", connection); }
            });
            try {
                NetworkHooks.registerServerLoginChannel(connection,
                        new ClientIntentionPacket("gametest", 0, ConnectionProtocol.LOGIN));
                connection.setProtocol(ConnectionProtocol.PLAY);
                player.server.getPlayerList().placeNewPlayer(connection, player);
            } catch (RuntimeException | Error failure) {
                try {
                    if (player.server.getPlayerList().getPlayer(uuid) == player) player.server.getPlayerList().remove(player);
                } finally { channel.finishAndReleaseAll(); }
                throw failure;
            }
        }
        @Override public void close() {
            try { player.server.getPlayerList().remove(player); }
            finally { channel.finishAndReleaseAll(); }
        }
    }
}
