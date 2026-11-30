package com.example.dragonmaid.gametest;

import com.example.dragonmaid.BuildFeatures;
import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.google.gson.GsonBuilder;
import com.mojang.authlib.GameProfile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Release-profile regression tests. This class deliberately has no static reference to recall classes. */
public final class ReleaseWithoutRecallGameTests {
    private static final ResourceLocation ALTAR = new ResourceLocation("dragonmaid", "dragon_recall_altar");
    private static final List<String> CHECKS = new ArrayList<>();
    private static final List<String> PASSED = new ArrayList<>();

    public static void releaseRegistryResourcesAndSubscribers(GameTestHelper h) {
        requireRelease(h);
        check(h, !ForgeRegistries.ITEMS.containsKey(ALTAR), "altar item is not registered");
        check(h, !ForgeRegistries.BLOCKS.containsKey(ALTAR), "altar block is not registered");
        check(h, !ForgeRegistries.MENU_TYPES.containsKey(new ResourceLocation("dragonmaid", "recall")), "altar menu is not registered");
        check(h, h.getLevel().getRecipeManager().byKey(ALTAR).isEmpty(), "altar crafting recipe is not loaded");
        check(h, h.getLevel().getRecipeManager().byKey(new ResourceLocation("dragonmaid", "reinforced_dragon_horn")).isPresent(),
                "soul horn lossless recipe remains loaded");
        var tab = DragonMaid.DRAGON_MAID_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(h.getLevel().enabledFeatures(), true, h.getLevel().registryAccess()));
        check(h, tab.getDisplayItems().stream().noneMatch(s -> ALTAR.equals(ForgeRegistries.ITEMS.getKey(s.getItem()))), "creative tab has no altar");
        check(h, tab.getDisplayItems().stream().anyMatch(s -> s.is(ModItems.REINFORCED_DRAGON_HORN.get())), "creative tab retains soul horn");
        check(h, tab.getDisplayItems().stream().anyMatch(s -> s.is(ModItems.PETRIFICATION_REMEDY.get())), "creative tab retains remedy");
        for (String path : List.of(
                "data/dragonmaid/recipes/dragon_recall_altar.json",
                "data/dragonmaid/advancements/book/dragon_recall_altar.json",
                "data/dragonmaid/advancements/recipes/misc/dragon_recall_altar.json",
                "data/dragonmaid/loot_tables/blocks/dragon_recall_altar.json",
                "assets/dragonmaid/blockstates/dragon_recall_altar.json",
                "assets/dragonmaid/models/block/dragon_recall_altar.json",
                "assets/dragonmaid/models/item/dragon_recall_altar.json")) {
            check(h, resource(path) == null, "release omits " + path);
        }
        for (String language : List.of("zh_cn", "en_us")) {
            String entries = "assets/dragonmaid/patchouli_books/dragon_maid_guide/" + language + "/entries/care/";
            check(h, resource(entries + "dragon_recall_altar.json") == null, language + " book omits altar entry");
            check(h, resource(entries + "petrification_remedy.json") != null, language + " book retains remedy entry");
        }
        for (String item : List.of("reinforced_dragon_horn", "petrification_remedy")) {
            check(h, resource("assets/dragonmaid/models/item/" + item + ".json") != null, item + " model remains packaged");
            check(h, resource("assets/dragonmaid/textures/item/" + item + ".png") != null, item + " icon remains packaged");
        }
        // Dev QA still has compiled recall classes on its classpath. They must not be auto-subscribers.
        for (String name : List.of("RecallTracking", "RecallService")) {
            try {
                Class<?> type = Class.forName("com.example.dragonmaid.recall." + name, false, ReleaseWithoutRecallGameTests.class.getClassLoader());
                check(h, !type.isAnnotationPresent(Mod.EventBusSubscriber.class), name + " cannot auto-register outside compile-time feature branch");
            } catch (ClassNotFoundException absentFromReleaseJar) {
                check(h, true, name + " is absent from final release jar");
            }
        }
        check(h, !Files.exists(h.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("serverconfig/dragonmaid-recall-server.toml")),
                "release server creates no recall configuration file");
        noLedger(h, "after server startup, registration and datapack load");
        succeeded(h, "registry_resources_subscribers");
    }

    public static void ordinaryAndSoulHornStayNativeWithoutLedger(GameTestHelper h) {
        requireRelease(h);
        Fixture f = new Fixture(h);
        List<HornTrip> trips = new ArrayList<>();
        h.runAfterDelay(5, () -> {
            try {
                int index = 0;
                for (Item item : List.of(IafItemRegistry.DRAGON_HORN.get(), ModItems.REINFORCED_DRAGON_HORN.get())) {
                    for (EntityType<? extends EntityDragonBase> species : species()) for (boolean human : new boolean[]{false, true}) {
                        EntityDragonBase dragon = f.dragon(species, human, index++);
                        ItemStack horn = new ItemStack(item);
                        f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
                        check(h, item.interactLivingEntity(horn, f.owner, dragon, InteractionHand.MAIN_HAND) == InteractionResult.SUCCESS,
                                "native horn capture succeeds " + item + "/" + species + "/" + human);
                        check(h, dragon.isRemoved() && !horn.getOrCreateTag().getCompound("EntityTag").isEmpty(), "capture removes original and stores its native snapshot");
                        check(h, !horn.getOrCreateTag().toString().contains("DragonMaidRecall"), "native horn snapshot has no recall transfer token");
                        trips.add(new HornTrip(horn, dragon.getUUID(), human));
                    }
                }
                noLedger(h, "after ordinary and soul horn capture of all species and forms");
            } catch (Throwable failure) { f.close(); throw failure; }
        });
        h.runAfterDelay(8, () -> {
            try {
                for (HornTrip trip : trips) {
                    f.owner.setItemInHand(InteractionHand.MAIN_HAND, trip.horn());
                    UseOnContext use = new UseOnContext(f.owner, InteractionHand.MAIN_HAND,
                            new BlockHitResult(f.owner.position(), Direction.UP, f.owner.blockPosition().below(), false));
                    check(h, trip.horn().getItem().useOn(use) == InteractionResult.SUCCESS, "native horn release succeeds");
                    Entity released = h.getLevel().getEntity(trip.uuid());
                    check(h, released instanceof EntityDragonBase, "native release restores original UUID");
                    f.entities.add(released);
                    EntityDragonBase dragon = (EntityDragonBase) released;
                    check(h, dragon.isOwnedBy(f.owner) && DragonForms.isHumanoid(dragon) == trip.human(), "native release retains owner and form");
                    check(h, DragonForms.state(dragon).dragonmaid$getKnowledge() == 1123, "native release retains knowledge");
                    check(h, trip.horn().getOrCreateTag().getCompound("EntityTag").isEmpty(), "successful release empties horn");
                    check(h, !dragon.getPersistentData().toString().contains("DragonMaidRecall"), "released dragon has no recall generation");
                }
                noLedger(h, "after ordinary and soul horn release");
            } catch (Throwable failure) { f.close(); throw failure; }
        });
        h.runAfterDelay(30, () -> {
            try (f) {
                for (HornTrip trip : trips) check(h, h.getLevel().getEntity(trip.uuid()) instanceof EntityDragonBase,
                        "native release survives world ticks without recall registration");
                noLedger(h, "after twenty-two post-release server ticks");
            }
            succeeded(h, "native_ordinary_soul_horn_without_ledger");
        });
    }

    public static void growthAndInjuredVoidDoNotCreateRecallState(GameTestHelper h) {
        requireRelease(h);
        Fixture f = new Fixture(h);
        List<EntityDragonBase> injured = new ArrayList<>();
        for (EntityType<? extends EntityDragonBase> species : species()) for (boolean human : new boolean[]{false, true}) {
            EntityDragonBase dragon = f.dragon(species, human, injured.size());
            int age = dragon.getAgeInDays();
            for (int day = 0; day < 15; day++) dragon.growDragon(1);
            check(h, dragon.getAgeInDays() == age + 15, "growth continues while recall tracking is absent");
            dragon.setHealth(0); dragon.setModelDead(true);
            check(h, HumanoidLife.isInjured(dragon), "void fixture is recoverably injured");
            dragon.setPos(dragon.getX(), h.getLevel().getMinBuildHeight() - 80, dragon.getZ());
            dragon.checkBelowWorld();
            check(h, !dragon.isRemoved(), "native below-world check cannot escrow an injured dragon in absent recall storage");
            injured.add(dragon);
        }
        noLedger(h, "after joins, rapid growth and native void checks");
        h.runAfterDelay(40, () -> {
            try (f) {
                for (EntityDragonBase dragon : injured) {
                    check(h, !dragon.isRemoved() && h.getLevel().getEntity(dragon.getUUID()) == dragon,
                            "injured void dragon remains a live world entity after forty ticks");
                    check(h, HumanoidLife.isInjured(dragon), "void dragon retains recoverable injury state");
                    check(h, !dragon.getPersistentData().toString().contains("DragonMaidRecall"), "growth and void do not stamp recall tokens");
                }
                noLedger(h, "after forty growth/void background ticks");
            }
            succeeded(h, "growth_void_without_recall");
        });
    }

    private static java.net.URL resource(String path) {
        return ReleaseWithoutRecallGameTests.class.getClassLoader().getResource(path);
    }

    private static void requireRelease(GameTestHelper h) {
        check(h, !BuildFeatures.RECALL, "compile-time RECALL feature is false");
    }

    private static void noLedger(GameTestHelper h, String context) {
        for (var level : h.getLevel().getServer().getAllLevels()) {
            // get() reads existing SavedData only; unlike computeIfAbsent it never creates a ledger.
            var existing = level.getDataStorage().get(tag -> {
                throw new IllegalStateException("Recall data file unexpectedly exists: " + context);
            }, "dragonmaid_recall");
            check(h, existing == null, "no recall SavedData " + level.dimension().location() + ": " + context);
        }
    }

    private static List<EntityType<? extends EntityDragonBase>> species() {
        return List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get(), IafEntityRegistry.LIGHTNING_DRAGON.get());
    }

    private static void check(GameTestHelper h, boolean condition, String label) {
        h.assertTrue(condition, label);
        CHECKS.add(label);
        write();
    }

    private static void succeeded(GameTestHelper h, String test) {
        PASSED.add(test);
        write();
        h.succeed();
    }

    private static void write() {
        String target = System.getProperty("qa.release.output");
        if (target == null) return;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("updated", OffsetDateTime.now().toString());
        result.put("passed", PASSED.size() == 3);
        result.put("testsPassed", PASSED);
        result.put("checkCount", CHECKS.size());
        result.put("checks", CHECKS);
        try {
            Path path = Path.of(target);
            Files.createDirectories(path.getParent());
            Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(result));
        } catch (Exception failure) { throw new IllegalStateException(failure); }
    }

    private record HornTrip(ItemStack horn, UUID uuid, boolean human) {}

    private static final class Fixture implements AutoCloseable {
        private final GameTestHelper helper;
        private final ServerPlayer owner;
        private final List<Entity> entities = new ArrayList<>();
        Fixture(GameTestHelper helper) {
            this.helper = helper;
            owner = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ReleaseQaOwner"));
            owner.setPos(helper.absoluteVec(new Vec3(4.5, 20, 4.5)));
            owner.setGameMode(GameType.SURVIVAL);
            helper.getLevel().addNewPlayer(owner);
        }
        EntityDragonBase dragon(EntityType<? extends EntityDragonBase> type, boolean human, int index) {
            EntityDragonBase dragon = type.create(helper.getLevel());
            entities.add(dragon);
            dragon.tame(owner); dragon.setAgeInDays(60); dragon.growDragon(0);
            dragon.setCustomName(Component.literal("Release QA " + index));
            dragon.setNoAi(true); dragon.setNoGravity(true); dragon.setHunger(63);
            dragon.setPos(owner.position().add(index * 2.0, 0, 0)); dragon.setOnGround(true);
            DragonForms.state(dragon).dragonmaid$setKnowledge(1123);
            DragonForms.state(dragon).dragonmaid$setHumanoid(human);
            check(helper, helper.getLevel().addFreshEntity(dragon), "spawn owned release fixture");
            return dragon;
        }
        @Override public void close() {
            entities.forEach(entity -> { if (!entity.isRemoved()) entity.discard(); });
            helper.getLevel().removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
        }
    }
}
