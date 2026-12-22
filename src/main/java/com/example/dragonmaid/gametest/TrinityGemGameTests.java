package com.example.dragonmaid.gametest;

import com.example.dragonmaid.BuildFeatures;
import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.advancement.DragonAdvancements;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.github.alexthe666.iceandfire.item.ItemSummoningCrystal;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.advancements.FrameType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class TrinityGemGameTests {
    private static final ResourceLocation RECIPE = new ResourceLocation(DragonMaid.MODID, "trinity_dragon_gem");

    @GameTest(template = "empty", batch = "trinity_gem")
    public static void recipeAcceptsAllOrdersAndRejectsWrongIngredients(GameTestHelper h) {
        var ingredients = crystals();
        int accepted = 0;
        // Every three occupied slots, and all six ingredient orders, in both available grids.
        for (int size : new int[]{2, 3}) {
            var grid = grid(size, size);
            for (int first = 0; first < size * size; first++) {
                for (int second = first + 1; second < size * size; second++) {
                    for (int third = second + 1; third < size * size; third++) {
                        for (int a = 0; a < 3; a++) {
                            for (int b = 0; b < 3; b++) {
                                if (a == b) continue;
                                int c = 3 - a - b;
                                grid.clearContent();
                                grid.setItem(first, new ItemStack(ingredients.get(a)));
                                grid.setItem(second, new ItemStack(ingredients.get(b)));
                                grid.setItem(third, new ItemStack(ingredients.get(c)));
                                var found = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, h.getLevel());
                                h.assertTrue(found.isPresent() && found.get().getId().equals(RECIPE),
                                        "Missing shapeless combination size=" + size + " slots=" + first + "," + second + "," + third);
                                var result = found.orElseThrow().assemble(grid, h.getLevel().registryAccess());
                                h.assertTrue(result.is(ModItems.TRINITY_DRAGON_GEM.get()) && result.getCount() == 1
                                                && !ItemSummoningCrystal.hasDragon(result),
                                        "Recipe did not make one unbound trinity gem");
                                accepted++;
                            }
                        }
                    }
                }
            }
        }
        h.assertTrue(accepted == 528, "Shapeless placement coverage changed");
        var recipe = (CraftingRecipe) h.getLevel().getRecipeManager().byKey(RECIPE).orElseThrow();
        var grid = grid(3, 3);
        for (int changed = 0; changed < 3; changed++) {
            for (int i = 0; i < 3; i++) grid.setItem(i, new ItemStack(ingredients.get(i)));
            grid.setItem(changed, ItemStack.EMPTY);
            h.assertTrue(!recipe.matches(grid, h.getLevel()), "Recipe accepted a missing species " + changed);
            grid.setItem(changed, new ItemStack(ingredients.get((changed + 1) % 3)));
            h.assertTrue(!recipe.matches(grid, h.getLevel()), "Recipe accepted duplicate species " + changed);
            grid.setItem(changed, new ItemStack(Items.DIAMOND));
            h.assertTrue(!recipe.matches(grid, h.getLevel()), "Recipe accepted an unrelated gem " + changed);
        }
        grid.clearContent();
        for (int i = 0; i < 3; i++) grid.setItem(i, new ItemStack(ingredients.get(i)));
        grid.setItem(8, new ItemStack(Items.DIRT));
        h.assertTrue(!recipe.matches(grid, h.getLevel()), "Recipe accepted an extra ingredient");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "trinity_gem")
    public static void craftingTableConsumesOneOfEachOriginalCrystal(GameTestHelper h) {
        try (var fixture = new Fixture(h)) {
            var menu = new CraftingMenu(1, fixture.owner.getInventory(),
                    ContainerLevelAccess.create(h.getLevel(), h.absolutePos(BlockPos.ZERO)));
            int[] slots = {1, 5, 9};
            var ingredients = crystals();
            for (int i = 0; i < slots.length; i++) menu.getSlot(slots[i]).set(new ItemStack(ingredients.get(i)));
            var result = menu.getSlot(0).remove(1);
            h.assertTrue(result.is(ModItems.TRINITY_DRAGON_GEM.get()) && result.getCount() == 1,
                    "Real crafting table did not produce one trinity gem");
            menu.getSlot(0).onTake(fixture.owner, result);
            for (int slot : slots) h.assertTrue(menu.getSlot(slot).getItem().isEmpty(),
                    "Crafting table did not consume exactly one crystal in slot " + slot);
            h.assertTrue(!ItemSummoningCrystal.hasDragon(result) && result.getMaxStackSize() == 1,
                    "Crafting output starts bound or is stackable");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "trinity_gem")
    public static void advancementsUseNewIconsWithoutChangingConditions(GameTestHelper h) {
        checkAdvancement(h, DragonAdvancements.TRINITY_OF_DRAGONS, ModItems.TRINITY_DRAGON_GEM.get(),
                DragonAdvancements.CLOSER_COMPANION, FrameType.CHALLENGE);
        checkAdvancement(h, DragonAdvancements.CLOSER_COMPANION, ModItems.GUARDIAN_TAG.get(),
                DragonAdvancements.WELCOME, FrameType.GOAL);
        checkAdvancement(h, DragonAdvancements.MAID_FOR_HUNTING, IafItemRegistry.DRAGONBONE_SWORD.get(),
                DragonAdvancements.CLOSER_COMPANION, FrameType.GOAL);
        var root = h.getLevel().getServer().getAdvancements().getAdvancement(DragonAdvancements.WELCOME);
        h.assertTrue(root != null && root.getDisplay() != null && root.getDisplay().getIcon().is(ModItems.DRAGON_MAID_GUIDE.get()),
                "New journey lost the guide icon");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "trinity_gem")
    public static void creativeTabGroupsItemsByUse(GameTestHelper h) {
        var tab = DragonMaid.DRAGON_MAID_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(h.getLevel().enabledFeatures(), true,
                h.getLevel().registryAccess()));
        var expected = new ArrayList<>(List.of("dragon_maid_guide", "trinity_dragon_gem", "reinforced_dragon_horn",
                "dragon_mirror"));
        if (BuildFeatures.RECALL) {
            expected.add("dragon_recall_altar");
        }
        expected.addAll(List.of("petrification_remedy", "kaishaku_blade",
                "miniaturization_charm", "guardian_tag", "warding_emblem", "guardian_pendant",
                "thornfeather_charm", "guardian_thornfeather_emblem", "natural_dragon_heart_necklace",
                "dragon_heart_emblem_necklace",
                "majesty_eye_pendant", "wild_pendant", "rending_claw", "hunter_king_pendant",
                "venomfang_pendant", "frosty_tail_fin", "wing_guard_legend", "ancestral_bone_seal",
                "living_bone_seal", "old_world_ender_seal", "wild_dragon_trial_bait",
                "dragon_breath_emblem", "steaming_drink", "icy_drink", "lightning_discharge_device",
                "ultimate_dragon_breath_device"));
        for (String set : List.of("service", "kimono", "xia", "viking", "frostsilver")) {
            for (String slot : List.of("head", "neck", "body", "tail")) {
                expected.add(set + "_dragon_armor_" + slot);
            }
        }
        for (String blade : List.of("jian", "katana")) {
            for (String material : List.of("wooden", "stone", "copper", "silver", "iron", "golden", "diamond",
                    "netherite", "dragonbone")) {
                expected.add(material + "_" + blade);
            }
            for (String element : List.of("fire", "ice", "lightning")) {
                expected.add("dragonbone_" + blade + "_" + element);
            }
            for (String element : List.of("fire", "ice", "lightning")) {
                expected.add("dragonsteel_" + element + "_" + blade);
            }
        }
        var actual = tab.getDisplayItems().stream()
                .map(stack -> ForgeRegistries.ITEMS.getKey(stack.getItem())).toList();
        var expectedIds = expected.stream().map(path -> new ResourceLocation(DragonMaid.MODID, path)).toList();
        h.assertTrue(actual.equals(expectedIds), "Unexpected creative tab contents or order: " + actual);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "trinity_gem")
    public static void bindsOneOwnedDragonOfEitherFormAndPersists(GameTestHelper h) {
        try (var fixture = new Fixture(h)) {
            for (var type : species()) {
                for (boolean human : new boolean[]{false, true}) {
                    for (boolean shifting : new boolean[]{false, true}) {
                        var dragon = fixture.dragon(type, fixture.owner, human);
                        fixture.owner.setShiftKeyDown(shifting);
                        var stack = new ItemStack(ModItems.TRINITY_DRAGON_GEM.get());
                        fixture.owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        dragon.mobInteract(fixture.owner, InteractionHand.MAIN_HAND);
                        h.assertTrue(ItemSummoningCrystal.hasDragon(stack) && dragon.isBoundToCrystal(),
                                "Owner could not bind " + label(dragon) + " shift=" + shifting);
                        h.assertTrue(!dragon.isRemoved() && stack.getCount() == 1,
                                "Binding captured the dragon or consumed the gem " + label(dragon));
                        var binding = stack.getTag().getCompound("Dragon");
                        h.assertTrue(binding.hasUUID("DragonUUID") && binding.getUUID("DragonUUID").equals(dragon.getUUID())
                                        && binding.getString("CustomName").equals(dragon.getCustomName().getString()),
                                "Native crystal binding lost the dragon identity/name " + label(dragon));
                        var restoredStack = ItemStack.of(stack.save(new CompoundTag()));
                        h.assertTrue(restoredStack.is(ModItems.TRINITY_DRAGON_GEM.get())
                                        && ItemSummoningCrystal.hasDragon(restoredStack) && ItemStack.isSameItemSameTags(stack, restoredStack),
                                "Bound gem did not survive item NBT save/load " + label(dragon));
                        var restoredDragon = type.create(h.getLevel());
                        fixture.dragons.add(restoredDragon);
                        restoredDragon.load(dragon.saveWithoutId(new CompoundTag()));
                        h.assertTrue(restoredDragon.isBoundToCrystal() && restoredDragon.isOwnedBy(fixture.owner)
                                        && DragonForms.isHumanoid(restoredDragon) == human,
                                "Dragon save/load lost crystal binding, owner or form " + label(dragon));
                        var second = fixture.dragon(type, fixture.owner, human);
                        var originalTag = stack.getTag().copy();
                        second.mobInteract(fixture.owner, InteractionHand.MAIN_HAND);
                        h.assertTrue(stack.getTag().equals(originalTag) && !second.isBoundToCrystal(),
                                "An already-bound gem rebound to a second dragon " + label(dragon));
                    }
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "trinity_gem")
    public static void nativeRecallPreservesFormsAndRecoverableInjury(GameTestHelper h) {
        try (var fixture = new Fixture(h)) {
            for (var type : species()) {
                for (boolean human : new boolean[]{false, true}) {
                    for (boolean injured : new boolean[]{false, true}) {
                        var dragon = fixture.dragon(type, fixture.owner, human);
                        if (injured) {
                            dragon.setHealth(0);
                            dragon.setModelDead(true);
                            DragonForms.state(dragon).dragonmaid$setRecoveryTicks(12345);
                            h.assertTrue(HumanoidLife.isInjured(dragon), "Injury fixture was not recoverable");
                        }
                        fixture.owner.setShiftKeyDown(false);
                        fixture.owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.TRINITY_DRAGON_GEM.get()));
                        dragon.mobInteract(fixture.owner, InteractionHand.MAIN_HAND);
                        h.assertTrue(ItemSummoningCrystal.hasDragon(fixture.owner.getMainHandItem()),
                                "Could not bind recall fixture " + label(dragon) + " injured=" + injured);
                        // Use the saved-and-restored item, as a player does after reloading their inventory.
                        var restored = ItemStack.of(fixture.owner.getMainHandItem().save(new CompoundTag()));
                        fixture.owner.setItemInHand(InteractionHand.MAIN_HAND, restored);
                        int age = dragon.getAgeInTicks();
                        float health = dragon.getHealth();
                        var uuid = dragon.getUUID();
                        var clicked = h.absolutePos(new BlockPos(6, 0, 6));
                        var destination = Vec3.atCenterOf(clicked.above());
                        var hit = new BlockHitResult(Vec3.atCenterOf(clicked), Direction.UP, clicked, false);
                        restored.getItem().useOn(new UseOnContext(fixture.owner, InteractionHand.MAIN_HAND, hit));
                        h.assertTrue(h.getLevel().getEntity(uuid) == dragon && !dragon.isRemoved()
                                        && dragon.position().distanceToSqr(destination) < 0.001,
                                "Native recall did not move the same loaded dragon " + label(dragon) + " injured=" + injured);
                        h.assertTrue(!ItemSummoningCrystal.hasDragon(restored) && !dragon.isBoundToCrystal() && restored.getCount() == 1,
                                "Native recall did not clear reusable binding " + label(dragon));
                        h.assertTrue(DragonForms.isHumanoid(dragon) == human && dragon.isOwnedBy(fixture.owner)
                                        && dragon.getAgeInTicks() == age && dragon.getHealth() == health,
                                "Recall changed form, owner, growth or health " + label(dragon));
                        h.assertTrue(HumanoidLife.isInjured(dragon) == injured
                                        && (!injured || dragon.isModelDead() && DragonForms.state(dragon).dragonmaid$getRecoveryTicks() == 12345),
                                "Recall changed recoverable injury or recovery timer " + label(dragon));
                        dragon.discard();
                    }
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "trinity_gem")
    public static void cannotBindForeignWildOrSpectatingDragons(GameTestHelper h) {
        try (var fixture = new Fixture(h)) {
            var stranger = fixture.player("GemStranger");
            for (var type : species()) {
                for (boolean human : new boolean[]{false, true}) {
                    for (var owner : new ServerPlayer[]{stranger, null}) {
                        var dragon = fixture.dragon(type, owner, human);
                        fixture.owner.setShiftKeyDown(false);
                        var stack = new ItemStack(ModItems.TRINITY_DRAGON_GEM.get());
                        fixture.owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        dragon.mobInteract(fixture.owner, InteractionHand.MAIN_HAND);
                        h.assertTrue(!ItemSummoningCrystal.hasDragon(stack) && !dragon.isBoundToCrystal()
                                        && stack.getCount() == 1 && !dragon.isRemoved(),
                                "Gem bound a foreign/wild dragon " + label(dragon));
                        h.assertTrue(owner == null ? !dragon.isTame() : dragon.isOwnedBy(owner),
                                "Gem altered ownership " + label(dragon));
                    }
                    for (boolean injured : new boolean[]{false, true}) {
                        var dragon = fixture.dragon(type, fixture.owner, human);
                        if (injured) {
                            dragon.setHealth(0);
                            dragon.setModelDead(true);
                        }
                        fixture.owner.setGameMode(GameType.SPECTATOR);
                        var stack = new ItemStack(ModItems.TRINITY_DRAGON_GEM.get());
                        fixture.owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        dragon.mobInteract(fixture.owner, InteractionHand.MAIN_HAND);
                        h.assertTrue(!ItemSummoningCrystal.hasDragon(stack) && !dragon.isBoundToCrystal()
                                        && stack.getCount() == 1 && !dragon.isRemoved(),
                                "Spectator bound an owned dragon " + label(dragon) + " injured=" + injured);
                        fixture.owner.setGameMode(GameType.SURVIVAL);
                    }
                }
            }
        }
        h.succeed();
    }

    private static void checkAdvancement(GameTestHelper h, ResourceLocation id, Item icon,
                                         ResourceLocation parent, FrameType frame) {
        var advancement = h.getLevel().getServer().getAdvancements().getAdvancement(id);
        h.assertTrue(advancement != null && advancement.getDisplay() != null
                        && advancement.getDisplay().getIcon().is(icon), "Incorrect loaded advancement icon " + id);
        h.assertTrue(advancement.getParent() != null && advancement.getParent().getId().equals(parent)
                        && advancement.getDisplay().getFrame() == frame, "Advancement hierarchy/frame changed " + id);
        h.assertTrue(advancement.getCriteria().keySet().equals(Set.of("completed"))
                        && advancement.getCriteria().get("completed").getTrigger() != null
                        && advancement.getCriteria().get("completed").getTrigger().getCriterion().equals(new ResourceLocation("minecraft", "impossible")),
                "Advancement completion criterion changed " + id);
        var requirements = advancement.getRequirements();
        h.assertTrue(requirements.length == 1 && requirements[0].length == 1 && requirements[0][0].equals("completed"),
                "Advancement completion requirement changed " + id);
    }

    private static List<Item> crystals() {
        return List.of(IafItemRegistry.SUMMONING_CRYSTAL_FIRE.get(), IafItemRegistry.SUMMONING_CRYSTAL_ICE.get(),
                IafItemRegistry.SUMMONING_CRYSTAL_LIGHTNING.get());
    }

    private static List<EntityType<? extends EntityDragonBase>> species() {
        return List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get(), IafEntityRegistry.LIGHTNING_DRAGON.get());
    }

    private static String label(EntityDragonBase dragon) {
        return dragon.getType() + (DragonForms.isHumanoid(dragon) ? " humanoid" : " dragon");
    }

    private static TransientCraftingContainer grid(int width, int height) {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        }, width, height);
    }

    private static final class Fixture implements AutoCloseable {
        private final GameTestHelper h;
        private final ServerPlayer owner;
        private final List<ServerPlayer> players = new ArrayList<>();
        private final List<EntityDragonBase> dragons = new ArrayList<>();

        private Fixture(GameTestHelper h) {
            this.h = h;
            owner = player("TrinityGem");
        }

        private ServerPlayer player(String name) {
            var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), name));
            players.add(player);
            player.setPos(h.absoluteVec(new Vec3(4.5, 20, 4.5)));
            player.setGameMode(GameType.SURVIVAL);
            h.getLevel().addNewPlayer(player);
            return player;
        }

        private EntityDragonBase dragon(EntityType<? extends EntityDragonBase> type, ServerPlayer owner, boolean human) {
            var dragon = type.create(h.getLevel());
            dragons.add(dragon);
            dragon.setAgeInDays(60);
            dragon.growDragon(0);
            if (owner != null) dragon.tame(owner);
            dragon.setCustomName(Component.literal("Trinity gem test"));
            dragon.setNoAi(true);
            dragon.setNoGravity(true);
            dragon.setCommand(0);
            dragon.setPos(this.owner.position().add(1, 0, 0));
            dragon.setOnGround(true);
            DragonForms.state(dragon).dragonmaid$setKnowledge(300);
            if (human) DragonForms.state(dragon).dragonmaid$setHumanoid(true);
            h.getLevel().addFreshEntity(dragon);
            return dragon;
        }

        @Override public void close() {
            dragons.forEach(Entity::discard);
            players.forEach(player -> h.getLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED));
        }
    }
}
