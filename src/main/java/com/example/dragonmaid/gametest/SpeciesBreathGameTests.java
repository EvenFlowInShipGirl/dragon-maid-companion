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

/** Real crafting menus, species permissions, damage paths and persistent native horn equipment. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class SpeciesBreathGameTests {
    private static final int[][] ORDERS = {{0,1,2},{0,2,1},{1,0,2},{1,2,0},{2,0,1},{2,1,0}};
    private static final String[] IDS = {"lightning_discharge_device", "steaming_drink", "icy_drink"};

    @GameTest(template = "empty", batch = "species_breath")
    public static void allVerticalPermutationsAndTranslatedLargerGridsCraftOne(GameTestHelper h) {
        for (int kind = 1; kind < 3; kind++) {
            var recipe = recipe(h, kind);
            h.assertTrue(recipe instanceof VerticalAccessoryRecipe && recipe.getSerializer() == ModRecipes.VERTICAL_ACCESSORY.get(),
                    "Species recipe did not use vertical serializer");
            for (var order : ORDERS) for (int col = 0; col < 3; col++) {
                var grid = input(kind, order, col, 0, 3, 3, 1);
                var found = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, h.getLevel());
                h.assertTrue(found.isPresent() && found.get().getId().equals(id(IDS[kind])), "Vertical permutation/column rejected");
                var result = found.orElseThrow().assemble(grid, h.getLevel().registryAccess());
                h.assertTrue(result.is(accessories().get(kind)) && result.getCount() == 1 && result.getMaxStackSize() == 1,
                        "Wrong species accessory result or stack limit");
            }
            for (int col = 0; col < 4; col++) for (int row = 0; row < 3; row++)
                h.assertTrue(recipe.matches(input(kind, ORDERS[5], col, row, 4, 5, 1), h.getLevel()),
                        "Larger crafting grid lost vertical translation");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void verticalRecipesRejectHorizontalGapsDiagonalsAndExtraMaterials(GameTestHelper h) {
        for (int kind = 1; kind < 3; kind++) {
            for (int missing = 0; missing < 3; missing++) {
                var grid = input(kind, ORDERS[0], 1, 0, 3, 3, 1);
                grid.setItem(missing * 3 + 1, ItemStack.EMPTY);
                reject(h, kind, grid, "missing row");
            }
            var horizontal = grid(3,3); var diagonal = grid(3,3);
            for (int i = 0; i < 3; i++) {
                horizontal.setItem(3+i, new ItemStack(materials(kind).get(i)));
                diagonal.setItem(i*4, new ItemStack(materials(kind).get(i)));
            }
            reject(h, kind, horizontal, "horizontal line"); reject(h, kind, diagonal, "diagonal");
            var extra = input(kind, ORDERS[0], 1, 0, 3, 3, 1);
            extra.setItem(0, new ItemStack(Items.STONE)); reject(h, kind, extra, "extra stone");
            var duplicate = input(kind, ORDERS[0], 1, 0, 3, 3, 1);
            duplicate.setItem(7, duplicate.getItem(1).copy()); reject(h, kind, duplicate, "duplicate ingredient");
            var gap = input(kind, ORDERS[0], 0, 0, 3, 4, 1);
            gap.setItem(9, gap.getItem(6)); gap.setItem(6, ItemStack.EMPTY); reject(h, kind, gap, "gap in column");
            h.assertTrue(!recipe(h,kind).canCraftInDimensions(2,2) && !recipe(h,kind).matches(grid(2,2), h.getLevel()),
                    "Vertical recipe fitted into player 2x2 grid");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void nativeJsonAndNetworkRoundTripsKeepCanonicalAutofillIngredients(GameTestHelper h) {
        var serializer = ModRecipes.VERTICAL_ACCESSORY.get();
        for (int kind = 1; kind < 3; kind++) {
            JsonObject json = new JsonObject(), keys = new JsonObject(), result = new JsonObject();
            JsonArray pattern = new JsonArray();
            for (int i = 0; i < 3; i++) {
                String key = String.valueOf((char)('A'+i)); pattern.add(key);
                JsonObject ingredient = new JsonObject();
                ingredient.addProperty("item", BuiltInRegistries.ITEM.getKey(materials(kind).get(i)).toString()); keys.add(key, ingredient);
            }
            json.addProperty("type", "dragonmaid:vertical_accessory"); json.addProperty("category", "misc");
            json.add("pattern",pattern); json.add("key",keys);
            result.addProperty("item", id(IDS[kind]).toString()); result.addProperty("count",1); json.add("result",result);
            var parsed = serializer.fromJson(id(IDS[kind]), json); var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                serializer.toNetwork(buffer, (VerticalAccessoryRecipe)recipe(h,kind));
                var received = serializer.fromNetwork(id(IDS[kind]),buffer);
                h.assertTrue(buffer.readableBytes() == 0, "Recipe packet left unread bytes");
                for (var candidate : List.of(parsed, received)) {
                    h.assertTrue(candidate.getWidth() == 1 && candidate.getHeight() == 3 && candidate.getIngredients().size() == 3,
                            "Recipe lost canonical native dimensions");
                    for (int row = 0; row < 3; row++) h.assertTrue(candidate.getIngredients().get(row).test(new ItemStack(materials(kind).get(row))),
                            "Native display/autofill ingredient changed");
                    for (var order : ORDERS) h.assertTrue(candidate.matches(input(kind,order,2,0,3,3,1),h.getLevel()),
                            "Round trip lost a manual ordering");
                }
            } finally { buffer.release(); }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void actualRecipeBookPlacesCanonicalColumnAndRefusesMissingIngredient(GameTestHelper h) {
        try (var f = new PlayerFixture(h)) {
            for (int kind = 1; kind < 3; kind++) {
                var recipe = recipe(h,kind); f.player.awardRecipes(List.of(recipe));
                for (boolean all : new boolean[]{false,true}) {
                    f.player.getInventory().clearContent();
                    for (int i = 0; i < 3; i++) f.player.getInventory().setItem(i,new ItemStack(materials(kind).get(i),3));
                    if (kind != 0) {
                        // Filled buckets cannot stack; the native recipe book also caps a grid slot at one.
                        f.player.getInventory().setItem(0,new ItemStack(materials(kind).get(0)));
                        f.player.getInventory().setItem(3,new ItemStack(materials(kind).get(0)));
                        f.player.getInventory().setItem(4,new ItemStack(materials(kind).get(0)));
                    }
                    var menu = crafting(h,f.player); menu.handlePlacement(all,recipe,f.player); int placed = all && kind == 0 ? 3 : 1;
                    h.assertTrue(menu.recipeMatches(recipe) && menu.getSlot(0).getItem().is(accessories().get(kind)),
                            "Actual native recipe book failed canonical column");
                    for (int i = 0; i < 3; i++) {
                        Item material = materials(kind).get(i); int gridCount = 0;
                        for (int slot = 1; slot <= 9; slot++) if (menu.getSlot(slot).getItem().is(material)) gridCount += menu.getSlot(slot).getItem().getCount();
                        h.assertTrue(gridCount == placed && f.player.getInventory().countItem(material) == 3-placed,
                                "Native recipe placement duplicated/lost a material");
                    }
                }
                f.player.getInventory().clearContent();
                f.player.getInventory().setItem(0,new ItemStack(materials(kind).get(0),3));
                f.player.getInventory().setItem(1,new ItemStack(materials(kind).get(1),3));
                var incomplete = crafting(h,f.player); incomplete.handlePlacement(false,recipe,f.player);
                for (int slot = 0; slot < 10; slot++) h.assertTrue(incomplete.getSlot(slot).getItem().isEmpty(),
                        "Incomplete recipe auto-filled or produced output");
                h.assertTrue(f.player.getInventory().countItem(materials(kind).get(0)) == 3
                        && f.player.getInventory().countItem(materials(kind).get(1)) == 3, "Rejected autofill consumed ingredients");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void actualCraftingConsumesOneEachAndReturnsNativeBuckets(GameTestHelper h) {
        try (var f = new PlayerFixture(h)) {
            for (int kind = 1; kind < 3; kind++) for (int count : kind == 0 ? new int[]{1,3} : new int[]{1}) {
                f.player.getInventory().clearContent(); var grid = input(kind,ORDERS[4],2,0,3,3,count); var menu = crafting(h,f.player);
                for (int slot = 0; slot < 9; slot++) menu.getSlot(slot+1).set(grid.getItem(slot).copy());
                var output = menu.getSlot(0).remove(1);
                h.assertTrue(output.is(accessories().get(kind)) && output.getCount() == 1, "Crafting menu did not return one accessory");
                menu.getSlot(0).onTake(f.player,output);
                for (int row = 0; row < 3; row++) {
                    var before = grid.getItem(row*3+2); var after = menu.getSlot(row*3+3).getItem();
                    // Vanilla lava has craftRemainder(BUCKET); powder snow deliberately has none.
                    boolean bucket = before.is(Items.LAVA_BUCKET);
                    if (count > 1) h.assertTrue(after.is(before.getItem()) && after.getCount() == count-1,
                            "Actual craft did not consume exactly one material");
                    else h.assertTrue(bucket ? after.is(Items.BUCKET) && after.getCount() == 1 : after.isEmpty(),
                            "Native crafting remainder was lost/invented: ingredient=" + before + ", remainder=" + after);
                }
                h.assertTrue(f.player.getInventory().countItem(Items.BUCKET) == (kind != 0 && count > 1 ? 1 : 0),
                        "Crafting lost or duplicated bucket remainder");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void lightningDeviceUsesCopperCrossAndConsumesMaterials(GameTestHelper h) {
        var recipe = recipe(h, 0);
        h.assertTrue(recipe instanceof net.minecraft.world.item.crafting.ShapedRecipe,
                "Lightning device should use the vanilla shaped recipe");
        var cross = lightningCross(3, 3, 0, 0);
        h.assertTrue(recipe.matches(cross, h.getLevel()), "Correct copper cross rejected");
        h.assertTrue(recipe.assemble(cross, h.getLevel().registryAccess()).is(accessories().get(0)),
                "Correct cross did not yield the device");
        h.assertTrue(recipe.matches(lightningCross(5, 5, 1, 1), h.getLevel()),
                "Shaped recipe could not be translated inside a larger grid");
        var old = grid(3, 3);
        old.setItem(1, new ItemStack(Items.CHAIN));
        old.setItem(4, new ItemStack(Items.COPPER_INGOT));
        old.setItem(7, new ItemStack(Items.LIGHTNING_ROD));
        h.assertTrue(!recipe.matches(old, h.getLevel()), "Old vertical recipe still accepted");
        for (int slot : new int[]{1, 3, 4, 5, 7}) {
            var missing = lightningCross(3, 3, 0, 0); missing.setItem(slot, ItemStack.EMPTY);
            h.assertTrue(!recipe.matches(missing, h.getLevel()), "Cross accepted a missing ingredient");
        }
        var extra = lightningCross(3, 3, 0, 0); extra.setItem(0, new ItemStack(Items.STONE));
        h.assertTrue(!recipe.matches(extra, h.getLevel()), "Cross accepted an occupied corner");
        var reversed = lightningCross(3, 3, 0, 0);
        reversed.setItem(1, new ItemStack(Items.LIGHTNING_ROD));
        reversed.setItem(7, new ItemStack(Items.CHAIN));
        h.assertTrue(!recipe.matches(reversed, h.getLevel()), "Cross accepted reversed vertical materials");
        h.assertTrue(!recipe.canCraftInDimensions(2, 2), "Cross fitted in player crafting grid");
        try (var f = new PlayerFixture(h)) {
            var menu = crafting(h, f.player);
            for (int slot = 0; slot < 9; slot++) menu.getSlot(slot + 1).set(cross.getItem(slot).copy());
            var output = menu.getSlot(0).remove(1);
            h.assertTrue(output.is(accessories().get(0)) && output.getCount() == 1, "Cross crafting result was wrong");
            menu.getSlot(0).onTake(f.player, output);
            for (int slot = 1; slot <= 9; slot++) h.assertTrue(menu.getSlot(slot).getItem().isEmpty(),
                    "Cross craft did not consume exactly one item from each slot");
        }
        h.succeed();
    }

    private static TransientCraftingContainer lightningCross(int width, int height, int x, int y) {
        var result = grid(width, height);
        result.setItem(y * width + x + 1, new ItemStack(Items.CHAIN));
        result.setItem((y + 1) * width + x, new ItemStack(Items.COPPER_INGOT));
        result.setItem((y + 1) * width + x + 1, new ItemStack(Items.COPPER_BLOCK));
        result.setItem((y + 1) * width + x + 2, new ItemStack(Items.COPPER_INGOT));
        result.setItem((y + 2) * width + x + 1, new ItemStack(Items.LIGHTNING_ROD));
        return result;
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void everyDirectMaterialUnlocksOnlyPersistentSilentChapterAndRecipe(GameTestHelper h) {
        try (var f = new PlayerFixture(h)) {
            for (int kind = 0; kind < 3; kind++) {
                var gate = f.player.server.getAdvancements().getAdvancement(id("book/"+IDS[kind]));
                h.assertTrue(gate != null && gate.getDisplay() == null && gate.getParent() == null,
                        "Material chapter created a visible achievement");
                for (Item material : materials(kind)) {
                    resetDiscovery(f.player,kind);
                    f.player.getInventory().setItem(0,new ItemStack(material)); f.player.inventoryMenu.broadcastChanges();
                    h.assertTrue(done(f.player,kind) && f.player.getRecipeBook().contains(id(IDS[kind])),
                            "A sole direct ingredient did not unlock chapter and recipe");
                    f.player.getInventory().clearContent(); f.player.inventoryMenu.broadcastChanges();
                    h.assertTrue(done(f.player,kind), "Removed ingredient relocked chapter");
                }
                resetDiscovery(f.player,kind);
                f.player.getInventory().setItem(0,new ItemStack(accessories().get(kind))); f.player.inventoryMenu.broadcastChanges();
                h.assertTrue(!done(f.player,kind), "Finished accessory bypassed raw-material discovery");
                f.player.awardRecipes(List.of(recipe(h,kind)));
                h.assertTrue(!done(f.player,kind), "Awarded recipe bypassed book discovery");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void speciesMenuRestrictionsAndLockedOrWrongNbtHaveNoEffect(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (int kind = 0; kind < 3; kind++) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(types().get(kind),human,3); var menu = new AccessoryMenu(71,f.owner.getInventory(),dragon); f.owner.containerMenu = menu;
                for (int candidate = 0; candidate < 3; candidate++) {
                    var stack = new ItemStack(accessories().get(candidate));
                    h.assertTrue(DragonAccessories.accepts(stack,dragon) == (candidate == kind)
                            && menu.getSlot(5).mayPlace(stack) == (candidate == kind), "Species permission mismatch");
                    menu.setCarried(stack); menu.clicked(5,0,ClickType.PICKUP,f.owner);
                    h.assertTrue(menu.getCarried().isEmpty() == (candidate == kind), "Actual click bypassed species restriction");
                    equip(dragon,0,null); menu.setCarried(ItemStack.EMPTY);
                }
                equip(dragon,3,accessories().get(kind));
                near(h,DragonAccessories.breathDamageMultiplier(dragon),1,"Locked slot strengthened breath");
                DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(2);
                near(h,DragonAccessories.breathDamageMultiplier(dragon),multiplier(kind),"Unlocked retained accessory effect mismatch");
                equip(dragon,0,accessories().get(kind));
                near(h,DragonAccessories.breathDamageMultiplier(dragon),multiplier(kind),"Duplicate accessories stacked");
                DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(1); equip(dragon,3,null);
                equip(dragon,0,accessories().get((kind+1)%3));
                near(h,DragonAccessories.breathDamageMultiplier(dragon),1,"Wrong-species stored item remained active");
                h.assertTrue(DragonForms.state(dragon).dragonmaid$getAccessories().getItem(0).is(accessories().get((kind+1)%3)),
                        "Wrong-species persisted item was destructively removed");
                equip(dragon,0,null); menu.removed(f.owner);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void realDirectBreathDamageHasExactSpeciesBonusAtEveryStage(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (int kind = 0; kind < 3; kind++) for (int stage = 1; stage <= 5; stage++) {
                var dragon = f.dragon(types().get(kind),true,stage); var target = f.target(dragon);
                float base = stage * (kind == 0 ? 1.5F : 3F);
                hit(h,dragon,target,stage,base,false); equip(dragon,0,accessories().get(kind));
                near(h,HumanoidCombat.breathDamageAmount(dragon,stage),base*multiplier(kind),"Reported breath amount mismatch");
                hit(h,dragon,target,stage,base*multiplier(kind),false); hit(h,dragon,target,stage,7.25F,true);
                equip(dragon,0,null); hit(h,dragon,target,stage,base,false); target.discard();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void actualLightningBeamUsesCurrentEquipmentAndLeavesVisualTicksHarmless(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(0),true,3); var target = f.target(dragon);
            for (int state = 0; state < 4; state++) {
                equip(dragon,0,state == 1 ? accessories().get(0) : state == 2 ? accessories().get(1) : null);
                resetTarget(target); float before = target.getHealth(); HumanoidCombat.breath(dragon,target,false);
                near(h,before-target.getHealth(),0,"Visual-only beam tick damaged target"); HumanoidCombat.breath(dragon,target,true);
                near(h,before-target.getHealth(),4.5F*(state == 1 ? 1.3F : 1),"Actual lightning beam bonus mismatch");
            }
            target.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void movingFireIceWavesKeepLaunchDamageAcrossEquipmentAndFormChanges(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (int kind = 1; kind < 3; kind++) for (int scenario = 0; scenario < 3; scenario++) {
                var dragon = f.dragon(types().get(kind),true,3); var target = f.target(dragon);
                boolean enhancedAtLaunch = scenario != 2; equip(dragon,0,enhancedAtLaunch ? accessories().get(kind) : null);
                HumanoidCombat.breath(dragon,target,true);
                h.assertTrue(MovingBreaths.activeCount(h.getLevel(),dragon.getUUID()) == 1,"Actual fire/ice emit did not create wave");
                if (scenario == 0) equip(dragon,0,null);
                else if (scenario == 1) DragonForms.state(dragon).dragonmaid$setHumanoid(false);
                else equip(dragon,0,accessories().get(kind));
                float before = target.getHealth(); var profile = BreathProfile.forDragon(dragon);
                int steps = (int)Math.ceil(profile.range()/profile.speed())+2;
                for (int i = 0; i < steps; i++) MovingBreaths.advance(h.getLevel());
                near(h,before-target.getHealth(),9F*(enhancedAtLaunch ? 1.5F : 1),"Moving wave lost its launch damage snapshot");
                h.assertTrue(MovingBreaths.activeCount(h.getLevel(),dragon.getUUID()) == 0,"Wave survived beyond configured range");
                for (int i = 0; i < 3; i++) MovingBreaths.advance(h.getLevel());
                near(h,before-target.getHealth(),9F*(enhancedAtLaunch ? 1.5F : 1),"Expired wave dealt damage twice"); target.discard();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void actualChargesUseBreathBonusAndClawsStayIndependent(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (int kind = 0; kind < 3; kind++) {
                var dragon = f.dragon(types().get(kind),true,5); var target = f.target(dragon);
                target.setPos(dragon.position().add(0,0,1)); dragon.setTarget(target);
                float claw = (float)dragon.getAttributeValue(Attributes.ATTACK_DAMAGE);
                for (boolean equipped : new boolean[]{false,true}) {
                    equip(dragon,0,equipped ? accessories().get(kind) : null); resetTarget(target);
                    float before = target.getHealth(); HumanoidCombat.claw(dragon,2.5);
                    near(h,before-target.getHealth(),claw,"Claw damage was altered by breath accessory");
                    resetTarget(target); before = target.getHealth(); var charge = SafeDragonCharges.launch(dragon,target);
                    h.assertTrue(charge != null,"Actual elemental charge failed to launch");
                    float expected = charge.getDamage()*5*(equipped ? multiplier(kind) : 1);
                    equip(dragon,0,null); // In-flight damage keeps the launch snapshot.
                    SafeDragonCharges.impact(charge,new EntityHitResult(target));
                    near(h,before-target.getHealth(),expected,"Elemental charge lost its launch-time bonus");
                }
                target.discard();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "species_breath")
    public static void nativeHornPersistsEachSpeciesAccessoryAndItsFormScope(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (int kind = 0; kind < 3; kind++) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(types().get(kind),human,3); equip(dragon,0,accessories().get(kind));
                var uuid = dragon.getUUID(); var horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get());
                f.owner.setItemInHand(InteractionHand.MAIN_HAND,horn);
                var capture = horn.getItem().interactLivingEntity(horn,f.owner,dragon,InteractionHand.MAIN_HAND);
                h.assertTrue(capture.consumesAction() && dragon.isRemoved(),"Native horn rejected equipped dragon");
                horn = ItemStack.of(horn.save(new CompoundTag())); f.owner.setItemInHand(InteractionHand.MAIN_HAND,horn);
                var floor = BlockPos.containing(f.owner.position().add(4,-2,0)); h.getLevel().setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
                horn.useOn(new UseOnContext(f.owner,InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(floor),Direction.UP,floor,false)));
                var restored = h.getLevel().getEntity(uuid); h.assertTrue(restored instanceof EntityDragonBase,"Native horn lost dragon identity");
                var released = (EntityDragonBase)restored; f.dragons.add(released);
                h.assertTrue(DragonForms.isHumanoid(released) == human && DragonForms.state(released).dragonmaid$getAccessories().getItem(0)
                        .is(accessories().get(kind)),"Horn did not preserve form and species equipment");
                near(h,DragonAccessories.breathDamageMultiplier(released),multiplier(kind),"Horn restore lost breath bonus");
                h.getLevel().setBlockAndUpdate(floor,Blocks.AIR.defaultBlockState()); released.discard();
            }
        }
        h.succeed();
    }

    private static List<Item> accessories() { return List.of(ModItems.LIGHTNING_DISCHARGE_DEVICE.get(),ModItems.STEAMING_DRINK.get(),ModItems.ICY_DRINK.get()); }
    private static List<Item> materials(int kind) {
        return switch (kind) {
            case 0 -> List.of(Items.CHAIN,Items.COPPER_INGOT,Items.COPPER_BLOCK,Items.LIGHTNING_ROD);
            case 1 -> List.of(Items.LAVA_BUCKET,Items.MAGMA_CREAM,Items.BLAZE_ROD);
            default -> List.of(Items.POWDER_SNOW_BUCKET,Items.BLUE_ICE,
                    BuiltInRegistries.ITEM.get(new ResourceLocation("iceandfire","dragon_ice_spikes")));
        };
    }
    private static List<EntityType<? extends EntityDragonBase>> types() {
        return List.of(IafEntityRegistry.LIGHTNING_DRAGON.get(),IafEntityRegistry.FIRE_DRAGON.get(),IafEntityRegistry.ICE_DRAGON.get());
    }
    private static float multiplier(int kind) { return kind == 0 ? 1.3F : 1.5F; }
    private static ResourceLocation id(String path) { return new ResourceLocation(DragonMaid.MODID,path); }
    private static CraftingRecipe recipe(GameTestHelper h,int kind) {
        return (CraftingRecipe)h.getLevel().getRecipeManager().byKey(id(IDS[kind])).orElseThrow();
    }
    private static CraftingMenu crafting(GameTestHelper h,ServerPlayer player) {
        return new CraftingMenu(1,player.getInventory(),ContainerLevelAccess.create(h.getLevel(),h.absolutePos(BlockPos.ZERO)));
    }
    private static TransientCraftingContainer input(int kind,int[] order,int col,int row,int width,int height,int count) {
        var grid = grid(width,height);
        for (int i = 0; i < 3; i++) grid.setItem((row+i)*width+col,new ItemStack(materials(kind).get(order[i]),count));
        return grid;
    }
    private static TransientCraftingContainer grid(int width,int height) {
        return new TransientCraftingContainer(new AbstractContainerMenu(null,-1) {
            @Override public ItemStack quickMoveStack(Player player,int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        },width,height);
    }
    private static void reject(GameTestHelper h,int kind,TransientCraftingContainer grid,String reason) {
        h.assertTrue(!recipe(h,kind).matches(grid,h.getLevel()),"Vertical recipe accepted "+reason);
    }
    private static void equip(EntityDragonBase dragon,int slot,Item item) {
        DragonForms.state(dragon).dragonmaid$getAccessories().setItem(slot,item == null ? ItemStack.EMPTY : new ItemStack(item));
    }
    private static void near(GameTestHelper h,double actual,double expected,String message) {
        h.assertTrue(Math.abs(actual-expected) < 0.005,message+": actual="+actual+", expected="+expected);
    }
    private static void resetTarget(Zombie target) {
        target.invulnerableTime = 0; target.clearFire(); target.removeAllEffects(); target.setHealth(target.getMaxHealth());
    }
    private static void hit(GameTestHelper h,EntityDragonBase dragon,Zombie target,int stage,float expected,boolean scalar) {
        resetTarget(target); float before = target.getHealth();
        boolean landed = scalar ? HumanoidCombat.damage(dragon,target,stage,expected) : HumanoidCombat.damage(dragon,target,stage);
        h.assertTrue(landed,"Real dragon breath damage was rejected"); near(h,before-target.getHealth(),expected,"Real dragon damage amount mismatch");
    }
    private static void resetDiscovery(ServerPlayer player,int kind) {
        player.getInventory().clearContent(); player.inventoryMenu.broadcastChanges();
        player.resetRecipes(List.of(player.server.getRecipeManager().byKey(id(IDS[kind])).orElseThrow()));
        for (String prefix : List.of("book/","recipes/misc/")) {
            var advancement = player.server.getAdvancements().getAdvancement(id(prefix+IDS[kind]));
            if (advancement == null) throw new AssertionError("Missing discovery: "+prefix+IDS[kind]);
            for (String criterion : advancement.getCriteria().keySet()) player.getAdvancements().revoke(advancement,criterion);
        }
    }
    private static boolean done(ServerPlayer player,int kind) {
        var advancement = player.server.getAdvancements().getAdvancement(id("book/"+IDS[kind]));
        if (advancement == null) throw new AssertionError("Missing chapter: "+IDS[kind]);
        return player.getAdvancements().getOrStartProgress(advancement).isDone();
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
    private static final class PlayerFixture implements AutoCloseable {
        private final ServerPlayer player;
        private final EmbeddedChannel channel;
        private PlayerFixture(GameTestHelper h) {
            var uuid = UUID.randomUUID();
            player = new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(uuid,"species-"+uuid.toString().substring(0,8)));
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(new ChannelInitializer<Channel>() {
                @Override protected void initChannel(Channel ch) { ch.pipeline().addLast("packet_handler",connection); }
            });
            try {
                NetworkHooks.registerServerLoginChannel(connection,new ClientIntentionPacket("gametest",0,ConnectionProtocol.LOGIN));
                connection.setProtocol(ConnectionProtocol.PLAY); player.server.getPlayerList().placeNewPlayer(connection,player);
            } catch (RuntimeException | Error failure) {
                try { if (player.server.getPlayerList().getPlayer(uuid) == player) player.server.getPlayerList().remove(player); }
                finally { channel.finishAndReleaseAll(); }
                throw failure;
            }
        }
        @Override public void close() {
            try { player.server.getPlayerList().remove(player); } finally { channel.finishAndReleaseAll(); }
        }
    }
}
