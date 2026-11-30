package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.network.ExecutionConfirmation;
import com.example.dragonmaid.recipe.KaishakuBladeRecipe;
import com.example.dragonmaid.recipe.ModRecipes;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class KaishakuBladeGameTests {
    private static final ResourceLocation RECIPE = new ResourceLocation(DragonMaid.MODID, "kaishaku_blade");
    private static final TagKey<Item> SCALES = TagKey.create(Registries.ITEM,
            new ResourceLocation("iceandfire", "scales/dragon"));

    @GameTest(template = "empty", batch = "kaishaku")
    public static void everyScaleAndTranslatedDiagonal(GameTestHelper h) {
        var recipe = recipe(h);
        List<Item> scales = scales();
        h.assertTrue(scales.size() == 12, "Expected all twelve IAF dragon scale colors");
        int accepted = 0;
        int rejected = 0;
        for (var scale : scales) {
            for (int size : new int[]{2, 3}) {
                var grid = grid(size, size);
                for (int bone = 0; bone < size * size; bone++) {
                    for (int skin = 0; skin < size * size; skin++) {
                        if (bone == skin) continue;
                        grid.clearContent();
                        grid.setItem(bone, new ItemStack(IafItemRegistry.DRAGON_BONE.get()));
                        grid.setItem(skin, new ItemStack(scale));
                        boolean expected = bone % size == skin % size + 1 && bone / size == skin / size - 1;
                        h.assertTrue(recipe.matches(grid, h.getLevel()) == expected,
                                "Incorrect diagonal for " + scale + " grid=" + size + " bone=" + bone + " scale=" + skin);
                        if (expected) {
                            accepted++;
                            var found = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, h.getLevel());
                            h.assertTrue(found.isPresent() && found.get().getId().equals(RECIPE), "Recipe manager selected another recipe");
                        } else rejected++;
                    }
                }
            }
        }
        h.assertTrue(accepted == 60 && rejected == 948, "Exhaustive placement coverage changed");
        System.out.println("KAISHAKU placement accepted=" + accepted + " rejected=" + rejected + " colors=" + scales.size());
        h.succeed();
    }

    @GameTest(template = "empty", batch = "kaishaku")
    public static void recipeSyncAndRealCraftingConsumption(GameTestHelper h) {
        var recipe = recipe(h);
        var grid = grid(3, 3);
        Item scale = scales().get(0);
        grid.setItem(1, new ItemStack(IafItemRegistry.DRAGON_BONE.get(), 3));
        grid.setItem(3, new ItemStack(scale, 3));
        h.assertTrue(recipe.matches(grid, h.getLevel()), "Stacked ingredients cannot craft");
        grid.setItem(8, new ItemStack(Items.DIRT));
        h.assertTrue(!recipe.matches(grid, h.getLevel()), "Extra ingredient accepted");
        grid.setItem(8, ItemStack.EMPTY);
        grid.setItem(1, new ItemStack(Items.BONE));
        h.assertTrue(!recipe.matches(grid, h.getLevel()), "Ordinary bone accepted");
        grid.setItem(1, new ItemStack(IafItemRegistry.DRAGON_BONE.get()));
        grid.setItem(3, new ItemStack(Items.SCUTE));
        h.assertTrue(!recipe.matches(grid, h.getLevel()), "Non-dragon scale accepted");
        h.assertTrue(!recipe.canCraftInDimensions(1, 3) && !recipe.canCraftInDimensions(3, 1)
                && recipe.canCraftInDimensions(2, 2), "Incorrect recipe dimensions");

        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ModRecipes.KAISHAKU_BLADE.get().toNetwork(buffer, recipe);
            var decoded = ModRecipes.KAISHAKU_BLADE.get().fromNetwork(RECIPE, buffer);
            h.assertTrue(decoded.getSerializer() == ModRecipes.KAISHAKU_BLADE.get()
                    && decoded.getWidth() == 2 && decoded.getHeight() == 2, "Recipe sync lost type/shape");
            grid.clearContent();
            grid.setItem(5, new ItemStack(IafItemRegistry.DRAGON_BONE.get()));
            grid.setItem(7, new ItemStack(scale));
            h.assertTrue(decoded.matches(grid, h.getLevel()), "Network recipe lost translated match");
            grid.clearContent();
            grid.setItem(3, new ItemStack(IafItemRegistry.DRAGON_BONE.get()));
            grid.setItem(7, new ItemStack(scale));
            h.assertTrue(!decoded.matches(grid, h.getLevel()), "Network recipe accepts mirrored diagonal");
            h.assertTrue(decoded.assemble(grid, h.getLevel().registryAccess()).is(ModItems.KAISHAKU_BLADE.get())
                    && decoded.getResultItem(h.getLevel().registryAccess()).getCount() == 1, "Wrong crafting output");
        } finally {
            buffer.release();
        }

        var player = owner(h, "BladeCraft");
        try {
            var menu = new CraftingMenu(1, player.getInventory(),
                    ContainerLevelAccess.create(h.getLevel(), h.absolutePos(BlockPos.ZERO)));
            menu.getSlot(2).set(new ItemStack(IafItemRegistry.DRAGON_BONE.get(), 3));
            menu.getSlot(4).set(new ItemStack(scale, 3));
            var result = menu.getSlot(0).remove(1);
            h.assertTrue(result.is(ModItems.KAISHAKU_BLADE.get()) && result.getCount() == 1, "Crafting table did not produce blade");
            menu.getSlot(0).onTake(player, result);
            h.assertTrue(menu.getSlot(2).getItem().getCount() == 2 && menu.getSlot(4).getItem().getCount() == 2,
                    "Crafting did not consume exactly one bone and one scale");
            h.assertTrue(h.getLevel().getServer().getAdvancements().getAdvancement(
                    new ResourceLocation(DragonMaid.MODID, "recipes/misc/kaishaku_blade")) != null,
                    "Recipe discovery advancement did not load");
        } finally {
            h.getLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "kaishaku")
    public static void bladeHasOnlyUtilityProperties(GameTestHelper h) {
        var blade = new ItemStack(ModItems.KAISHAKU_BLADE.get());
        h.assertTrue(!(blade.getItem() instanceof SwordItem) && blade.getMaxDamage() == 0
                && !blade.isDamageableItem(), "Blade has weapon tier or durability");
        for (var slot : EquipmentSlot.values())
            h.assertTrue(blade.getAttributeModifiers(slot).isEmpty(), "Blade adds equipment/weapon attributes");
        h.assertTrue(blade.is(HumanoidLife.EXECUTION_TOOLS), "Formal blade missing from execution tools");
        h.assertTrue(!new ItemStack(Items.NETHERITE_SWORD).is(HumanoidLife.EXECUTION_TOOLS),
                "Netherite sword still permits execution");
        h.assertTrue(new ItemStack(ModItems.TEST_EXECUTION_BLADE.get()).is(HumanoidLife.EXECUTION_TOOLS),
                "Hidden legacy blade lost compatibility");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "kaishaku")
    public static void ownerConfirmationInBothForms(GameTestHelper h) throws ReflectiveOperationException {
        var owner = owner(h, "BladeOwner");
        var stranger = owner(h, "BladeStranger");
        try {
            for (var type : List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get(),
                    IafEntityRegistry.LIGHTNING_DRAGON.get())) {
                for (boolean human : new boolean[]{false, true}) {
                    var dragon = type.create(h.getLevel());
                    dragon.setAgeInDays(60);
                    dragon.growDragon(0);
                    dragon.tame(owner);
                    dragon.setNoAi(true);
                    dragon.setCustomName(Component.literal("Blade confirmation"));
                    dragon.setPos(owner.position().add(2, 0, 0));
                    var state = DragonForms.state(dragon);
                    state.dragonmaid$setLifeTracked(true);
                    state.dragonmaid$setHumanoid(human);
                    state.dragonmaid$setKnowledge(425);
                    state.dragonmaid$getAccessories().setItem(0, new ItemStack(ModItems.GUARDIAN_TAG.get()));
                    h.getLevel().addFreshEntity(dragon);
                    try {
                        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.KAISHAKU_BLADE.get()));
                        ExecutionConfirmation.request(owner, dragon);
                        h.assertTrue(pending().get(owner) == null, "Healthy dragon accepted execution request");
                        dragon.setHealth(0);
                        h.assertTrue(!HumanoidLife.isInjured(dragon), "Uninjured zero-health fixture is injured");
                        ExecutionConfirmation.request(owner, dragon);
                        h.assertTrue(pending().get(owner) == null && !state.dragonmaid$isExecuted(),
                                "Zero health without injury acquired execution token");
                        dragon.setModelDead(true);
                        dragon.setHealth(0);
                        h.assertTrue(HumanoidLife.isInjured(dragon), "Injury fixture is not tracked");
                        dragon.setHealth(1.0F);
                        ExecutionConfirmation.request(owner, dragon);
                        h.assertTrue(pending().get(owner) == null && !state.dragonmaid$isExecuted(),
                                "Injured dragon with positive health acquired execution token");
                        dragon.interactAt(owner, Vec3.ZERO, InteractionHand.MAIN_HAND);
                        h.assertTrue(pending().get(owner) == null && !state.dragonmaid$isExecuted(),
                                "Right-click opened execution on injured dragon with positive health");
                        dragon.setHealth(Float.MIN_VALUE);
                        ExecutionConfirmation.request(owner, dragon);
                        h.assertTrue(pending().get(owner) == null && !state.dragonmaid$isExecuted(),
                                "Even the smallest positive health must block execution");
                        dragon.setHealth(0);
                        ExecutionConfirmation.request(owner, dragon);
                        UUID healed = token(owner);
                        dragon.setHealth(1.0F);
                        ExecutionConfirmation.respond(owner, healed, true);
                        h.assertTrue(pending().get(owner) == null && !state.dragonmaid$isExecuted()
                                        && HumanoidLife.isInjured(dragon) && dragon.getHealth() == 1.0F
                                        && dragon.getAgeInDays() == 60 && state.dragonmaid$getKnowledge() == 425
                                        && state.dragonmaid$isHumanoid() == human && dragon.isOwnedBy(owner)
                                        && dragon.getName().getString().equals("Blade confirmation")
                                        && state.dragonmaid$getAccessories().getItem(0).is(ModItems.GUARDIAN_TAG.get()),
                                "Healing after prompt failed revalidation or changed dragon data");
                        dragon.setHealth(0);
                        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_SWORD));
                        ExecutionConfirmation.request(owner, dragon);
                        h.assertTrue(pending().get(owner) == null, "Netherite sword acquired execution token");
                        dragon.interactAt(owner, Vec3.ZERO, InteractionHand.MAIN_HAND);
                        h.assertTrue(pending().get(owner) == null && !state.dragonmaid$isExecuted()
                                && dragon.getDeathStage() == 0, "Netherite sword click executed or harvested injured dragon");
                        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.KAISHAKU_BLADE.get()));
                        dragon.interactAt(owner, Vec3.ZERO, InteractionHand.MAIN_HAND);
                        UUID cancel = token(owner);
                        h.assertTrue(!state.dragonmaid$isExecuted() && dragon.getDeathStage() == 0, "Right-click executed/harvested before confirmation");
                        ExecutionConfirmation.respond(owner, cancel, false);
                        h.assertTrue(!state.dragonmaid$isExecuted() && pending().get(owner) == null, "Cancel killed dragon or retained token");
                        ExecutionConfirmation.request(owner, dragon);
                        UUID changedItem = token(owner);
                        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_SWORD));
                        ExecutionConfirmation.respond(owner, changedItem, true);
                        h.assertTrue(!state.dragonmaid$isExecuted(), "Changed hand bypassed server revalidation");
                        stranger.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.KAISHAKU_BLADE.get()));
                        ExecutionConfirmation.request(stranger, dragon);
                        h.assertTrue(pending().get(stranger) == null, "Stranger acquired execution token");
                        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.KAISHAKU_BLADE.get()));
                        owner.setGameMode(GameType.SPECTATOR);
                        ExecutionConfirmation.request(owner, dragon);
                        h.assertTrue(pending().get(owner) == null, "Spectator acquired execution token");
                        owner.setGameMode(GameType.SURVIVAL);
                        ExecutionConfirmation.request(owner, dragon);
                        UUID confirm = token(owner);
                        ExecutionConfirmation.respond(owner, UUID.randomUUID(), true);
                        h.assertTrue(!state.dragonmaid$isExecuted() && pending().get(owner) != null, "Invalid token executed dragon");
                        ExecutionConfirmation.respond(owner, confirm, true);
                        h.assertTrue(state.dragonmaid$isExecuted() && !HumanoidLife.isInjured(dragon)
                                && dragon.getHealth() == 0 && !dragon.isBreathingFire() && pending().get(owner) == null,
                                "Valid owner confirmation failed or retained token");
                    } finally {
                        pending().remove(owner);
                        pending().remove(stranger);
                        dragon.discard();
                    }
                }
            }
            System.out.println("KAISHAKU confirmation species=3 forms=2 cancel/revalidate/stranger/spectator/token/confirm=passed");
        } finally {
            h.getLevel().removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
            h.getLevel().removePlayerImmediately(stranger, Entity.RemovalReason.DISCARDED);
        }
        h.succeed();
    }

    private static KaishakuBladeRecipe recipe(GameTestHelper h) {
        return (KaishakuBladeRecipe) h.getLevel().getRecipeManager().byKey(RECIPE).orElseThrow();
    }

    private static List<Item> scales() {
        var items = new ArrayList<Item>();
        for (var entry : BuiltInRegistries.ITEM.getTagOrEmpty(SCALES)) items.add(entry.value());
        return items;
    }

    private static TransientCraftingContainer grid(int width, int height) {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        }, width, height);
    }

    private static ServerPlayer owner(GameTestHelper h, String name) {
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), name));
        player.setPos(h.absoluteVec(new Vec3(4.5, 20, 4.5)));
        player.setGameMode(GameType.SURVIVAL);
        h.getLevel().addNewPlayer(player);
        return player;
    }

    private static Map<?, ?> pending() throws ReflectiveOperationException {
        var field = ExecutionConfirmation.class.getDeclaredField("PENDING");
        field.setAccessible(true);
        return (Map<?, ?>) field.get(null);
    }

    private static UUID token(ServerPlayer player) throws ReflectiveOperationException {
        Object pending = pending().get(player);
        if (pending == null) throw new IllegalStateException("No server-issued confirmation token");
        var field = pending.getClass().getDeclaredField("token");
        field.setAccessible(true);
        return (UUID) field.get(pending);
    }
}
