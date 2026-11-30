package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.data.InjuryRecovery;
import com.example.dragonmaid.data.LifeStateMigration;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.menu.AccessoryMenu;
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
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.network.NetworkHooks;

/** Combined armor/owner protection through real attributes, hurt, menus, NBT and crafting. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class GuardianPendantGameTests {
    private static final UUID ARMOR_ID = UUID.fromString("ad50241b-983f-4b85-9134-e89459abe1e0");

    @GameTest(template = "empty", batch = "guardian_pendant")
    public static void stageArmorPersistsWithoutStackingOrRestoringInjuryAiPollution(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var type : species()) for (boolean human : new boolean[]{false, true}) {
                var dragon = f.dragon(type, human);
                dragon.dragonInventory.setItem(1, new ItemStack(IafItemRegistry.DRAGONARMOR_IRON_0.get()));
                var armor = dragon.getAttribute(Attributes.ARMOR);
                var external = new AttributeModifier(UUID.randomUUID(), "Pendant unrelated armor", 7,
                        AttributeModifier.Operation.ADDITION);
                armor.addPermanentModifier(external);
                for (int stage = 1; stage <= 5; stage++) {
                    dragon.setAgeInDays((stage - 1) * 25 + 1);
                    dragon.growDragon(0);
                    double baseline = armor.getValue(), base = armor.getBaseValue();
                    equip(dragon, 0, pendant());
                    for (int repeat = 0; repeat < 3; repeat++) DragonAccessories.refresh(dragon);
                    h.assertTrue(armor.getModifier(ARMOR_ID) != null, "Pendant omitted armor modifier");
                    near(h, armor.getModifier(ARMOR_ID).getAmount(), AccessoryTrioGameTests.expectedArmor(stage),
                            "Wrong stage bonus");
                    near(h, armor.getBaseValue(), base, "Pendant changed native base armor");
                    h.assertTrue(armor.getModifier(external.getId()) == external, "Pendant replaced unrelated armor");
                    equip(dragon, 0, null);
                    near(h, armor.getValue(), baseline, "Removing pendant left armor drift");
                    h.assertTrue(armor.getModifier(ARMOR_ID) == null, "Unequipped modifier persisted");
                }
                dragon.setAgeInDays(60); dragon.growDragon(0);
                var stack = new ItemStack(pendant(), 9);
                stack.getOrCreateTag().putString("PendantQa", "retained");
                DragonForms.state(dragon).dragonmaid$getAccessories().setItem(0, stack);
                for (int repeat = 0; repeat < 3; repeat++) {
                    dragon.load(dragon.saveWithoutId(new CompoundTag()));
                    var worn = DragonForms.state(dragon).dragonmaid$getAccessories().getItem(0);
                    h.assertTrue(worn.is(pendant()) && worn.getCount() == 1 && worn.hasTag()
                            && "retained".equals(worn.getTag().getString("PendantQa")), "Reload lost item/data or duplicated pendant");
                    near(h, dragon.getAttribute(Attributes.ARMOR).getModifier(ARMOR_ID).getAmount(), 3,
                            "Repeated load stacked pendant armor");
                    h.assertTrue(dragon.isAiDisabled(), "Version 6 lost deliberately disabled native AI");
                }
                dragon.setNoAi(false);
                resetDamage(dragon); dragon.setHealth(1);
                dragon.hurt(dragon.damageSources().magic(), 10000);
                h.assertTrue(HumanoidLife.isInjured(dragon), "Fixture did not enter recoverable injury");
                var injured = dragon.saveWithoutId(new CompoundTag());
                h.assertTrue(!injured.getBoolean("NoAI")
                        && injured.getCompound("DragonMaid").getInt("Version") == LifeStateMigration.SAVE_VERSION,
                        "Pendant regressed the injury-save native AI correction");
                dragon.load(injured);
                h.assertTrue(HumanoidLife.isInjured(dragon) && !dragon.isAiDisabled(), "Injury load polluted native AI");
                dragon.setHealth(dragon.getMaxHealth()); InjuryRecovery.finish(dragon);
                h.assertTrue(!HumanoidLife.isInjured(dragon) && !dragon.isAiDisabled()
                        && dragon.getCommand() == 1 && dragon.isOrderedToSit(),
                        "Recovery lost native AI or seated rest");
                h.assertTrue(DragonForms.state(dragon).dragonmaid$getAccessories().getItem(0).is(pendant())
                        && DragonForms.state(dragon).dragonmaid$getAccessories().getItem(0).getCount() == 1,
                        "Recovery lost or duplicated pendant");
                equip(dragon, 0, null);
                h.assertTrue(dragon.getAttribute(Attributes.ARMOR).getModifier(ARMOR_ID) == null,
                        "Recovered unequip left permanent armor");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_pendant")
    public static void protectionOnlyBlocksActualOwnerAndDoesNotRegenerateHealth(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var type : species()) for (boolean human : new boolean[]{false, true}) {
                var dragon = f.dragon(type, human);
                equip(dragon, 0, pendant());
                var ownArrow = new Arrow(h.getLevel(), f.owner);
                var otherArrow = new Arrow(h.getLevel(), f.stranger);
                try {
                    for (var source : List.of(dragon.damageSources().playerAttack(f.owner),
                            dragon.damageSources().arrow(ownArrow, f.owner),
                            dragon.damageSources().indirectMagic(ownArrow, f.owner))) {
                        resetDamage(dragon); float health = dragon.getHealth(); dragon.setCommand(1);
                        h.assertTrue(!dragon.hurt(source, 15) && dragon.getHealth() == health && dragon.hurtTime == 0
                                && dragon.getCommand() == 1 && dragon.getTarget() == null,
                                "Owner hit bypassed pendant or changed command " + source.getMsgId());
                    }
                    for (var source : List.of(dragon.damageSources().playerAttack(f.stranger),
                            dragon.damageSources().arrow(otherArrow, f.stranger), dragon.damageSources().magic()))
                        assertDamages(h, dragon, source, "Pendant blocked foreign/environmental damage");
                    resetDamage(dragon); dragon.setHealth(dragon.getMaxHealth() - 10); float health = dragon.getHealth();
                    for (int tick = 0; tick < 100; tick++) DragonAccessories.serverTick(dragon);
                    near(h, dragon.getHealth(), health, "Pendant unexpectedly inherited regeneration");
                    h.assertTrue(dragon.getActiveEffects().isEmpty(), "Pendant added potion effects");
                    equip(dragon, 0, null);
                    assertDamages(h, dragon, dragon.damageSources().playerAttack(f.owner), "Removal left owner immunity");
                    equip(dragon, 0, pendant()); dragon.tame(f.stranger);
                    assertDamages(h, dragon, dragon.damageSources().playerAttack(f.owner), "Old owner kept protection");
                    resetDamage(dragon); health = dragon.getHealth();
                    h.assertTrue(!dragon.hurt(dragon.damageSources().playerAttack(f.stranger), 15)
                            && dragon.getHealth() == health, "New owner did not receive protection");
                } finally { ownArrow.discard(); otherArrow.discard(); }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_pendant")
    public static void knowledgeLocksAndBothExclusiveGroupsApplyToNativeClicks(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (var type : species()) for (boolean human : new boolean[]{false, true}) {
                var dragon = f.dragon(type, human); var state = DragonForms.state(dragon);
                state.dragonmaid$setKnowledge(0);
                var menu = new AccessoryMenu(131, f.owner.getInventory(), dragon); f.owner.containerMenu = menu;
                h.assertTrue(menu.stillValid(f.owner) && menu.unlockedSlots() == 2
                        && menu.getSlot(5).isActive() && !menu.getSlot(7).isActive() && !menu.getSlot(7).mayPlace(new ItemStack(pendant())),
                        "Knowledge zero unlocked pendant slot");
                menu.setCarried(new ItemStack(pendant())); menu.clicked(7, 0, ClickType.PICKUP, f.owner);
                h.assertTrue(menu.getCarried().is(pendant()) && menu.getSlot(7).getItem().isEmpty(), "Locked click changed item");
                menu.setCarried(ItemStack.EMPTY); equip(dragon, 2, pendant());
                h.assertTrue(dragon.getAttribute(Attributes.ARMOR).getModifier(ARMOR_ID) == null,
                        "Locked retained pendant granted armor");
                assertDamages(h, dragon, dragon.damageSources().playerAttack(f.owner), "Locked retained pendant protected owner");
                state.dragonmaid$setKnowledge(300);
                h.assertTrue(menu.unlockedSlots() == 3 && menu.getSlot(7).isActive() && !menu.getSlot(8).isActive(),
                        "Knowledge one did not unlock exactly one slot");
                near(h, dragon.getAttribute(Attributes.ARMOR).getModifier(ARMOR_ID).getAmount(), 3,
                        "Unlock did not refresh retained pendant");
                equip(dragon, 2, null); menu.setCarried(new ItemStack(pendant()));
                menu.clicked(7, 0, ClickType.PICKUP, f.owner);
                h.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(7).getItem().is(pendant()),
                        "Native click could not equip at level one");
                equip(dragon, 2, null);
                state.dragonmaid$setKnowledgeLevel(2);
                for (var conflict : List.of(ModItems.GUARDIAN_TAG.get(), pendant())) {
                    for (boolean reverse : new boolean[]{false, true}) {
                        var current = reverse ? conflict : pendant(); var candidate = reverse ? pendant() : conflict;
                        equip(dragon, 0, current); equip(dragon, 1, null);
                        h.assertTrue(!DragonAccessories.accepts(new ItemStack(candidate), dragon)
                                && !menu.getSlot(6).mayPlace(new ItemStack(candidate)), "Combined group conflict API failed");
                        menu.setCarried(new ItemStack(candidate)); menu.clicked(6, 0, ClickType.PICKUP, f.owner);
                        h.assertTrue(menu.getCarried().is(candidate) && menu.getSlot(6).getItem().isEmpty()
                                && menu.getSlot(5).getItem().is(current), "Native click bypassed mutual conflict");
                        menu.setCarried(ItemStack.EMPTY);
                    }
                }
                for (var compatible : List.of(ModItems.WARDING_EMBLEM.get(), ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get())) {
                    for (boolean reverse : new boolean[]{false, true}) {
                        var current = reverse ? compatible : pendant(); var candidate = reverse ? pendant() : compatible;
                        equip(dragon, 0, current); equip(dragon, 1, null);
                        h.assertTrue(DragonAccessories.accepts(new ItemStack(candidate), dragon)
                                && menu.getSlot(6).mayPlace(new ItemStack(candidate)), "Compatible armor combination was rejected");
                        menu.setCarried(new ItemStack(candidate)); menu.clicked(6, 0, ClickType.PICKUP, f.owner);
                        h.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(6).getItem().is(candidate)
                                && menu.getSlot(5).getItem().is(current), "Compatible armor click lost equipment");
                        menu.setCarried(ItemStack.EMPTY);
                    }
                }
                equip(dragon, 0, ModItems.WARDING_EMBLEM.get()); equip(dragon, 1, null);
                h.assertTrue(menu.getSlot(5).mayPlace(new ItemStack(pendant())), "Same-slot upgrade incorrectly conflicts with itself");
                menu.setCarried(new ItemStack(pendant())); menu.clicked(5, 0, ClickType.PICKUP, f.owner);
                h.assertTrue(menu.getSlot(5).getItem().is(pendant()) && menu.getCarried().is(ModItems.WARDING_EMBLEM.get()),
                        "Native same-slot swap lost or duplicated component");
                menu.setCarried(ItemStack.EMPTY); equip(dragon, 0, ModItems.WARDING_EMBLEM.get());
                equip(dragon, 1, ModItems.GUARDIAN_TAG.get());
                h.assertTrue(!menu.getSlot(5).mayPlace(new ItemStack(pendant())), "Replacement ignored owner-protection conflict elsewhere");
                equip(dragon, 0, ModItems.GUARDIAN_TAG.get()); equip(dragon, 1, ModItems.WARDING_EMBLEM.get());
                h.assertTrue(menu.getSlot(5).mayPlace(new ItemStack(pendant())), "Independent armor bonus blocked replacement");
                equip(dragon, 0, pendant()); equip(dragon, 1, null);
                menu.setCarried(new ItemStack(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()));
                menu.clicked(6, 0, ClickType.PICKUP, f.owner);
                h.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(6).getItem().is(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()),
                        "Distinct regeneration group could not accompany pendant");
                equip(dragon, 0, null); equip(dragon, 1, null); menu.removed(f.owner);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_pendant")
    public static void realRecipeEveryPositionConsumesOnceAndEachComponentUnlocksBook(GameTestHelper h) {
        var recipe = (CraftingRecipe) h.getLevel().getRecipeManager().byKey(id("guardian_pendant")).orElseThrow();
        int arrangements = 0;
        for (int size : new int[]{2, 3}) for (int a = 0; a < size * size; a++)
            for (int b = 0; b < size * size; b++) if (a != b) {
                var grid = grid(size); grid.setItem(a, new ItemStack(ModItems.WARDING_EMBLEM.get()));
                grid.setItem(b, new ItemStack(ModItems.GUARDIAN_TAG.get()));
                var found = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, h.getLevel());
                h.assertTrue(found.isPresent() && found.get().getId().equals(recipe.getId()), "Shapeless placement failed");
                var output = found.orElseThrow().assemble(grid, h.getLevel().registryAccess());
                h.assertTrue(output.is(pendant()) && output.getCount() == 1 && output.getMaxStackSize() == 1,
                        "Wrong recipe output/stack size"); arrangements++;
            }
        h.assertTrue(arrangements == 84, "Unexpected placement coverage");
        var bad = grid(2); bad.setItem(0, new ItemStack(ModItems.WARDING_EMBLEM.get()));
        h.assertTrue(!recipe.matches(bad, h.getLevel()), "One component crafted pendant");
        bad.setItem(3, new ItemStack(ModItems.WARDING_EMBLEM.get()));
        h.assertTrue(!recipe.matches(bad, h.getLevel()), "Duplicate emblem crafted pendant");
        bad.setItem(0, new ItemStack(ModItems.GUARDIAN_TAG.get())); bad.setItem(3, new ItemStack(ModItems.GUARDIAN_TAG.get()));
        h.assertTrue(!recipe.matches(bad, h.getLevel()), "Duplicate guardian crafted pendant");
        bad.setItem(3, new ItemStack(ModItems.WARDING_EMBLEM.get())); bad.setItem(1, new ItemStack(Items.NAME_TAG));
        h.assertTrue(!recipe.matches(bad, h.getLevel()), "Extra material accepted");
        bad.setItem(1, ItemStack.EMPTY); bad.setItem(0, new ItemStack(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get()));
        h.assertTrue(!recipe.matches(bad, h.getLevel()), "Different necklace accepted as guardian");
        try (var f = new ConnectedPlayer(h)) {
            for (int size : new int[]{2, 3}) {
                f.player.getInventory().clearContent();
                AbstractContainerMenu menu = size == 2 ? f.player.inventoryMenu : new CraftingMenu(132,
                        f.player.getInventory(), ContainerLevelAccess.create(h.getLevel(), h.absolutePos(BlockPos.ZERO)));
                int last = size * size;
                for (int slot = 1; slot <= last; slot++) menu.getSlot(slot).set(ItemStack.EMPTY);
                menu.getSlot(1).set(new ItemStack(ModItems.WARDING_EMBLEM.get()));
                menu.getSlot(last).set(new ItemStack(ModItems.GUARDIAN_TAG.get()));
                var output = menu.getSlot(0).remove(1);
                h.assertTrue(output.is(pendant()) && output.getCount() == 1, "Native menu produced wrong result");
                menu.getSlot(0).onTake(f.player, output);
                for (int slot = 1; slot <= last; slot++) h.assertTrue(menu.getSlot(slot).getItem().isEmpty(),
                        "Native craft failed to consume precisely both components");
                h.assertTrue(menu.getSlot(0).getItem().isEmpty() && f.player.getInventory().countItem(pendant()) == 0,
                        "Result take duplicated pendant or left another craft");
                menu.removed(f.player);
            }
            var gate = f.player.server.getAdvancements().getAdvancement(id("book/guardian_pendant"));
            h.assertTrue(gate != null && gate.getDisplay() == null && gate.getParent() == null
                    && gate.getRewards() == AdvancementRewards.EMPTY, "Book gate must remain silent and independent");
            for (var material : List.of(ModItems.WARDING_EMBLEM.get(), ModItems.GUARDIAN_TAG.get())) {
                resetDiscovery(f.player);
                f.player.getInventory().setItem(0, new ItemStack(material)); f.player.inventoryMenu.broadcastChanges();
                h.assertTrue(f.player.getAdvancements().getOrStartProgress(gate).isDone()
                        && f.player.getRecipeBook().contains(id("guardian_pendant")), "Sole component did not discover book and recipe");
                f.player.getInventory().clearContent(); f.player.inventoryMenu.broadcastChanges();
                h.assertTrue(f.player.getAdvancements().getOrStartProgress(gate).isDone(), "Material removal relocked book");
            }
            resetDiscovery(f.player); f.player.getInventory().setItem(0, new ItemStack(pendant()));
            f.player.inventoryMenu.broadcastChanges();
            h.assertTrue(!f.player.getAdvancements().getOrStartProgress(gate).isDone(), "Finished pendant bypassed component discovery");
        }
        h.succeed();
    }

    private static void resetDiscovery(ServerPlayer player) {
        player.getInventory().clearContent(); player.inventoryMenu.broadcastChanges();
        player.resetRecipes(List.of(player.server.getRecipeManager().byKey(id("guardian_pendant")).orElseThrow()));
        for (var prefix : List.of("book/", "recipes/misc/")) {
            var a = player.server.getAdvancements().getAdvancement(id(prefix + "guardian_pendant"));
            if (a == null) throw new AssertionError("Missing discovery " + prefix);
            for (var criterion : a.getCriteria().keySet()) player.getAdvancements().revoke(a, criterion);
        }
    }
    private static TransientCraftingContainer grid(int size) {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        }, size, size);
    }
    private static Item pendant() { return ModItems.GUARDIAN_PENDANT.get(); }
    private static ResourceLocation id(String path) { return new ResourceLocation(DragonMaid.MODID, path); }
    private static void equip(EntityDragonBase dragon, int slot, Item item) {
        DragonForms.state(dragon).dragonmaid$getAccessories().setItem(slot, item == null ? ItemStack.EMPTY : new ItemStack(item));
    }
    private static void near(GameTestHelper h, double actual, double expected, String message) {
        h.assertTrue(Math.abs(actual - expected) < 0.0001, message + "; actual=" + actual + ", expected=" + expected);
    }
    private static void assertDamages(GameTestHelper h, EntityDragonBase dragon, DamageSource source, String message) {
        resetDamage(dragon); float before = dragon.getHealth();
        h.assertTrue(dragon.hurt(source, 15) && dragon.getHealth() < before, message + " " + source.getMsgId());
    }
    private static void resetDamage(EntityDragonBase dragon) {
        dragon.invulnerableTime = 0; dragon.hurtTime = 0; dragon.setHealth(dragon.getMaxHealth());
        dragon.setInSittingPose(false); dragon.setCommand(0); dragon.setTarget(null); dragon.setLastHurtByMob(null);
    }
    private static List<EntityType<? extends EntityDragonBase>> species() {
        return List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get(), IafEntityRegistry.LIGHTNING_DRAGON.get());
    }
    private static final class DragonFixture implements AutoCloseable {
        private final GameTestHelper h;
        private final List<EntityDragonBase> dragons = new ArrayList<>();
        private final List<ServerPlayer> players = new ArrayList<>();
        private final ServerPlayer owner, stranger;
        private DragonFixture(GameTestHelper h) { this.h = h; owner = player("PendantOwner"); stranger = player("PendantOther"); }
        private ServerPlayer player(String name) {
            var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), name)); players.add(player);
            var pos = h.absoluteVec(new Vec3(4.5, 0, 4.5)); player.setPos(pos.x, h.getLevel().getMaxBuildHeight() - 24, pos.z);
            player.setGameMode(GameType.SURVIVAL); h.getLevel().addNewPlayer(player); return player;
        }
        private EntityDragonBase dragon(EntityType<? extends EntityDragonBase> type, boolean human) {
            var dragon = type.create(h.getLevel()); dragons.add(dragon);
            dragon.setAgeInDays(60); dragon.growDragon(0); dragon.tame(owner);
            dragon.setNoAi(true); dragon.setNoGravity(true); dragon.setCommand(0);
            dragon.setPos(owner.position().add(1, 0, 0)); dragon.setOnGround(true);
            DragonForms.state(dragon).dragonmaid$setKnowledge(300); DragonForms.state(dragon).dragonmaid$setHumanoid(human);
            h.getLevel().addFreshEntity(dragon); resetDamage(dragon); return dragon;
        }
        @Override public void close() {
            dragons.forEach(Entity::discard);
            players.forEach(p -> h.getLevel().removePlayerImmediately(p, Entity.RemovalReason.DISCARDED));
        }
    }
    private static final class ConnectedPlayer implements AutoCloseable {
        private final ServerPlayer player;
        private final EmbeddedChannel channel;
        private ConnectedPlayer(GameTestHelper h) {
            var uuid = UUID.randomUUID(); player = new ServerPlayer(h.getLevel().getServer(), h.getLevel(),
                    new GameProfile(uuid, "pd-" + uuid.toString().substring(0, 8)));
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(new ChannelInitializer<Channel>() {
                @Override protected void initChannel(Channel ch) { ch.pipeline().addLast("packet_handler", connection); }
            });
            try {
                NetworkHooks.registerServerLoginChannel(connection, new ClientIntentionPacket("gametest", 0, ConnectionProtocol.LOGIN));
                connection.setProtocol(ConnectionProtocol.PLAY); player.server.getPlayerList().placeNewPlayer(connection, player);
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
