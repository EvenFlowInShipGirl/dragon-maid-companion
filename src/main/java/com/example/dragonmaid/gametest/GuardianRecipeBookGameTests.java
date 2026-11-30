package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.mojang.authlib.GameProfile;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementRewards;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.network.NetworkHooks;

/** Real inventory listeners and saved players exercise the book's data-driven gates. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class GuardianRecipeBookGameTests {
    private static final ResourceLocation RECIPE = id("guardian_tag");
    private static final ResourceLocation GUIDE_RECIPE = id("dragon_maid_guide");
    private static final ResourceLocation GUIDE = id("book/dragon_maid_guide");
    private static final ResourceLocation BLADE = id("book/kaishaku_blade");
    private static final ResourceLocation GUARDIAN = id("book/guardian_tag");
    private static final List<ResourceLocation> BOOK_GATES = List.of(GUIDE, BLADE, GUARDIAN);
    private static final TagKey<Item> SCALES = TagKey.create(Registries.ITEM,
            new ResourceLocation("iceandfire", "scales/dragon"));

    @GameTest(template = "empty", batch = "guardian_recipe_book")
    public static void guideRecipeAcceptsBookAndManuscriptInAnySlots(GameTestHelper h) {
        var recipe = (CraftingRecipe) h.getLevel().getRecipeManager().byKey(GUIDE_RECIPE).orElseThrow();
        h.assertTrue(recipe instanceof ShapelessRecipe, "Guide recipe must be shapeless");
        for (int width : new int[]{2, 3}) {
            for (int first = 0; first < width * width; first++) {
                for (int second = 0; second < width * width; second++) {
                    if (first == second) continue;
                    var grid = grid(width, width);
                    grid.setItem(first, new ItemStack(Items.BOOK));
                    grid.setItem(second, new ItemStack(IafItemRegistry.MANUSCRIPT.get()));
                    h.assertTrue(recipe.matches(grid, h.getLevel()), "Guide recipe rejected two valid slots");
                    var output = recipe.assemble(grid, h.getLevel().registryAccess());
                    h.assertTrue(output.is(ModItems.DRAGON_MAID_GUIDE.get()) && output.getCount() == 1,
                            "Guide recipe output is incorrect");
                    grid.setItem(second, new ItemStack(Items.FEATHER));
                    h.assertTrue(!recipe.matches(grid, h.getLevel()), "Feather must not substitute for manuscript");
                    grid.setItem(second, new ItemStack(IafItemRegistry.MANUSCRIPT.get()));
                    int extra = 0;
                    while (extra == first || extra == second) extra++;
                    grid.setItem(extra, new ItemStack(Items.DIRT));
                    h.assertTrue(!recipe.matches(grid, h.getLevel()), "Guide recipe must reject extra items");
                }
            }
        }
        try (var f = new PlayerFixture(h, UUID.randomUUID())) {
            var menu = new CraftingMenu(1, f.player.getInventory(),
                    ContainerLevelAccess.create(h.getLevel(), h.absolutePos(BlockPos.ZERO)));
            menu.getSlot(1).set(new ItemStack(Items.BOOK, 3));
            menu.getSlot(9).set(new ItemStack(IafItemRegistry.MANUSCRIPT.get(), 3));
            var output = menu.getSlot(0).remove(1);
            h.assertTrue(output.is(ModItems.DRAGON_MAID_GUIDE.get()) && output.getCount() == 1,
                    "Real crafting menu did not output one guide");
            menu.getSlot(0).onTake(f.player, output);
            h.assertTrue(menu.getSlot(1).getItem().getCount() == 2 && menu.getSlot(9).getItem().getCount() == 2,
                    "Real crafting menu did not consume one of each ingredient");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_recipe_book")
    public static void guideRecipeDiscoveryUsesEitherIngredient(GameTestHelper h) {
        var recipe = (CraftingRecipe) h.getLevel().getRecipeManager().byKey(GUIDE_RECIPE).orElseThrow();
        var discovery = gate(h, id("recipes/dragon_maid_guide"));
        try (var f = new PlayerFixture(h, UUID.randomUUID())) {
            for (var material : List.of(Items.BOOK, IafItemRegistry.MANUSCRIPT.get())) {
                f.player.getInventory().clearContent();
                f.player.inventoryMenu.broadcastChanges();
                f.player.resetRecipes(List.of(recipe));
                for (var criterion : discovery.getCriteria().keySet()) f.player.getAdvancements().revoke(discovery, criterion);
                receive(f.player, material);
                h.assertTrue(f.player.getRecipeBook().contains(GUIDE_RECIPE) && done(f.player, discovery.getId()),
                        "Guide recipe was not discovered from " + material);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_recipe_book")
    public static void guardianRecipeAcceptsEveryScaleInEveryColumn(GameTestHelper h) {
        var recipe = recipe(h);
        h.assertTrue(recipe instanceof ShapedRecipe && ((ShapedRecipe) recipe).getWidth() == 1
                        && ((ShapedRecipe) recipe).getHeight() == 3,
                "Guardian recipe did not load as a one-column, three-row shaped recipe");
        var scales = scales();
        h.assertTrue(scales.size() == 12, "Expected all twelve original dragon scale colors");
        int accepted = 0;
        for (var scale : scales) {
            for (int column = 0; column < 3; column++) {
                var grid = grid(3, 3);
                grid.setItem(column, new ItemStack(IafItemRegistry.DRAGON_BONE.get()));
                grid.setItem(column + 3, new ItemStack(Items.NAME_TAG));
                grid.setItem(column + 6, new ItemStack(scale));
                var found = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, h.getLevel());
                h.assertTrue(found.isPresent() && found.get().getId().equals(RECIPE),
                        "Guardian recipe missing for scale " + scale + " column " + column);
                var output = found.orElseThrow().assemble(grid, h.getLevel().registryAccess());
                h.assertTrue(output.is(ModItems.GUARDIAN_TAG.get()) && output.getCount() == 1,
                        "Guardian recipe has wrong output");
                accepted++;
            }
        }
        h.assertTrue(accepted == 36, "Guardian recipe placement coverage changed");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_recipe_book")
    public static void guardianRecipeRejectsReversedHorizontalMissingAndExtraItems(GameTestHelper h) {
        var recipe = recipe(h);
        var scale = scales().get(0);
        var ingredients = List.of(IafItemRegistry.DRAGON_BONE.get(), Items.NAME_TAG, scale);
        for (int column = 0; column < 3; column++) {
            var reversed = grid(3, 3);
            for (int row = 0; row < 3; row++) reversed.setItem(column + row * 3, new ItemStack(ingredients.get(2 - row)));
            h.assertTrue(!recipe.matches(reversed, h.getLevel()), "Guardian recipe accepted reversed order");
            var horizontal = grid(3, 3);
            for (int x = 0; x < 3; x++) horizontal.setItem(column * 3 + x, new ItemStack(ingredients.get(x)));
            h.assertTrue(!recipe.matches(horizontal, h.getLevel()), "Guardian recipe accepted a horizontal row");
            for (int missing = 0; missing < 3; missing++) {
                var grid = grid(3, 3);
                for (int row = 0; row < 3; row++) if (row != missing)
                    grid.setItem(column + row * 3, new ItemStack(ingredients.get(row)));
                h.assertTrue(!recipe.matches(grid, h.getLevel()), "Guardian recipe accepted missing row " + missing);
            }
            var extra = grid(3, 3);
            for (int row = 0; row < 3; row++) extra.setItem(column + row * 3, new ItemStack(ingredients.get(row)));
            extra.setItem((column + 1) % 3, new ItemStack(Items.DIRT));
            h.assertTrue(!recipe.matches(extra, h.getLevel()), "Guardian recipe accepted an extra item");
        }
        var small = grid(2, 2);
        for (int i = 0; i < 3; i++) small.setItem(i, new ItemStack(ingredients.get(i)));
        h.assertTrue(!recipe.matches(small, h.getLevel()) && !recipe.canCraftInDimensions(2, 2),
                "Guardian recipe incorrectly fits the player crafting grid");
        var wrong = grid(3, 3);
        wrong.setItem(0, new ItemStack(Items.BONE));
        wrong.setItem(3, new ItemStack(Items.NAME_TAG));
        wrong.setItem(6, new ItemStack(scale));
        h.assertTrue(!recipe.matches(wrong, h.getLevel()), "Ordinary bone substituted for dragon bone");
        wrong.setItem(0, new ItemStack(IafItemRegistry.DRAGON_BONE.get()));
        wrong.setItem(6, new ItemStack(Items.SCUTE));
        h.assertTrue(!recipe.matches(wrong, h.getLevel()), "Scute substituted for dragon scales");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_recipe_book")
    public static void actualCraftingConsumesExactlyOneOfEachIngredient(GameTestHelper h) {
        try (var f = new PlayerFixture(h, UUID.randomUUID())) {
            var menu = new CraftingMenu(1, f.player.getInventory(),
                    ContainerLevelAccess.create(h.getLevel(), h.absolutePos(BlockPos.ZERO)));
            int[] slots = {3, 6, 9};
            var ingredients = List.of(IafItemRegistry.DRAGON_BONE.get(), Items.NAME_TAG, scales().get(0));
            for (int i = 0; i < 3; i++) menu.getSlot(slots[i]).set(new ItemStack(ingredients.get(i), 3));
            var output = menu.getSlot(0).remove(1);
            h.assertTrue(output.is(ModItems.GUARDIAN_TAG.get()) && output.getCount() == 1,
                    "Real crafting menu did not output exactly one guardian tag");
            menu.getSlot(0).onTake(f.player, output);
            for (int i = 0; i < 3; i++) h.assertTrue(menu.getSlot(slots[i]).getItem().is(ingredients.get(i))
                            && menu.getSlot(slots[i]).getItem().getCount() == 2,
                    "Real crafting menu did not consume exactly one ingredient at slot " + slots[i]);
            h.assertTrue(output.getMaxStackSize() == 1, "Guardian output lost its accessory stack limit");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_recipe_book")
    public static void eachMaterialAloneUnlocksOnlyTheMatchingBookChapters(GameTestHelper h) {
        try (var f = new PlayerFixture(h, UUID.randomUUID())) {
            for (Item material : List.of(Items.BOOK, IafItemRegistry.MANUSCRIPT.get())) {
                reset(f.player);
                receive(f.player, material);
                assertGates(h, f.player, true, false, false, material.toString());
            }
            reset(f.player);
            receive(f.player, IafItemRegistry.DRAGON_BONE.get());
            assertGates(h, f.player, false, true, true, "dragon bone alone");
            reset(f.player);
            // The native listener also observes the offhand, not just the selected hotbar item.
            f.player.getInventory().setItem(40, new ItemStack(Items.NAME_TAG));
            f.player.inventoryMenu.broadcastChanges();
            assertGates(h, f.player, false, false, true, "offhand name tag alone");
            var scales = scales();
            h.assertTrue(scales.size() == 12, "Expected twelve scale unlock alternatives");
            for (var scale : scales) {
                reset(f.player);
                receive(f.player, scale);
                assertGates(h, f.player, false, true, true, scale.toString());
            }
            f.player.getInventory().clearContent();
            f.player.inventoryMenu.broadcastChanges();
            assertGates(h, f.player, false, true, true, "materials removed after unlocking");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_recipe_book")
    public static void finishedItemsAndRecipeKnowledgeDoNotBypassMaterialDiscovery(GameTestHelper h) {
        try (var f = new PlayerFixture(h, UUID.randomUUID())) {
            assertGates(h, f.player, false, false, false, "first-login gift without ingredients");
            for (var item : List.of(Items.STONE, Items.FEATHER, ModItems.DRAGON_MAID_GUIDE.get(), ModItems.KAISHAKU_BLADE.get(),
                    ModItems.GUARDIAN_TAG.get(), ModItems.TRINITY_DRAGON_GEM.get())) {
                reset(f.player);
                receive(f.player, item);
                assertGates(h, f.player, false, false, false, "unrelated/finished item " + item);
            }
            reset(f.player);
            f.player.awardRecipesByKey(new ResourceLocation[]{id("dragon_maid_guide"), id("kaishaku_blade"), RECIPE});
            assertGates(h, f.player, false, false, false, "recipe knowledge without materials");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_recipe_book")
    public static void existingSavedInventoryUnlocksThroughTheNormalLoginListener(GameTestHelper h) {
        var uuid = UUID.randomUUID();
        try (var f = new PlayerFixture(h, uuid)) {
            reset(f.player);
            // Save an inventory that predates the book gates: do not broadcast its slot changes.
            f.player.getInventory().setItem(0, new ItemStack(IafItemRegistry.MANUSCRIPT.get()));
            f.player.getInventory().setItem(1, new ItemStack(IafItemRegistry.DRAGON_BONE.get()));
            assertGates(h, f.player, false, false, false, "before save/initInventoryMenu");
        }
        try (var f = new PlayerFixture(h, uuid)) {
            h.assertTrue(f.player.getInventory().countItem(IafItemRegistry.MANUSCRIPT.get()) == 1
                            && f.player.getInventory().countItem(IafItemRegistry.DRAGON_BONE.get()) == 1,
                    "Relog did not restore the actual saved inventory");
            assertGates(h, f.player, true, true, true, "native inventory initialization after loading");
            f.player.getInventory().clearContent();
            f.player.inventoryMenu.broadcastChanges();
        }
        try (var f = new PlayerFixture(h, uuid)) {
            h.assertTrue(f.player.getInventory().isEmpty(), "Relog did not retain the empty inventory");
            assertGates(h, f.player, true, true, true, "earned progress saved and loaded without materials");
        }
        var legacyUuid = UUID.randomUUID();
        try (var f = new PlayerFixture(h, legacyUuid)) {
            reset(f.player);
            receive(f.player, Items.FEATHER);
            assertGates(h, f.player, false, false, false, "new feather does not unlock guide");
            // Model a legacy save with only the old criterion complete, without any new ingredient.
            f.player.getInventory().clearContent();
            f.player.inventoryMenu.broadcastChanges();
            h.assertTrue(f.player.getAdvancements().award(gate(h, GUIDE), "has_feather"),
                    "Legacy criterion did not exist");
            assertGates(h, f.player, true, false, false, "legacy saved feather progress");
        }
        try (var f = new PlayerFixture(h, legacyUuid)) {
            h.assertTrue(f.player.getInventory().isEmpty(), "Legacy scenario unexpectedly contains materials");
            assertGates(h, f.player, true, false, false, "legacy progress survives save and reload");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_recipe_book")
    public static void silentBookGatesSynchronizeWithoutAddingVisibleAdvancements(GameTestHelper h) {
        var manager = h.getLevel().getServer().getAdvancements();
        for (var id : BOOK_GATES) {
            var gate = gate(h, id);
            h.assertTrue(gate.getDisplay() == null && gate.getParent() == null && gate.getRewards() == AdvancementRewards.EMPTY,
                    "Book gate acquired visible advancement metadata, a parent or a reward " + id);
            for (var entry : gate.getCriteria().entrySet()) {
                var expected = id.equals(GUIDE) && entry.getKey().equals("has_feather") ? "impossible" : "inventory_changed";
                var trigger = entry.getValue().getTrigger();
                h.assertTrue(trigger != null && trigger.getCriterion().equals(new ResourceLocation("minecraft", expected)),
                        "Unexpected book gate trigger " + id + "/" + entry.getKey());
            }
        }
        long visible = manager.getAllAdvancements().stream()
                .filter(a -> a.getId().getNamespace().equals(DragonMaid.MODID) && a.getDisplay() != null).count();
        h.assertTrue(visible == 4, "Book discovery added or removed visible mod milestones");
        try (var f = new PlayerFixture(h, UUID.randomUUID())) {
            reset(f.player);
            receive(f.player, IafItemRegistry.MANUSCRIPT.get());
            receive(f.player, IafItemRegistry.DRAGON_BONE.get());
            f.player.getAdvancements().flushDirty(f.player);
            f.channel.runPendingTasks();
            for (var id : BOOK_GATES) {
                boolean sentDefinition = false;
                boolean sentCompleted = false;
                for (Object packet : f.channel.outboundMessages()) {
                    if (packet instanceof ClientboundUpdateAdvancementsPacket updates) {
                        sentDefinition |= updates.getAdded().containsKey(id);
                        var progress = updates.getProgress().get(id);
                        sentCompleted |= progress != null && progress.isDone();
                    }
                }
                h.assertTrue(sentDefinition && sentCompleted,
                        "Completed hidden book gate was not synchronized to the client " + id);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_recipe_book")
    public static void guardianRecipeDiscoveryWorksFromEachIngredient(GameTestHelper h) {
        var discovery = gate(h, id("recipes/misc/guardian_tag"));
        h.assertTrue(discovery.getDisplay() == null && discovery.getRewards().getRecipes().length == 1
                        && discovery.getRewards().getRecipes()[0].equals(RECIPE),
                "Guardian recipe discovery did not load a silent recipe reward");
        var materials = new ArrayList<Item>(scales());
        materials.add(IafItemRegistry.DRAGON_BONE.get());
        materials.add(Items.NAME_TAG);
        try (var f = new PlayerFixture(h, UUID.randomUUID())) {
            for (var material : materials) {
                f.player.getInventory().clearContent();
                f.player.inventoryMenu.broadcastChanges();
                f.player.resetRecipes(List.of(recipe(h)));
                for (var criterion : discovery.getCriteria().keySet()) f.player.getAdvancements().revoke(discovery, criterion);
                receive(f.player, material);
                h.assertTrue(f.player.getRecipeBook().contains(RECIPE) && done(f.player, discovery.getId()),
                        "Guardian recipe was not discovered from " + material);
            }
        }
        h.succeed();
    }

    private static void receive(ServerPlayer player, Item item) {
        player.getInventory().setItem(0, new ItemStack(item));
        player.inventoryMenu.broadcastChanges();
    }

    private static void reset(ServerPlayer player) {
        player.getInventory().clearContent();
        player.inventoryMenu.broadcastChanges();
        for (var id : BOOK_GATES) {
            var advancement = player.server.getAdvancements().getAdvancement(id);
            if (advancement == null) throw new AssertionError("Missing book gate " + id);
            for (var criterion : advancement.getCriteria().keySet()) player.getAdvancements().revoke(advancement, criterion);
        }
    }

    private static boolean done(ServerPlayer player, ResourceLocation id) {
        var advancement = player.server.getAdvancements().getAdvancement(id);
        if (advancement == null) throw new AssertionError("Missing advancement " + id);
        return player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static void assertGates(GameTestHelper h, ServerPlayer player, boolean guide, boolean blade,
                                    boolean guardian, String context) {
        h.assertTrue(done(player, GUIDE) == guide && done(player, BLADE) == blade && done(player, GUARDIAN) == guardian,
                "Incorrect book locks: " + context + " expected=" + guide + "/" + blade + "/" + guardian);
    }

    private static Advancement gate(GameTestHelper h, ResourceLocation id) {
        var gate = h.getLevel().getServer().getAdvancements().getAdvancement(id);
        h.assertTrue(gate != null, "Advancement did not load " + id);
        return gate;
    }

    private static CraftingRecipe recipe(GameTestHelper h) {
        return (CraftingRecipe) h.getLevel().getRecipeManager().byKey(RECIPE).orElseThrow();
    }

    private static List<Item> scales() {
        var result = new ArrayList<Item>();
        for (var holder : BuiltInRegistries.ITEM.getTagOrEmpty(SCALES)) result.add(holder.value());
        return result;
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(DragonMaid.MODID, path);
    }

    private static TransientCraftingContainer grid(int width, int height) {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        }, width, height);
    }

    /** The real login path initializes the inventory listener; FakePlayer cannot earn advancements. */
    private static final class PlayerFixture implements AutoCloseable {
        private final ServerPlayer player;
        private final EmbeddedChannel channel;

        private PlayerFixture(GameTestHelper h, UUID uuid) {
            player = new ServerPlayer(h.getLevel().getServer(), h.getLevel(),
                    new GameProfile(uuid, "book-" + uuid.toString().substring(0, 8)));
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(new ChannelInitializer<Channel>() {
                @Override protected void initChannel(Channel ch) {
                    ch.pipeline().addLast("packet_handler", connection);
                }
            });
            try {
                h.assertTrue(connection.channel() == channel && connection.isConnected(),
                        "Book test connection did not activate");
                NetworkHooks.registerServerLoginChannel(connection,
                        new ClientIntentionPacket("gametest", 0, ConnectionProtocol.LOGIN));
                connection.setProtocol(ConnectionProtocol.PLAY);
                player.server.getPlayerList().placeNewPlayer(connection, player);
            } catch (RuntimeException | Error failure) {
                try {
                    if (player.server.getPlayerList().getPlayer(uuid) == player)
                        player.server.getPlayerList().remove(player);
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
