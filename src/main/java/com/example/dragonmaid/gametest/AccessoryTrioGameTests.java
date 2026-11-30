package com.example.dragonmaid.gametest;

import com.example.dragonmaid.accessory.MiniatureForm;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.mojang.authlib.GameProfile;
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
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.network.NetworkHooks;

/** Integration coverage for equipped effects, real crafting and material discovery. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class AccessoryTrioGameTests {
    private static final List<String> IDS = List.of("warding_emblem", "natural_dragon_heart_necklace",
            "dragon_heart_emblem_necklace");
    private static final int[] WARDING_ARMOR = {4, 4, 3, 2, 1};
    private static final int[] WARDING_TOUGHNESS = {0, 0, 1, 2, 3};

    static int expectedArmor(int stage) { return WARDING_ARMOR[stage - 1]; }
    static int expectedToughness(int stage) { return WARDING_TOUGHNESS[stage - 1]; }

    @GameTest(template = "empty", batch = "accessory_trio")
    public static void armorAllStagesSpeciesAndFormsPreservesOtherArmor(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var species : species()) for (boolean human : new boolean[]{false, true}) {
                var dragon = f.dragon(species, human);
                dragon.dragonInventory.setItem(1, new ItemStack(IafItemRegistry.DRAGONARMOR_IRON_0.get()));
                var armor = dragon.getAttribute(Attributes.ARMOR);
                var toughness = dragon.getAttribute(Attributes.ARMOR_TOUGHNESS);
                var external = new AttributeModifier(UUID.randomUUID(), "Accessory QA external armor", 7,
                        AttributeModifier.Operation.ADDITION);
                armor.addPermanentModifier(external);
                var externalToughness = new AttributeModifier(UUID.randomUUID(), "Accessory QA external toughness", 2,
                        AttributeModifier.Operation.ADDITION);
                toughness.addPermanentModifier(externalToughness);
                for (int stage = 1; stage <= 5; stage++) {
                    dragon.setAgeInDays((stage - 1) * 25 + 1);
                    dragon.growDragon(0);
                    double baseline = armor.getValue(), baseValue = armor.getBaseValue();
                    var originals = List.copyOf(armor.getModifiers());
                    for (var item : List.of(ModItems.WARDING_EMBLEM.get(), ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get(),
                            ModItems.GUARDIAN_PENDANT.get(), ModItems.GUARDIAN_THORNFEATHER_EMBLEM.get())) {
                        equip(dragon, 0, item);
                        near(h, armor.getValue(), Attributes.ARMOR.sanitizeValue(baseValue
                                        + originalsAmount(originals) + expectedArmor(stage)),
                                "Wrong stage armor or altered native armor cap " + label(dragon));
                        near(h, armor.getBaseValue(), baseValue, "Accessory changed native base armor");
                        for (var modifier : originals) h.assertTrue(armor.getModifier(modifier.getId()) == modifier,
                                "Accessory replaced an unrelated/native armor modifier");
                        var added = armor.getModifiers().stream().filter(modifier -> originals.stream()
                                .noneMatch(original -> original.getId().equals(modifier.getId()))).toList();
                        h.assertTrue(added.size() == 1 && added.get(0).getOperation() == AttributeModifier.Operation.ADDITION,
                                "Accessory did not add precisely one additive armor modifier");
                        near(h, added.get(0).getAmount(), expectedArmor(stage),
                                "Accessory bonus is wrong even when the total reaches native armor cap");
                        near(h, toughness.getValue() - toughness.getBaseValue(), 2 + expectedToughness(stage),
                                "Wrong stage toughness");
                        h.assertTrue(toughness.getModifier(externalToughness.getId()) == externalToughness,
                                "Accessory replaced unrelated toughness");
                        unequip(dragon, 0);
                        near(h, armor.getValue(), baseline, "Armor persisted after taking off accessory");
                        near(h, toughness.getValue() - toughness.getBaseValue(), 2,
                                "Toughness persisted after taking off accessory");
                    }
                }
                double withoutNecklace = armor.getValue();
                equip(dragon, 0, ModItems.NATURAL_DRAGON_HEART_NECKLACE.get());
                near(h, armor.getValue(), withoutNecklace, "Natural necklace unexpectedly altered armor");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_trio")
    public static void growthKnowledgeAndLockedSlotsRefreshWithoutStacking(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(IafEntityRegistry.FIRE_DRAGON.get(), true);
            var armor = dragon.getAttribute(Attributes.ARMOR);
            double baseline = armor.getValue();
            equip(dragon, 3, ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get());
            dragon.setHealth(dragon.getMaxHealth() - 10);
            float health = dragon.getHealth();
            ticks(dragon, 50);
            near(h, armor.getValue(), baseline, "Locked accessory granted armor");
            near(h, dragon.getHealth(), health, "Locked accessory regenerated health");
            DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(5);
            near(h, armor.getValue(), baseline + 3, "Newly unlocked slot did not refresh armor");
            equip(dragon, 0, ModItems.WARDING_EMBLEM.get());
            equip(dragon, 4, ModItems.NATURAL_DRAGON_HEART_NECKLACE.get());
            near(h, armor.getValue(), baseline + 6, "Compatible active armor bonuses did not stack");
            ticks(dragon, 50);
            near(h, dragon.getHealth(), health + 1, "Multiple necklaces stacked regeneration");
            DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(1);
            unequip(dragon, 0);
            near(h, armor.getValue(), baseline, "Locked-away effects remained active");
            float afterLock = dragon.getHealth();
            ticks(dragon, 50);
            near(h, dragon.getHealth(), afterLock, "Knowledge relock left regeneration active");
            for (int boundary : new int[]{25, 50, 75, 100}) {
                dragon.setAgeInDays(boundary - 1);
                dragon.growDragon(0);
                equip(dragon, 0, ModItems.WARDING_EMBLEM.get());
                dragon.growDragon(1);
                double equipped = armor.getValue();
                double equippedToughness = dragon.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
                unequip(dragon, 0);
                near(h, equipped - armor.getValue(), expectedArmor(dragon.getDragonStage()),
                        "Growing across a stage boundary left stale accessory armor");
                near(h, equippedToughness - dragon.getAttributeValue(Attributes.ARMOR_TOUGHNESS),
                        expectedToughness(dragon.getDragonStage()), "Growing across a stage boundary left stale toughness");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_trio")
    public static void necklacesHealAtFiftyTicksAndStopOnRemovalWithoutPotionEffects(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var type : species()) for (boolean human : new boolean[]{false, true}) {
                for (var item : List.of(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get(),
                        ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get())) {
                    var dragon = f.dragon(type, human);
                    dragon.setHealth(dragon.getMaxHealth() - 10);
                    float start = dragon.getHealth();
                    equip(dragon, 0, item);
                    ticks(dragon, 49);
                    near(h, dragon.getHealth(), start, "Necklace healed before fifty equipped ticks");
                    ticks(dragon, 1);
                    near(h, dragon.getHealth(), start + 1, "Necklace did not match regeneration I rate");
                    h.assertTrue(dragon.getActiveEffects().isEmpty(), "Necklace applied a potion effect");
                    ticks(dragon, 24);
                    unequip(dragon, 0);
                    ticks(dragon, 60);
                    near(h, dragon.getHealth(), start + 1, "Unequipped necklace continued healing");
                    equip(dragon, 0, item);
                    ticks(dragon, 49);
                    near(h, dragon.getHealth(), start + 1, "Re-equipping reused a partial healing timer");
                    ticks(dragon, 1);
                    near(h, dragon.getHealth(), start + 2, "Re-equipped necklace never resumed healing");
                    dragon.setHealth(dragon.getMaxHealth());
                    ticks(dragon, 50);
                    dragon.setHealth(dragon.getMaxHealth() - 0.5F);
                    ticks(dragon, 49);
                    near(h, dragon.getHealth(), dragon.getMaxHealth() - 0.5,
                            "Full-health time precharged later healing");
                    ticks(dragon, 1);
                    near(h, dragon.getHealth(), dragon.getMaxHealth(), "Healing exceeded maximum health");
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_trio")
    public static void injuredNecklacesHealAtOneTenthRateAndFinishSeated(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var type : species()) for (boolean human : new boolean[]{false, true}) {
                for (var item : List.of(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get(),
                        ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get())) {
                    var dragon = f.dragon(type, human);
                    dragon.setHealth(1);
                    dragon.hurt(dragon.damageSources().magic(), 1000);
                    h.assertTrue(HumanoidLife.isInjured(dragon) && dragon.getHealth() == 0,
                            "Fixture failed to enter zero-health recoverable injury");
                    int age = dragon.getAgeInTicks();
                    equip(dragon, 0, item);
                    ticks(dragon, 49);
                    near(h, dragon.getHealth(), 0, "Injured necklace healed too early");
                    ticks(dragon, 1);
                    near(h, dragon.getHealth(), 0.1, "Injured regeneration is not one tenth of normal");
                    h.assertTrue(HumanoidLife.isInjured(dragon) && dragon.getAgeInTicks() == age,
                            "Partial regeneration left injury or resumed growth");
                    dragon.setHealth(dragon.getMaxHealth() - 0.05F);
                    ticks(dragon, 50);
                    near(h, dragon.getHealth(), dragon.getMaxHealth(), "Last injured heal did not cap at full");
                    h.assertTrue(!dragon.isModelDead() && dragon.getCommand() == 1
                                    && dragon.isOrderedToSit(),
                            "Full necklace recovery did not enter native persistent seated rest");
                    h.assertTrue(dragon.getActiveEffects().isEmpty(), "Injury regeneration added a potion buff");
                }
            }
            var corpse = f.dragon(IafEntityRegistry.FIRE_DRAGON.get(), false);
            equip(corpse, 0, ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get());
            var saved = corpse.saveWithoutId(new CompoundTag());
            saved.getCompound("DragonMaid").putBoolean("Executed", true);
            saved.getCompound("DragonMaid").putBoolean("LifeTracked", true);
            saved.putBoolean("ModelDead", true);
            saved.putFloat("Health", 0);
            corpse.load(saved);
            ticks(corpse, 50);
            near(h, corpse.getHealth(), 0, "Necklace revived an executed corpse");
            h.assertTrue(corpse.isModelDead(), "Corpse was converted into a living dragon");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_trio")
    public static void allNewItemsAcceptOnePerSlotAndReloadWithoutPermanentArmor(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var item : accessories()) for (boolean human : new boolean[]{false, true}) {
                var dragon = f.dragon(IafEntityRegistry.ICE_DRAGON.get(), human);
                double baseline = dragon.getAttributeValue(Attributes.ARMOR);
                var stack = new ItemStack(item, 9);
                stack.getOrCreateTag().putString("TrioQa", "retained");
                h.assertTrue(DragonAccessories.accepts(stack), "Own accessory rejected by slot filter");
                DragonForms.state(dragon).dragonmaid$getAccessories().setItem(0, stack);
                var saved = dragon.saveWithoutId(new CompoundTag());
                // Loading a duplicate UUID into an already registered entity corrupts the test world's index.
                var restored = IafEntityRegistry.ICE_DRAGON.get().create(h.getLevel());
                f.dragons.add(restored);
                restored.load(saved);
                var carried = DragonForms.state(restored).dragonmaid$getAccessories().getItem(0);
                h.assertTrue(carried.is(item) && carried.getCount() == 1 && carried.hasTag()
                                && "retained".equals(carried.getTag().getString("TrioQa")),
                        "Reload lost accessory identity, data or stack limit");
                h.assertTrue(DragonForms.isHumanoid(restored) == human, "Reload changed form");
                double bonus = item == ModItems.NATURAL_DRAGON_HEART_NECKLACE.get() ? 0 : 3;
                near(h, restored.getAttributeValue(Attributes.ARMOR), baseline + bonus,
                        "Reload lost or duplicated accessory armor");
                for (int repeat = 0; repeat < 3; repeat++) {
                    restored.load(restored.saveWithoutId(new CompoundTag()));
                    near(h, restored.getAttributeValue(Attributes.ARMOR), baseline + bonus,
                            "Repeated load accumulated a permanent armor bonus");
                }
                DragonForms.state(restored).dragonmaid$setHumanoid(!human);
                near(h, restored.getAttributeValue(Attributes.ARMOR), baseline + bonus,
                        "Form conversion changed accessory effect");
                unequip(restored, 0);
                near(h, restored.getAttributeValue(Attributes.ARMOR), baseline,
                        "NBT left an orphaned permanent armor modifier");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_trio", timeoutTicks = 40)
    public static void compositeEffectsSurviveActualNativeHornRoundTrip(GameTestHelper h) {
        var f = new DragonFixture(h);
        var horns = new ArrayList<ItemStack>();
        var uuids = new ArrayList<UUID>();
        var forms = new ArrayList<Boolean>();
        try {
            for (var type : species()) for (boolean human : new boolean[]{false, true}) {
                var dragon = f.dragon(type, human);
                equip(dragon, 0, ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get());
                var horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get());
                f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
                var captured = horn.getItem().interactLivingEntity(horn, f.owner, dragon, InteractionHand.MAIN_HAND);
                h.assertTrue(captured.consumesAction() && dragon.isRemoved(), "Horn failed to capture necklace dragon");
                horns.add(ItemStack.of(horn.save(new CompoundTag())));
                uuids.add(dragon.getUUID());
                forms.add(human);
            }
        } catch (Throwable error) { f.close(); throw error; }
        h.runAfterDelay(5, () -> {
            try (f) {
                for (int i = 0; i < horns.size(); i++) {
                    var floor = h.absolutePos(new BlockPos(4 + i * 3, 88, 4));
                    h.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                    var horn = horns.get(i);
                    f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
                    horn.useOn(new UseOnContext(f.owner, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false)));
                    var entity = h.getLevel().getEntity(uuids.get(i));
                    h.assertTrue(entity instanceof EntityDragonBase, "Horn did not restore original UUID");
                    var restored = (EntityDragonBase) entity;
                    f.dragons.add(restored);
                    h.assertTrue(DragonForms.state(restored).dragonmaid$getAccessories().getItem(0)
                                    .is(ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get())
                                    && DragonForms.isHumanoid(restored) == forms.get(i),
                            "Horn lost composite necklace or form");
                    restored.setHealth(restored.getMaxHealth() - 10);
                    float health = restored.getHealth();
                    ticks(restored, 50);
                    near(h, restored.getHealth(), health + 1, "Restored necklace lost healing behavior");
                    double equippedArmor = restored.getAttributeValue(Attributes.ARMOR);
                    unequip(restored, 0);
                    near(h, equippedArmor - restored.getAttributeValue(Attributes.ARMOR), 3,
                            "Horn lost or duplicated necklace armor");
                    h.getLevel().setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState());
                }
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "accessory_trio")
    public static void matureMiniatureKeepsWardingToughnessAndUsesItAgainstHeavyHits(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(IafEntityRegistry.ICE_DRAGON.get(), false);
            dragon.setAgeInDays(105);
            dragon.growDragon(0);
            equip(dragon, 1, ModItems.MINIATURE_CHARM.get());
            h.assertTrue(MiniatureForm.isSmall(dragon) && dragon.getDragonStage() == 5,
                    "Fixture did not produce a true stage V miniature");
            dragon.getAttribute(Attributes.ARMOR).setBaseValue(40);
            dragon.setHealth(dragon.getMaxHealth());
            float before = dragon.getHealth();
            h.assertTrue(dragon.hurt(dragon.damageSources().cactus(), 50), "Control hit failed");
            near(h, before - dragon.getHealth(), 20, "Control damage at the armor cap");
            equip(dragon, 0, ModItems.GUARDIAN_THORNFEATHER_EMBLEM.get());
            near(h, dragon.getAttributeValue(Attributes.ARMOR_TOUGHNESS), 3,
                    "Miniature used an appearance stage instead of its real one");
            dragon.setHealth(before);
            dragon.invulnerableTime = 0;
            h.assertTrue(dragon.hurt(dragon.damageSources().cactus(), 50), "Warding hit failed");
            near(h, before - dragon.getHealth(), 6.36364, "Warding toughness was omitted from damage");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_trio")
    public static void exactBaseRecipesAcceptEveryHeartAndBloodCombination(GameTestHelper h) {
        var ward = wardGrid(1);
        assertOutput(h, ward, 0);
        var hearts = tagged("dragon_hearts");
        var bloods = tagged("dragon_bloods");
        h.assertTrue(hearts.size() == 3 && bloods.size() == 3, "Expected three original heart and blood types");
        for (var heart : hearts) for (var blood : bloods) assertOutput(h, natureGrid(heart, blood, 1), 1);
        var missing = wardGrid(1);
        missing.setItem(1, ItemStack.EMPTY);
        reject(h, missing, 0, "missing iron block");
        var corners = grid(3, 3);
        for (int slot : new int[]{0, 2, 6, 8}) corners.setItem(slot, new ItemStack(Items.IRON_BLOCK));
        corners.setItem(4, new ItemStack(Items.NAME_TAG));
        reject(h, corners, 0, "iron blocks in corners");
        var ingots = wardGrid(1);
        ingots.setItem(1, new ItemStack(Items.IRON_INGOT));
        reject(h, ingots, 0, "iron ingot instead of block");
        var wrongFlower = natureGrid(hearts.get(0), bloods.get(0), 1);
        wrongFlower.setItem(3, new ItemStack(Items.PINK_PETALS));
        reject(h, wrongFlower, 1, "pink petals instead of cave spore blossom");
        var reverse = natureGrid(hearts.get(0), bloods.get(0), 1);
        reverse.setItem(1, new ItemStack(bloods.get(0)));
        reverse.setItem(7, new ItemStack(Items.NAME_TAG));
        reject(h, reverse, 1, "vertical reversal");
        var extra = natureGrid(hearts.get(0), bloods.get(0), 1);
        extra.setItem(0, new ItemStack(Items.DIRT));
        reject(h, extra, 1, "extra ingredient");
        h.assertTrue(!recipe(h, 0).canCraftInDimensions(2, 2) && !recipe(h, 1).canCraftInDimensions(2, 2),
                "Full crafting recipes incorrectly fit the player grid");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_trio")
    public static void compositeRecipeAcceptsEveryTwoIngredientPositionOnly(GameTestHelper h) {
        int accepted = 0;
        for (int size : new int[]{2, 3}) for (int a = 0; a < size * size; a++) {
            for (int b = 0; b < size * size; b++) if (a != b) {
                var grid = grid(size, size);
                grid.setItem(a, new ItemStack(ModItems.WARDING_EMBLEM.get()));
                grid.setItem(b, new ItemStack(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()));
                assertOutput(h, grid, 2);
                accepted++;
            }
        }
        h.assertTrue(accepted == 84, "Composite placement coverage changed");
        var duplicate = grid(2, 2);
        duplicate.setItem(0, new ItemStack(ModItems.WARDING_EMBLEM.get()));
        duplicate.setItem(3, new ItemStack(ModItems.WARDING_EMBLEM.get()));
        reject(h, duplicate, 2, "two warding emblems");
        duplicate.setItem(3, new ItemStack(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()));
        duplicate.setItem(1, new ItemStack(Items.NAME_TAG));
        reject(h, duplicate, 2, "extra name tag");
        duplicate.setItem(1, ItemStack.EMPTY);
        duplicate.setItem(0, ItemStack.EMPTY);
        reject(h, duplicate, 2, "missing emblem");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_trio")
    public static void actualCraftingConsumesIngredientsAndKeepsNativeBloodRemainder(GameTestHelper h) {
        try (var f = new PlayerFixture(h)) {
            var inputs = List.of(wardGrid(3), natureGrid(tagged("dragon_hearts").get(0),
                    tagged("dragon_bloods").get(0), 3), grid(3, 3));
            inputs.get(2).setItem(0, new ItemStack(ModItems.WARDING_EMBLEM.get()));
            inputs.get(2).setItem(8, new ItemStack(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()));
            for (int r = 0; r < inputs.size(); r++) {
                f.player.getInventory().clearContent();
                var menu = new CraftingMenu(1, f.player.getInventory(),
                        ContainerLevelAccess.create(h.getLevel(), h.absolutePos(BlockPos.ZERO)));
                var input = inputs.get(r);
                var remainders = recipe(h, r).getRemainingItems(input);
                for (int i = 0; i < 9; i++) menu.getSlot(i + 1).set(input.getItem(i).copy());
                var output = menu.getSlot(0).remove(1);
                h.assertTrue(output.is(accessories().get(r)) && output.getCount() == 1 && output.getMaxStackSize() == 1,
                        "Actual craft output or accessory stack limit is wrong");
                menu.getSlot(0).onTake(f.player, output);
                for (int i = 0; i < 9; i++) {
                    var before = input.getItem(i);
                    var after = menu.getSlot(i + 1).getItem();
                    if (before.isEmpty()) h.assertTrue(after.isEmpty(), "Empty crafting slot acquired an item");
                    else if (before.getCount() > 1) h.assertTrue(after.is(before.getItem())
                                    && after.getCount() == before.getCount() - 1, "Craft did not consume one input");
                    else h.assertTrue(ItemStack.isSameItemSameTags(after, remainders.get(i)),
                                "Single crafting input remainder differs from native recipe behavior");
                }
                if (r == 1) h.assertTrue(remainders.get(7).isEmpty()
                                && f.player.getInventory().countItem(Items.GLASS_BOTTLE) == 0,
                        "Craft invented a glass bottle not supplied by the original IAF blood item");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "accessory_trio")
    public static void eachNewRecipeMaterialIndependentlyUnlocksItsBookAndRecipe(GameTestHelper h) {
        var naturalMaterials = new ArrayList<Item>(tagged("dragon_hearts"));
        naturalMaterials.addAll(tagged("dragon_bloods"));
        naturalMaterials.add(Items.SPORE_BLOSSOM);
        naturalMaterials.add(Items.NAME_TAG);
        var materials = List.of(List.of(Items.IRON_BLOCK, Items.NAME_TAG), naturalMaterials,
                List.of(ModItems.WARDING_EMBLEM.get(), ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()));
        try (var f = new PlayerFixture(h)) {
            for (int i = 0; i < IDS.size(); i++) for (var material : materials.get(i)) {
                resetDiscovery(f.player);
                f.player.getInventory().setItem(0, new ItemStack(material));
                f.player.inventoryMenu.broadcastChanges();
                h.assertTrue(done(f.player, id("book/" + IDS.get(i)))
                                && f.player.getRecipeBook().contains(id(IDS.get(i))),
                        "A sole recipe ingredient did not unlock chapter and recipe: " + material);
                f.player.getInventory().clearContent();
                f.player.inventoryMenu.broadcastChanges();
                h.assertTrue(done(f.player, id("book/" + IDS.get(i))), "Chapter relocked after material was removed");
            }
            resetDiscovery(f.player);
            f.player.getInventory().setItem(0, new ItemStack(ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get()));
            f.player.inventoryMenu.broadcastChanges();
            for (var name : IDS) h.assertTrue(!done(f.player, id("book/" + name)),
                    "Finished composite bypassed raw/direct ingredient discovery");
            resetDiscovery(f.player);
            f.player.awardRecipesByKey(IDS.stream().map(AccessoryTrioGameTests::id).toArray(ResourceLocation[]::new));
            for (var name : IDS) h.assertTrue(!done(f.player, id("book/" + name)),
                    "Recipe knowledge bypassed chapter material gate");
        }
        var manager = h.getLevel().getServer().getAdvancements();
        for (var name : IDS) {
            var gate = manager.getAdvancement(id("book/" + name));
            h.assertTrue(gate != null && gate.getDisplay() == null && gate.getParent() == null
                            && gate.getRewards() == AdvancementRewards.EMPTY, "New book gate is not silent and independent");
        }
        h.assertTrue(manager.getAllAdvancements().stream().filter(a -> a.getId().getNamespace().equals(DragonMaid.MODID)
                        && a.getDisplay() != null).count() == 4, "New accessory gates changed the four visible milestones");
        h.succeed();
    }

    private static void resetDiscovery(ServerPlayer player) {
        player.getInventory().clearContent();
        player.inventoryMenu.broadcastChanges();
        for (var name : IDS) {
            player.resetRecipes(List.of(player.server.getRecipeManager().byKey(id(name)).orElseThrow()));
            for (var path : List.of("book/", "recipes/misc/")) {
                var advancement = player.server.getAdvancements().getAdvancement(id(path + name));
                if (advancement == null) throw new AssertionError("Missing discovery " + path + name);
                for (var criterion : advancement.getCriteria().keySet()) player.getAdvancements().revoke(advancement, criterion);
            }
        }
    }
    private static boolean done(ServerPlayer player, ResourceLocation id) {
        var advancement = player.server.getAdvancements().getAdvancement(id);
        if (advancement == null) throw new AssertionError("Missing advancement " + id);
        return player.getAdvancements().getOrStartProgress(advancement).isDone();
    }
    private static void ticks(EntityDragonBase dragon, int count) {
        for (int i = 0; i < count; i++) dragon.tick();
    }
    private static void equip(EntityDragonBase dragon, int slot, Item item) {
        DragonForms.state(dragon).dragonmaid$getAccessories().setItem(slot, new ItemStack(item));
    }
    private static void unequip(EntityDragonBase dragon, int slot) {
        DragonForms.state(dragon).dragonmaid$getAccessories().removeItem(slot, 1);
    }
    private static void near(GameTestHelper h, double actual, double expected, String message) {
        h.assertTrue(Math.abs(actual - expected) < 0.0001, message + "; actual=" + actual + ", expected=" + expected);
    }
    private static double originalsAmount(java.util.Collection<AttributeModifier> modifiers) {
        return modifiers.stream().mapToDouble(AttributeModifier::getAmount).sum();
    }
    private static String label(EntityDragonBase dragon) {
        return dragon.getType() + (DragonForms.isHumanoid(dragon) ? " humanoid" : " dragon") + " stage " + dragon.getDragonStage();
    }
    private static List<Item> accessories() {
        return List.of(ModItems.WARDING_EMBLEM.get(), ModItems.NATURAL_DRAGON_HEART_NECKLACE.get(),
                ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get());
    }
    private static List<EntityType<? extends EntityDragonBase>> species() {
        return List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get(),
                IafEntityRegistry.LIGHTNING_DRAGON.get());
    }
    private static ResourceLocation id(String path) { return new ResourceLocation(DragonMaid.MODID, path); }
    private static List<Item> tagged(String path) {
        var result = new ArrayList<Item>();
        var tag = TagKey.create(Registries.ITEM, new ResourceLocation("iceandfire", path));
        for (var holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) result.add(holder.value());
        return result;
    }
    private static CraftingRecipe recipe(GameTestHelper h, int index) {
        return (CraftingRecipe) h.getLevel().getRecipeManager().byKey(id(IDS.get(index))).orElseThrow();
    }
    private static void assertOutput(GameTestHelper h, TransientCraftingContainer grid, int index) {
        var found = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, h.getLevel());
        h.assertTrue(found.isPresent() && found.get().getId().equals(id(IDS.get(index))), "Recipe did not match " + IDS.get(index));
        var output = found.orElseThrow().assemble(grid, h.getLevel().registryAccess());
        h.assertTrue(output.is(accessories().get(index)) && output.getCount() == 1, "Recipe output wrong " + IDS.get(index));
    }
    private static void reject(GameTestHelper h, TransientCraftingContainer grid, int index, String reason) {
        h.assertTrue(!recipe(h, index).matches(grid, h.getLevel()), IDS.get(index) + " accepted " + reason);
    }
    private static TransientCraftingContainer wardGrid(int count) {
        var grid = grid(3, 3);
        for (int slot : new int[]{1, 3, 5, 7}) grid.setItem(slot, new ItemStack(Items.IRON_BLOCK, count));
        grid.setItem(4, new ItemStack(Items.NAME_TAG, count));
        return grid;
    }
    private static TransientCraftingContainer natureGrid(Item heart, Item blood, int count) {
        var grid = grid(3, 3);
        grid.setItem(1, new ItemStack(Items.NAME_TAG, count));
        grid.setItem(3, new ItemStack(Items.SPORE_BLOSSOM, count));
        grid.setItem(4, new ItemStack(heart, count));
        grid.setItem(5, new ItemStack(Items.SPORE_BLOSSOM, count));
        grid.setItem(7, new ItemStack(blood, count));
        return grid;
    }
    private static TransientCraftingContainer grid(int width, int height) {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        }, width, height);
    }
    private static final class DragonFixture implements AutoCloseable {
        private final GameTestHelper h;
        private final ServerPlayer owner;
        private final List<EntityDragonBase> dragons = new ArrayList<>();
        private DragonFixture(GameTestHelper h) {
            this.h = h;
            owner = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "TrioOwner"));
            owner.setGameMode(GameType.SURVIVAL);
            owner.setPos(h.absoluteVec(new Vec3(4.5, 90, 4.5)));
            h.getLevel().addNewPlayer(owner);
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
            dragon.setPos(owner.position().add(1, 0, 0));
            dragon.setOnGround(true);
            DragonForms.state(dragon).dragonmaid$setKnowledge(300);
            DragonForms.state(dragon).dragonmaid$setHumanoid(human);
            h.getLevel().addFreshEntity(dragon);
            dragon.setHealth(dragon.getMaxHealth());
            return dragon;
        }
        @Override public void close() {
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
                    new GameProfile(uuid, "trio-" + uuid.toString().substring(0, 8)));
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
