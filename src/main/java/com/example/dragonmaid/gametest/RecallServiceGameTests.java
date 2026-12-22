package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.menu.RecallMenu;
import com.example.dragonmaid.mixin.RecallServerLevelAccessor;
import com.example.dragonmaid.network.RecallRequestMessage;
import com.example.dragonmaid.network.RecallRosterMessage;
import com.example.dragonmaid.petrification.DragonPetrification;
import com.example.dragonmaid.recall.RecallCosts;
import com.example.dragonmaid.recall.RecallHorn;
import com.example.dragonmaid.recall.RecallLedger;
import com.example.dragonmaid.recall.RecallPersistence;
import com.example.dragonmaid.recall.RecallQuote;
import com.example.dragonmaid.recall.RecallService;
import com.example.dragonmaid.recall.RecallTracking;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityStoneStatue;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.Ticket;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;

/** Real server entities, recipes and transactions; isolated runner lives in devtools/recall-altar-qa. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class RecallServiceGameTests {
    private static final ResourceLocation ALTAR = new ResourceLocation(DragonMaid.MODID, "dragon_recall_altar");
    private static final AtomicInteger ARENA = new AtomicInteger();
    private static final TicketType<UUID> FIXTURE_TICKET = TicketType.create("dragonmaid_recall_qa", Comparator.<UUID>naturalOrder());

    @GameTest(template = "empty")
    public static void pricesRespectEveryBoundaryAndRawExperience(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos origin = new BlockPos(0, 100, 0);
        int[][] cases = {{0, 0}, {128, 0}, {129, 20}, {1024, 20},
                {1025, 50}, {4096, 50}, {4097, 100}};
        for (int[] value : cases) {
            h.assertTrue(RecallCosts.quote(level, origin, level.dimension(), origin.offset(value[0], 0, 0)) == value[1],
                    "Incorrect quote at " + value[0] + " blocks");
        }
        h.assertTrue(RecallCosts.quote(level, origin, Level.NETHER, origin) == 150,
                "Cross-dimension travel did not cost 150 raw experience points");
        h.assertTrue(RecallCosts.quote(level, origin, level.dimension(), origin.offset(0, 129, 0)) == 20,
                "Vertical separation was ignored");
        try (Fixture f = new Fixture(h)) {
            for (int points : new int[]{0, 1, 20, 352, 353, 1507, 2000}) {
                f.xp(points);
                h.assertTrue(RecallCosts.availablePoints(f.owner) == points, "XP balance mismatch at " + points);
            }
            // Vanilla's totalExperience can be historical. Only the usable balance matters.
            f.owner.experienceLevel = 0;
            f.owner.experienceProgress = 0;
            f.owner.totalExperience = 9999;
            h.assertTrue(RecallCosts.availablePoints(f.owner) == 0, "Spent XP was counted as available currency");
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void distanceSharesPriceSourceAndPreservesLocationUncertainty(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
        try (f) {
            EntityDragonBase dragon = f.dragon(true, false, 32);
            UUID id = dragon.getUUID();
            var current = RecallService.quoteDetails(f.owner, f.altar, id);
            h.assertTrue(current.blocks() == 32 && current.cost() == 0 && !current.lastKnown(),
                    "Loaded dragon distance was not live or disagreed with its price: " + current);
            // Move within the already loaded chunk: the displayed value must follow the live dragon.
            dragon.setPos(Vec3.atBottomCenterOf(f.altar.offset(32, 1, 0)));
            var moved = RecallService.quoteDetails(f.owner, f.altar, id);
            h.assertTrue(moved.blocks() == 33 && moved.cost() == 0 && !moved.lastKnown(),
                    "Loaded vertical movement did not update 3D distance: " + moved);
            BlockPos diagonal = f.altar.offset(128, 1, 0);
            var boundary = RecallQuote.at(RecallCosts.quote(f.level, f.altar, f.level.dimension(), diagonal),
                    f.altar, f.level.dimension(), f.level.dimension(), diagonal, false);
            h.assertTrue(boundary.blocks() == 129 && boundary.cost() == 20,
                    "The displayed distance disagreed with the paid 3D threshold: " + boundary);
            f.owner.setGameMode(GameType.CREATIVE);
            var creative = RecallService.quoteDetails(f.owner, f.altar, id);
            h.assertTrue(creative.blocks() == 33 && creative.cost() == 0 && !creative.lastKnown(),
                    "Creative free recall lost its distance: " + creative);
            f.owner.setGameMode(GameType.SURVIVAL);
            f.owner.setPos(Vec3.atBottomCenterOf(f.altar.offset(32, 1, 0)));
            ItemStack horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get());
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
            h.assertTrue(RecallHorn.capture(horn, f.owner, dragon, InteractionHand.MAIN_HAND) == InteractionResult.SUCCESS,
                    "Horn fixture capture failed");
            var recorded = RecallService.quoteDetails(f.owner, f.altar, id);
            h.assertTrue(recorded.blocks() == 33 && recorded.cost() == 0 && recorded.lastKnown(),
                    "Stored dragon was not marked last known: " + recorded);
            var cross = RecallQuote.at(150, f.altar, f.level.dimension(), Level.NETHER, f.altar, false);
            var crossRecorded = RecallQuote.at(150, f.altar, f.level.dimension(), Level.NETHER, f.altar, true);
            var unknown = RecallQuote.at(-1, f.altar, f.level.dimension(), null, f.altar, true);
            h.assertTrue(cross.blocks() == RecallQuote.CROSS_DIMENSION && !cross.lastKnown()
                            && crossRecorded.blocks() == RecallQuote.CROSS_DIMENSION && crossRecorded.lastKnown()
                            && unknown.blocks() == RecallQuote.UNKNOWN,
                    "Cross-dimension or unknown location was misrepresented");
            var entry = f.ledger().entry(id);
            var rows = List.of(RecallRosterMessage.Row.from(entry, current), RecallRosterMessage.Row.from(entry, recorded),
                    RecallRosterMessage.Row.from(entry, cross), RecallRosterMessage.Row.from(entry, crossRecorded),
                    RecallRosterMessage.Row.from(entry, unknown));
            var original = new RecallRosterMessage(22, 0, 1, rows, Component.empty(), false);
            FriendlyByteBuf bytes = new FriendlyByteBuf(Unpooled.buffer());
            try {
                RecallRosterMessage.encode(original, bytes);
                h.assertTrue(original.equals(RecallRosterMessage.decode(bytes)) && !bytes.isReadable(),
                        "Distance/last-known data did not survive the roster packet");
            } finally { bytes.release(); }
        }
        h.succeed();
        });
    }

    // Keep the invalidation cases separate from the mass of simultaneous chunk leases.
    @GameTest(template = "empty", batch = "recall_access", timeoutTicks = 200)
    public static void rejectsOtherOwnersInactiveAltarsAndStalePrices(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
        try (f) {
            EntityDragonBase dragon = f.dragon(false, false, 32);
            f.xp(100);
            dragon.setOwnerUUID(UUID.randomUUID());
            RecallTracking.observe(dragon);
            h.assertTrue(RecallService.quote(f.owner, f.altar, dragon.getUUID()) == -1, "Other owner's identity was quoted");
            failed(h, RecallService.request(f.owner, f.altar, dragon.getUUID(), 0), "not_owned");
            h.assertTrue(RecallService.query(f.owner, 0, 64).isEmpty(), "Other owner's dragon leaked into roster");
            dragon.setOwnerUUID(f.owner.getUUID());
            RecallTracking.observe(dragon);
            f.level.setBlockAndUpdate(f.altar, Blocks.AIR.defaultBlockState());
            failed(h, RecallService.request(f.owner, f.altar, dragon.getUUID(), 0), "inactive");
            f.level.setBlockAndUpdate(f.altar, DragonMaid.DRAGON_RECALL_ALTAR.get().defaultBlockState());
            f.owner.setPos(Vec3.atCenterOf(f.altar.offset(10, 0, 0)));
            failed(h, RecallService.request(f.owner, f.altar, dragon.getUUID(), 0), "too_far");
            f.owner.setPos(Vec3.atCenterOf(f.altar.offset(-2, 0, 0)));
            failed(h, RecallService.request(f.owner, f.altar, dragon.getUUID(), 20), "price_changed");
            h.assertTrue(RecallCosts.availablePoints(f.owner) == 100 && !dragon.isRemoved(),
                    "Rejected requests charged XP or removed the original dragon");
        }
        h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void insufficientExperienceLeavesDragonAndLedgerUntouched(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
        try (f) {
            EntityDragonBase dragon = f.dragon(true, false, 200);
            f.xp(19);
            Vec3 before = dragon.position();
            long generation = f.ledger().entry(dragon.getUUID()).generation();
            h.assertTrue(RecallService.quote(f.owner, f.altar, dragon.getUUID()) == 20, "Expected a paid nearby recall");
            failed(h, RecallService.request(f.owner, f.altar, dragon.getUUID(), 20), "insufficient_xp");
            h.assertTrue(RecallCosts.availablePoints(f.owner) == 19 && dragon.position().equals(before)
                            && f.ledger().entry(dragon.getUUID()).generation() == generation
                            && f.ledger().pending(dragon.getUUID()) == null,
                    "Insufficient XP changed the authoritative dragon or balance");
        }
        h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void worldRecallKeepsBothFormsHealthAndBelongings(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
        try (f) {
            for (boolean human : new boolean[]{false, true}) {
                for (boolean injured : new boolean[]{false, true}) {
                    EntityDragonBase dragon = f.dragon(human, injured, 32);
                    UUID uuid = dragon.getUUID();
                    float health = dragon.getHealth();
                    int age = dragon.getAgeInTicks();
                    success(h, RecallService.request(f.owner, f.altar, uuid, 0));
                    Entity found = f.level.getEntity(uuid);
                    h.assertTrue(found == dragon, "Loaded WORLD recall replaced the live entity");
                    unchanged(h, dragon, f.owner.getUUID(), human, injured, health, age);
                    h.assertTrue(dragon.distanceToSqr(Vec3.atCenterOf(f.altar)) < 25 * 25 && dragon.getHunger() == 50,
                            "Dragon did not arrive near the altar with hunger 50");
                    h.assertTrue(!dragon.isNoGravity() && dragon.getDeltaMovement().equals(Vec3.ZERO),
                            "Flight/void momentum or disabled gravity survived recall");
                    h.assertTrue(f.ledger().entry(uuid).state() == RecallLedger.State.WORLD
                                    && f.ledger().pending(uuid) == null, "WORLD transaction was not completed");
                    dragon.discard();
                }
            }
        }
        h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void paidRecallDeductsPointsOnceAfterArrival(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
        try (f) {
            EntityDragonBase dragon = f.dragon(true, false, 200);
            f.xp(100);
            success(h, RecallService.request(f.owner, f.altar, dragon.getUUID(), 20));
            h.assertTrue(RecallCosts.availablePoints(f.owner) == 80, "Paid recall did not deduct exactly 20 XP");
            h.assertTrue(RecallService.quote(f.owner, f.altar, dragon.getUUID()) == 0, "Arrival did not update distance quote");
            failed(h, RecallService.request(f.owner, f.altar, dragon.getUUID(), 20), "price_changed");
            h.assertTrue(RecallCosts.availablePoints(f.owner) == 80, "Retry charged the stale paid quote a second time");
        }
        h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void unsafeLandingKeepsExperienceAndOriginalState(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
        try (f) {
            EntityDragonBase dragon = f.dragon(false, true, 200);
            f.xp(100);
            Vec3 original = dragon.position();
            int hunger = dragon.getHunger();
            long generation = f.ledger().entry(dragon.getUUID()).generation();
            f.floor(false);
            failed(h, RecallService.request(f.owner, f.altar, dragon.getUUID(), 20), "no_space");
            h.assertTrue(dragon.position().equals(original) && dragon.getHunger() == hunger && HumanoidLife.isInjured(dragon),
                    "Failed landing moved or healed the dragon");
            h.assertTrue(RecallCosts.availablePoints(f.owner) == 100
                            && f.ledger().entry(dragon.getUUID()).generation() == generation
                            && !f.ledger().isReserved(dragon.getUUID()), "Failed landing consumed XP or retained a lock");
        }
        h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void trashedHornsRecallThroughRealPlayerInteraction(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
        try (f) {
            for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE))
                for (boolean human : new boolean[]{false, true})
                    for (Item hornItem : List.of(IafItemRegistry.DRAGON_HORN.get(), ModItems.REINFORCED_DRAGON_HORN.get())) {
                        f.owner.setGameMode(mode);
                        EntityDragonBase dragon = f.dragon(human, false, 32);
                        UUID id = dragon.getUUID();
                        float health = dragon.getHealth();
                        int age = dragon.getAgeInTicks();
                        String label = mode + "/human=" + human + "/" + ForgeRegistries.ITEMS.getKey(hornItem);
                        ItemStack taskBook = net.minecraft.world.item.EnchantedBookItem.createForEnchantment(
                                new net.minecraft.world.item.enchantment.EnchantmentInstance(
                                        net.minecraft.world.item.enchantment.Enchantments.MENDING, 1));
                        h.assertTrue(com.example.dragonmaid.learning.KnowledgeUpgrades.learnBooks(dragon, taskBook,
                                ItemStack.EMPTY, ItemStack.EMPTY) && taskBook.isEmpty(), "Task-book prepayment failed");
                        ItemStack horn = new ItemStack(hornItem);
                        f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
                        h.assertTrue(f.owner.interactOn(dragon, InteractionHand.MAIN_HAND).consumesAction(),
                                "Real player horn interaction failed: " + label);
                        RecallLedger.Entry stored = f.ledger().entry(id);
                        h.assertTrue(dragon.isRemoved() && stored != null && stored.state() == RecallLedger.State.HORN
                                        && !stored.snapshot().isEmpty(), "Capture left a WORLD/empty entry: " + label);
                        RecallLedger persisted = RecallLedger.load(f.ledger().save(new CompoundTag()));
                        h.assertTrue(persisted.entry(id).snapshot().equals(stored.snapshot())
                                        && persisted.owned(f.owner.getUUID()).stream().anyMatch(e -> e.dragon().equals(id)),
                                "Stored horn snapshot/name was not persistent: " + label);
                        ItemStack stale = f.owner.getMainHandItem().copy();
                        f.owner.getMainHandItem().setCount(0); // Delete the payload, as a container trash slot does.
                        f.owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        success(h, RecallService.request(f.owner, f.altar, id, 0));
                        EntityDragonBase restored = (EntityDragonBase) f.level.getEntity(id);
                        f.entities.add(restored);
                        unchanged(h, restored, f.owner.getUUID(), human, false, health, age);
                        h.assertTrue(com.example.dragonmaid.learning.KnowledgeUpgrades.progress(restored).regular() == 1,
                                "Horn/altar recall lost the already paid task book: " + label);
                        h.assertTrue(restored.getHunger() == 50 && restored.getCommand() == 1,
                                "Recalled trash payload did not settle: " + label);
                        f.owner.setItemInHand(InteractionHand.MAIN_HAND, stale);
                        var use = new UseOnContext(f.owner, InteractionHand.MAIN_HAND,
                                new BlockHitResult(Vec3.atCenterOf(f.altar), Direction.UP, f.altar, false));
                        h.assertTrue(stale.useOn(use) == InteractionResult.FAIL && f.level.getEntity(id) == restored,
                                "Old horn duplicated the recalled dragon: " + label);
                        f.owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        restored.discard();
                    }
            h.succeed();
        }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void lostHornAndVoidEscrowRecallWithoutRevivingOldCopies(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
        try (f) {
            EntityDragonBase dragon = f.dragon(true, false, 32);
            UUID uuid = dragon.getUUID();
            float health = dragon.getHealth();
            int age = dragon.getAgeInTicks();
            ItemStack horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get());
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
            h.assertTrue(RecallHorn.capture(horn, f.owner, dragon, InteractionHand.MAIN_HAND) == InteractionResult.SUCCESS,
                    "Fixture horn capture failed");
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); // The actual horn is no longer carried.
            success(h, RecallService.request(f.owner, f.altar, uuid, 0));
            EntityDragonBase restored = (EntityDragonBase) f.level.getEntity(uuid);
            f.entities.add(restored);
            unchanged(h, restored, f.owner.getUUID(), true, false, health, age);
            h.assertTrue(restored.getHunger() == 50, "Horn recall did not normalize hunger");
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
            var use = new UseOnContext(f.owner, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(f.altar), Direction.UP, f.altar, false));
            h.assertTrue(RecallHorn.release(use) == InteractionResult.FAIL && f.level.getEntity(uuid) == restored,
                    "Old horn created a second dragon after altar recall");
            restored.discard();
            EntityDragonBase falling = f.dragon(false, true, 32);
            UUID voidId = falling.getUUID();
            int voidAge = falling.getAgeInTicks();
            h.assertTrue(RecallTracking.rescueVoid(falling), "Void escrow fixture failed");
            success(h, RecallService.request(f.owner, f.altar, voidId, 0));
            EntityDragonBase rescued = (EntityDragonBase) f.level.getEntity(voidId);
            f.entities.add(rescued);
            unchanged(h, rescued, f.owner.getUUID(), false, true, 7, voidAge);
            h.assertTrue(rescued.getHunger() == 50 && !rescued.isNoGravity(), "Void recall did not settle the rescued dragon");
        }
        h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void petrifiedRecallKeepsTheStatueAndItsDragonData(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
        try (f) {
            EntityDragonBase dragon = f.dragon(true, true, 32);
            UUID dragonId = dragon.getUUID();
            EntityStoneStatue statue = DragonPetrification.buildStatue(dragon);
            f.entities.add(statue);
            statue.moveTo(dragon.getX(), dragon.getY(), dragon.getZ(), 0, 0);
            h.assertTrue(DragonPetrification.addStatue(f.level, statue), "Petrification fixture failed");
            RecallLedger.Entry before = f.ledger().entry(dragonId);
            h.assertTrue(before.state() == RecallLedger.State.STONE, "Statue was not recorded as petrified");
            CompoundTag beforeDragon = dragon.saveWithoutId(new CompoundTag());
            CompoundTag oldStatueData = statue.saveWithoutId(new CompoundTag());
            ItemStack oldStatueItem = new ItemStack(item("iceandfire:stone_statue"));
            oldStatueItem.getOrCreateTag().putBoolean("IAFStoneStatuePlayerEntity", false);
            oldStatueItem.getOrCreateTag().putString("IAFStoneStatueEntityID", "iceandfire:ice_dragon");
            oldStatueItem.getOrCreateTag().put("IAFStoneStatueNBT", oldStatueData.copy());
            CompoundTag oldItemData = oldStatueItem.getTag().copy();
            success(h, RecallService.request(f.owner, f.altar, dragonId, 0));
            h.assertTrue(f.level.getEntity(statue.getUUID()) == statue && f.level.getEntity(dragonId) == null,
                    "Recalling a statue restored or duplicated the dragon");
            CompoundTag trapped = statue.getTrappedTag();
            h.assertTrue(trapped.getUUID("UUID").equals(dragonId) && trapped.getUUID("Owner").equals(f.owner.getUUID())
                            && trapped.getInt("AgeTicks") == dragon.getAgeInTicks() && trapped.getInt("Hunger") == 50,
                    "Statue recall lost identity, growth or hunger policy");
            h.assertTrue(trapped.getCompound("DragonMaid").getBoolean("Humanoid")
                            && trapped.getBoolean("ModelDead") && trapped.getFloat("Health") == 7,
                    "Statue recall lost human form or healed severe injury");
            h.assertTrue(f.ledger().entry(dragonId).state() == RecallLedger.State.STONE
                            && f.ledger().pending(dragonId) == null, "Statue transfer did not finish as stone");
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, oldStatueItem);
            BlockPos place = f.altar.offset(0, -1, 6);
            var placement = new UseOnContext(f.owner, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(place), Direction.UP, place, false));
            h.assertTrue(oldStatueItem.getItem().useOn(placement) == InteractionResult.FAIL
                            && oldStatueItem.getCount() == 1 && oldItemData.equals(oldStatueItem.getTag()),
                    "Old IAF statue item placed or consumed after recall advanced its credential");
            EntityStoneStatue oldStatue = IafEntityRegistry.STONE_STATUE.get().create(f.level);
            f.entities.add(oldStatue);
            oldStatue.load(oldStatueData.copy()); oldStatue.setUUID(UUID.randomUUID());
            oldStatue.setPos(statue.position());
            h.assertTrue(!f.level.addFreshEntity(oldStatue), "Old statue entity was admitted after recall");

            ItemStack remedy = new ItemStack(ModItems.PETRIFICATION_REMEDY.get(), 2);
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, remedy);
            f.owner.setPos(statue.position().add(-2, 0, 0));
            h.assertTrue(remedy.getItem().interactLivingEntity(remedy, f.owner, statue, InteractionHand.MAIN_HAND).consumesAction(),
                    "Current recalled statue could not be restored with the actual remedy item");
            EntityDragonBase restored = (EntityDragonBase) f.level.getEntity(dragonId);
            h.assertTrue(restored != null && statue.isRemoved() && remedy.getCount() == 1,
                    "Restoration did not remove the current statue and consume exactly one remedy");
            f.entities.add(restored);
            unchanged(h, restored, f.owner.getUUID(), true, true, 7, dragon.getAgeInTicks());
            CompoundTag restoredData = restored.saveWithoutId(new CompoundTag());
            for (String key : List.of("UUID", "Owner", "AgeTicks", "Gender", "CustomName", "Health", "Items"))
                h.assertTrue(java.util.Objects.equals(beforeDragon.get(key), restoredData.get(key)),
                        "Recall followed by remedy changed dragon field " + key);
            for (String key : List.of("Knowledge", "KnowledgeLevel", "Humanoid", "Accessories", "Storage"))
                h.assertTrue(java.util.Objects.equals(beforeDragon.getCompound("DragonMaid").get(key),
                                restoredData.getCompound("DragonMaid").get(key)),
                        "Recall followed by remedy changed companion field " + key);
            h.assertTrue(restored.getHunger() == 50 && f.ledger().entry(dragonId).state() == RecallLedger.State.WORLD
                            && f.ledger().pending(dragonId) == null, "Remedy did not finish the current recalled identity");
            h.assertTrue(remedy.getItem().interactLivingEntity(remedy, f.owner, oldStatue, InteractionHand.MAIN_HAND) == InteractionResult.FAIL
                            && remedy.getCount() == 1 && f.level.getEntity(dragonId) == restored,
                    "An old statue consumed remedy or restored a second dragon after awakening");
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, oldStatueItem);
            h.assertTrue(oldStatueItem.getItem().useOn(placement) == InteractionResult.FAIL
                            && oldStatueItem.getCount() == 1 && oldItemData.equals(oldStatueItem.getTag())
                            && f.level.getEntity(dragonId) == restored,
                    "Old statue item became usable after the current dragon awakened");
        }
        h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void altarRecipeAcceptsAllBrickMixesAndRejectsWrongLayouts(GameTestHelper h) {
        Item[] bricks = {
                item("iceandfire:dragonforge_fire_brick"), item("iceandfire:dragonforge_ice_brick"),
                item("iceandfire:dragonforge_lightning_brick")};
        CraftingRecipe recipe = (CraftingRecipe) h.getLevel().getRecipeManager().byKey(ALTAR).orElseThrow();
        var grid = grid(3, 3);
        int accepted = 0;
        for (Item first : bricks) for (Item second : bricks) for (Item third : bricks) {
            fillRecipe(grid, first, second, third);
            var actual = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, h.getLevel());
            h.assertTrue(actual.isPresent() && actual.get().getId().equals(ALTAR), "Mixed forge bricks were rejected");
            ItemStack result = recipe.assemble(grid, h.getLevel().registryAccess());
            h.assertTrue(result.is(DragonMaid.DRAGON_RECALL_ALTAR.get().asItem()) && result.getCount() == 1,
                    "Altar recipe did not yield exactly one altar");
            accepted++;
        }
        h.assertTrue(accepted == 27, "Recipe mixed-brick coverage changed");
        for (int missing : new int[]{1, 3, 4, 5, 6, 7, 8}) {
            fillRecipe(grid, bricks[0], bricks[1], bricks[2]); grid.setItem(missing, ItemStack.EMPTY);
            h.assertTrue(!recipe.matches(grid, h.getLevel()), "Recipe accepted missing material at " + missing);
        }
        fillRecipe(grid, bricks[0], bricks[1], bricks[2]);
        grid.setItem(0, grid.removeItemNoUpdate(1));
        h.assertTrue(!recipe.matches(grid, h.getLevel()), "Recipe accepted a corner Nether Star");
        fillRecipe(grid, bricks[0], bricks[1], bricks[2]);
        grid.setItem(0, new ItemStack(Items.ENDER_EYE));
        h.assertTrue(!recipe.matches(grid, h.getLevel()), "Recipe accepted an extra material");
        fillRecipe(grid, bricks[0], bricks[1], bricks[2]);
        grid.setItem(7, new ItemStack(Blocks.STONE));
        h.assertTrue(!recipe.matches(grid, h.getLevel()), "Recipe accepted ordinary stone instead of a forge brick");
        h.assertTrue(!recipe.matches(grid(2, 2), h.getLevel()), "Altar fitted into personal 2x2 crafting");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void networkRoundTripsAndMenuRejectsForgedRequests(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
        try (f) {
            EntityDragonBase dragon = f.dragon(true, false, 200);
            f.xp(100);
            FriendlyByteBuf bytes = new FriendlyByteBuf(Unpooled.buffer());
            RecallMenu menu;
            try {
                bytes.writeBlockPos(f.altar);
                menu = new RecallMenu(27, f.owner.getInventory(), bytes);
                h.assertTrue(menu.altar.equals(f.altar) && menu.stillValid(f.owner), "Menu opening data lost altar position");
                bytes.clear();
                var request = new RecallRequestMessage(27, dragon.getUUID(), 20);
                RecallRequestMessage.encode(request, bytes);
                h.assertTrue(request.equals(RecallRequestMessage.decode(bytes)) && !bytes.isReadable(), "Recall request packet did not round-trip");
                bytes.clear();
                var row = RecallRosterMessage.Row.from(f.ledger().entry(dragon.getUUID()), 20);
                var roster = new RecallRosterMessage(27, 0, 1, List.of(row), Component.literal("ready"), false);
                RecallRosterMessage.encode(roster, bytes);
                h.assertTrue(roster.equals(RecallRosterMessage.decode(bytes)) && !bytes.isReadable(), "Recall roster packet did not round-trip");
                bytes.clear();
                bytes.writeVarInt(27); bytes.writeVarInt(0); bytes.writeVarInt(1); bytes.writeVarInt(7);
                boolean oversizedRejected = false;
                try { RecallRosterMessage.decode(bytes); } catch (IllegalArgumentException expected) { oversizedRejected = true; }
                h.assertTrue(oversizedRejected, "Roster accepted more than six rows");
            } finally { bytes.release(); }
            f.owner.containerMenu = menu;
            menu.refresh();
            Vec3 before = dragon.position();
            NetworkEvent.Context context = packetContext(f.owner);
            RecallRequestMessage.handle(new RecallRequestMessage(99, dragon.getUUID(), 20), () -> context);
            h.assertTrue(context.getPacketHandled() && dragon.position().equals(before), "Wrong menu ID was accepted");
            RecallRequestMessage.handle(new RecallRequestMessage(27, dragon.getUUID(), 0), () -> context);
            menu.recall(f.owner, UUID.randomUUID(), 20);
            ServerPlayer stranger = FakePlayerFactory.get(f.level, new GameProfile(UUID.randomUUID(), "RecallIntruder"));
            stranger.setPos(f.owner.position());
            try {
                h.assertTrue(!menu.stillValid(stranger), "Menu was valid for another player");
                menu.recall(stranger, dragon.getUUID(), 20);
                h.assertTrue(dragon.position().equals(before) && RecallCosts.availablePoints(f.owner) == 100,
                        "Forged price, unlisted dragon or non-owner request changed the world");
                RecallRequestMessage.handle(new RecallRequestMessage(27, dragon.getUUID(), 20), () -> context);
                h.assertTrue(!dragon.position().equals(before) && RecallCosts.availablePoints(f.owner) == 80,
                        "Legitimate quoted request did not recall and charge once");
            } finally {
                f.owner.containerMenu = f.owner.inventoryMenu;
                f.level.removePlayerImmediately(stranger, Entity.RemovalReason.DISCARDED);
            }
        }
        h.succeed();
        });
    }


    @GameTest(template = "empty", timeoutTicks = 800)
    public static void crossDimensionRecallMovesTheRealOwnedDragon(GameTestHelper h) {
        Fixture f = new Fixture(h);
        ServerLevel nether = f.level.getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "Nether dimension unavailable");
        f.hold(nether, new ChunkPos(f.altar.offset(32, 0, 0)), 2);
        f.ready(() -> {
            try (f) {
                EntityDragonBase original = f.dragonIn(nether, true, true, 32);
                var look = com.example.dragonmaid.appearance.Appearance.DEFAULT.with(
                        com.example.dragonmaid.appearance.Appearance.Slot.WING, "dragonmaid:native_dragon_wings");
                com.example.dragonmaid.appearance.Appearance.set(original, look);
                com.example.dragonmaid.data.CompanionAffinity.ownerHit(original, f.owner.getUUID(), 200F, 200F, false, false);
                UUID id = original.getUUID();
                int age = original.getAgeInTicks();
                f.xp(200);
                h.assertTrue(RecallService.quote(f.owner, f.altar, id) == 150, "Real Nether source did not quote cross-dimension price");
                success(h, RecallService.request(f.owner, f.altar, id, 150));
                EntityDragonBase arrived = (EntityDragonBase) f.level.getEntity(id);
                f.entities.add(arrived);
                h.assertTrue(original.isRemoved() && nether.getEntity(id) == null && arrived != original,
                        "Cross-dimension recall left a second source identity");
                unchanged(h, arrived, f.owner.getUUID(), true, true, 7, age);
                h.assertTrue(com.example.dragonmaid.appearance.Appearance.of(arrived).equals(look)
                                && com.example.dragonmaid.data.CompanionAffinity.value(arrived) == 80
                                && com.example.dragonmaid.data.CompanionAffinity.delaysPatrolReturn(arrived),
                        "Cross-dimension recall lost wardrobe, bond or patrol state");
                h.assertTrue(RecallCosts.availablePoints(f.owner) == 50 && arrived.getHunger() == 50,
                        "Cross-dimension recall failed its cost or hunger policy");
                h.assertTrue(f.ledger().entry(id).dimension().equals(f.level.dimension().location().toString())
                                && f.ledger().pending(id) == null, "Cross-dimension transaction did not commit");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void unloadedSourceChunkIsLoadedOnlyForTheRecall(GameTestHelper h) {
        Fixture f = new Fixture(h);
        ChunkPos sourceChunk = new ChunkPos(f.altar.offset(8192, 0, 0));
        f.hold(f.level, sourceChunk, 2);
        f.ready(() -> {
            EntityDragonBase original = f.dragon(true, false, 8192);
            UUID id = original.getUUID();
            f.xp(200);
            RecallPersistence.saveEntityChunk(f.level, sourceChunk);
            f.release(f.level, sourceChunk);
            f.await(() -> f.level.getEntity(id) == null
                            && !((RecallServerLevelAccessor)f.level).dragonmaid$entityManager().areEntitiesLoaded(sourceChunk.toLong()),
                    () -> {
                h.assertTrue(RecallService.quote(f.owner, f.altar, id) == 100, "Unloaded source lost its recorded distance");
                h.assertTrue(RecallService.request(f.owner, f.altar, id, 100).status() == RecallService.Status.PENDING,
                        "Unloaded source did not begin temporary loading");
                h.assertTrue(waiting(id) && hasRecallTicket(f.level, sourceChunk), "Pending recall did not hold its source ticket");
                f.await(() -> !waiting(id), () -> {
                    try (f) {
                        EntityDragonBase arrived = (EntityDragonBase) f.level.getEntity(id);
                        h.assertTrue(arrived != null && arrived != original, "Saved source entity was not reloaded");
                        f.entities.add(arrived);
                        h.assertTrue(arrived.getAgeInTicks() >= original.getAgeInTicks()
                                        && arrived.getAgeInTicks() <= original.getAgeInTicks() + 300,
                                "Chunk load changed age beyond ordinary elapsed ticks");
                        unchanged(h, arrived, f.owner.getUUID(), true, false, original.getHealth(), arrived.getAgeInTicks());
                        h.assertTrue(arrived.distanceToSqr(Vec3.atCenterOf(f.altar)) < 625
                                        && RecallCosts.availablePoints(f.owner) == 100, "Unloaded recall failed to arrive or charge once");
                        h.assertTrue(!hasRecallTicket(f.level, sourceChunk) && !f.ledger().isReserved(id),
                                "Successful asynchronous recall left a source ticket or reservation");
                    }
                    h.succeed();
                }, 260, "Unloaded recall did not finish before its deadline");
            }, 400, "Native source chunk did not unload; no unloaded-path result was claimed");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void missingSourceTimesOutWithoutChargeAndReleasesItsTicket(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
            EntityDragonBase absent = f.dragon(true, false, 200);
            UUID id = absent.getUUID();
            ChunkPos sourceChunk = absent.chunkPosition();
            long generation = f.ledger().entry(id).generation();
            absent.discard();
            f.xp(100);
            h.assertTrue(RecallService.request(f.owner, f.altar, id, 20).status() == RecallService.Status.PENDING,
                    "Missing WORLD source did not enter bounded loading");
            h.assertTrue(waiting(id) && hasRecallTicket(f.level, sourceChunk), "Pending source did not hold a temporary ticket");
            f.await(() -> !waiting(id), () -> {
                try (f) {
                    h.assertTrue(f.level.getEntity(id) == null && RecallCosts.availablePoints(f.owner) == 100,
                            "Timeout cloned a missing WORLD dragon or charged XP");
                    h.assertTrue(f.ledger().entry(id).generation() == generation
                                    && f.ledger().entry(id).snapshot().isEmpty()
                                    && !f.ledger().isReserved(id) && !hasRecallTicket(f.level, sourceChunk),
                            "Timeout retained a reservation/ticket or changed the authoritative record");
                }
                h.succeed();
            }, 260, "Missing-source request remained pending beyond the configured deadline");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void leavingOrDisconnectingCancelsAndReleasesTemporaryTickets(GameTestHelper h) {
        Fixture f = new Fixture(h);
        f.ready(() -> {
            EntityDragonBase absent = f.dragon(false, false, 200);
            UUID id = absent.getUUID();
            ChunkPos sourceChunk = absent.chunkPosition();
            absent.discard(); f.xp(100);
            h.assertTrue(RecallService.request(f.owner, f.altar, id, 20).status() == RecallService.Status.PENDING,
                    "Cancellation fixture did not begin pending recall");
            f.owner.setPos(Vec3.atCenterOf(f.altar.offset(12, 0, 0)));
            f.await(() -> !waiting(id), () -> {
                h.assertTrue(!hasRecallTicket(f.level, sourceChunk) && !f.ledger().isReserved(id)
                                && RecallCosts.availablePoints(f.owner) == 100,
                        "Walking away did not cancel and release the unpaid recall");
                f.owner.setPos(Vec3.atCenterOf(f.altar.offset(-2, 0, 0)));
                h.assertTrue(RecallService.request(f.owner, f.altar, id, 20).status() == RecallService.Status.PENDING,
                        "Cancelled identity could not be requested again");
                onlinePlayers(f.level).remove(f.owner.getUUID());
                f.await(() -> !waiting(id), () -> {
                    try (f) {
                        h.assertTrue(!hasRecallTicket(f.level, sourceChunk) && !f.ledger().isReserved(id)
                                        && RecallCosts.availablePoints(f.owner) == 100 && f.level.getEntity(id) == null,
                                "Disconnect retained a source ticket, charged XP, or created a dragon");
                    }
                    h.succeed();
                }, 30, "Disconnected player request remained pending");
            }, 30, "Walking away left the recall pending");
        });
    }

    private static boolean waiting(UUID dragon) {
        try {
            var field = RecallService.class.getDeclaredField("WAITING");
            field.setAccessible(true);
            return ((Map<?, ?>)field.get(null)).containsKey(dragon);
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException("Could not inspect pending recall", failure); }
    }

    private static boolean hasRecallTicket(ServerLevel level, ChunkPos chunk) {
        try {
            var managerField = ServerChunkCache.class.getDeclaredField("distanceManager");
            managerField.setAccessible(true);
            DistanceManager manager = (DistanceManager)managerField.get(level.getChunkSource());
            var ticketsField = DistanceManager.class.getDeclaredField("tickets");
            ticketsField.setAccessible(true);
            Object tickets = ((Map<?, ?>)ticketsField.get(manager)).get(chunk.toLong());
            var typeField = RecallService.class.getDeclaredField("LOAD_TICKET");
            typeField.setAccessible(true);
            Object type = typeField.get(null);
            if (tickets instanceof Iterable<?> entries) for (Object entry : entries)
                if (entry instanceof Ticket<?> ticket && ticket.getType() == type) return true;
            return false;
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException("Could not inspect source recall ticket", failure); }
    }

    private static NetworkEvent.Context packetContext(ServerPlayer player) {
        try {
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            connection.setListener(player.connection);
            var constructor = NetworkEvent.Context.class.getDeclaredConstructor(Connection.class, NetworkDirection.class, int.class);
            constructor.setAccessible(true);
            return constructor.newInstance(connection, NetworkDirection.PLAY_TO_SERVER, 0);
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException("Unable to create native packet context for QA", failure); }
    }

    private static void success(GameTestHelper h, RecallService.RequestResult result) {
        h.assertTrue(result.status() == RecallService.Status.SUCCESS, "Recall failed: " + result.message().getString());
    }

    private static void failed(GameTestHelper h, RecallService.RequestResult result, String suffix) {
        h.assertTrue(result.status() == RecallService.Status.FAILED
                        && result.message().getContents() instanceof TranslatableContents t
                        && t.getKey().equals("message.dragonmaid.recall." + suffix),
                "Expected " + suffix + ", got " + result.status() + " " + result.message().getString());
    }

    private static void unchanged(GameTestHelper h, EntityDragonBase dragon, UUID owner, boolean human,
                                  boolean injured, float health, int age) {
        h.assertTrue(dragon != null && owner.equals(dragon.getOwnerUUID()) && dragon.isMale()
                        && dragon.getName().getString().equals("Recall service QA") && dragon.getAgeInTicks() == age,
                "Recall lost identity, name, sex or exact growth ticks");
        h.assertTrue(DragonForms.isHumanoid(dragon) == human && HumanoidLife.isInjured(dragon) == injured
                        && dragon.getHealth() == health && DragonForms.state(dragon).dragonmaid$getKnowledge() == 650,
                "Recall lost form, injury, health or knowledge");
        h.assertTrue(DragonForms.state(dragon).dragonmaid$getAccessories().getItem(0).is(ModItems.GUARDIAN_TAG.get()),
                "Recall lost equipped accessory");
    }

    private static Item item(String id) {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
    }

    private static void fillRecipe(TransientCraftingContainer grid, Item a, Item b, Item c) {
        grid.clearContent();
        grid.setItem(1, new ItemStack(Items.NETHER_STAR));
        grid.setItem(3, new ItemStack(item("iceandfire:dragon_bone_block")));
        grid.setItem(4, new ItemStack(ModItems.TRINITY_DRAGON_GEM.get()));
        grid.setItem(5, new ItemStack(item("iceandfire:dragon_bone_block")));
        grid.setItem(6, new ItemStack(a)); grid.setItem(7, new ItemStack(b)); grid.setItem(8, new ItemStack(c));
    }

    private static TransientCraftingContainer grid(int width, int height) {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        }, width, height);
    }

    private static final class Fixture implements AutoCloseable {
        final GameTestHelper h;
        final ServerLevel level;
        final ServerPlayer owner;
        final BlockPos altar;
        final List<Entity> entities = new ArrayList<>();
        final List<Lease> leases = new ArrayList<>();
        final UUID fixtureId = UUID.randomUUID();
        boolean closed;

        record Lease(ServerLevel level, ChunkPos chunk, int radius) {}

        Fixture(GameTestHelper h) {
            this.h = h; level = h.getLevel();
            // Separate elevated arenas keep simultaneous tests and their landing searches independent.
            altar = new BlockPos(512 + ARENA.getAndIncrement() * 96, 180, 512);
            hold(level, new ChunkPos(altar), 4);
            hold(level, new ChunkPos(altar.offset(200, 0, 0)), 2);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
                level.getChunk((altar.getX() >> 4) + x, (altar.getZ() >> 4) + z);
            floor(true);
            level.setBlockAndUpdate(altar, DragonMaid.DRAGON_RECALL_ALTAR.get().defaultBlockState());
            owner = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "RecallServiceQA"));
            owner.setPos(Vec3.atCenterOf(altar.offset(-2, 0, 0)));
            owner.setGameMode(GameType.SURVIVAL);
            level.addNewPlayer(owner);
            onlinePlayers(level).put(owner.getUUID(), owner);
        }

        void hold(ServerLevel source, ChunkPos chunk, int radius) {
            source.getChunkSource().addRegionTicket(FIXTURE_TICKET, chunk, radius, fixtureId);
            source.getChunk(chunk.x, chunk.z);
            leases.add(new Lease(source, chunk, radius));
        }

        void release(ServerLevel source, ChunkPos chunk) {
            for (Lease lease : List.copyOf(leases)) if (lease.level() == source && lease.chunk().equals(chunk)) {
                source.getChunkSource().removeRegionTicket(FIXTURE_TICKET, chunk, lease.radius(), fixtureId);
                leases.remove(lease);
            }
        }

        void ready(Runnable action) {
            await(() -> entitiesReady(level, new ChunkPos(altar.offset(32, 0, 0)))
                            && leases.stream().allMatch(lease -> entitiesReady(lease.level(), lease.chunk())), action, 600,
                    "Fixture chunks did not become entity-ready");
        }

        void await(BooleanSupplier condition, Runnable action, int remaining, String failure) {
            h.runAfterDelay(2, () -> {
                try {
                    if (condition.getAsBoolean()) action.run();
                    else if (remaining > 0) await(condition, action, remaining - 2, failure);
                    else {
                        String details = leases.stream().map(lease -> lease.level().dimension().location() + ":" + lease.chunk()
                                + " loaded=" + ((RecallServerLevelAccessor)lease.level()).dragonmaid$entityManager().areEntitiesLoaded(lease.chunk().toLong())
                                + " ticking=" + lease.level().isPositionEntityTicking(lease.chunk().getMiddleBlockPosition(180)))
                                .collect(java.util.stream.Collectors.joining("; "));
                        close(); h.fail(failure + " [" + details + "]");
                    }
                } catch (RuntimeException | Error error) { close(); throw error; }
            });
        }

        void floor(boolean solid) {
            for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++)
                level.setBlock(altar.offset(x, -1, z), (solid ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 3);
        }

        void xp(int points) {
            owner.experienceLevel = 0; owner.experienceProgress = 0; owner.totalExperience = 0;
            owner.giveExperiencePoints(points);
        }

        RecallLedger ledger() { return RecallLedger.get(level); }

        EntityDragonBase dragon(boolean human, boolean injured, int distance) {
            return dragonIn(level, human, injured, distance);
        }

        EntityDragonBase dragonIn(ServerLevel sourceLevel, boolean human, boolean injured, int distance) {
            EntityDragonBase dragon = IafEntityRegistry.ICE_DRAGON.get().create(sourceLevel);
            entities.add(dragon);
            dragon.tame(owner); dragon.setAgeInDays(60); dragon.growDragon(0); dragon.setGender(true);
            dragon.setCustomName(Component.literal("Recall service QA"));
            dragon.setNoAi(true); dragon.setNoGravity(true); dragon.setOnGround(true);
            DragonForms.state(dragon).dragonmaid$setKnowledge(650);
            DragonForms.state(dragon).dragonmaid$setHumanoid(human);
            DragonForms.state(dragon).dragonmaid$getAccessories().setItem(0, new ItemStack(ModItems.GUARDIAN_TAG.get()));
            dragon.setHealth(dragon.getMaxHealth());
            if (injured) { dragon.setHealth(0); dragon.setModelDead(true); dragon.setHealth(7); }
            dragon.setHunger(83);
            BlockPos source = altar.offset(distance, 0, 0);
            sourceLevel.getChunk(source.getX() >> 4, source.getZ() >> 4);
            dragon.setPos(Vec3.atBottomCenterOf(source));
            h.assertTrue(sourceLevel.addFreshEntity(dragon), "Fixture dragon spawn rejected");
            RecallTracking.observe(dragon);
            return dragon;
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            for (Entity entity : entities) {
                if (entity instanceof EntityDragonBase dragon) dragon.removeParts();
                if (!entity.isRemoved()) entity.discard();
            }
            for (Lease lease : leases) lease.level().getChunkSource().removeRegionTicket(
                    FIXTURE_TICKET, lease.chunk(), lease.radius(), fixtureId);
            leases.clear();
            onlinePlayers(level).remove(owner.getUUID());
            level.removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
        }
    }

    private static boolean entitiesReady(ServerLevel level, ChunkPos chunk) {
        return ((RecallServerLevelAccessor)level).dragonmaid$entityManager().areEntitiesLoaded(chunk.toLong())
                && level.isPositionEntityTicking(chunk.getMiddleBlockPosition(180));
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, ServerPlayer> onlinePlayers(ServerLevel level) {
        try {
            var field = PlayerList.class.getDeclaredField("playersByUUID");
            field.setAccessible(true);
            return (Map<UUID, ServerPlayer>) field.get(level.getServer().getPlayerList());
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException("Unable to register isolated QA player", failure); }
    }
}

