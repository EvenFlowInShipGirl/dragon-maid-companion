package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.mixin.DragonCommandAccessor;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonPart;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class BuckthornDragonMealGameTests {
    @GameTest(template = "empty", batch = "buckthorn_bait")
    public static void craftsWithMixedDragonMealMeatsOrWithPreparedDragonMeal(GameTestHelper h) {
        var grid = new TransientCraftingContainer(new AbstractContainerMenu(null, 0) {
            @Override public boolean stillValid(Player player) { return true; }
            @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
        }, 3, 3);
        var world = h.getLevel();
        var meat = (CraftingRecipe) world.getRecipeManager()
                .byKey(new ResourceLocation(DragonMaid.MODID, "wild_dragon_trial_bait")).orElseThrow();
        var prepared = (CraftingRecipe) world.getRecipeManager()
                .byKey(new ResourceLocation(DragonMaid.MODID, "wild_dragon_trial_bait_from_dragon_meal")).orElseThrow();

        var mixedIngredients = List.of(Items.BEEF, Items.COOKED_CHICKEN, Items.MUTTON,
                Items.COOKED_PORKCHOP, Items.ENCHANTED_GOLDEN_APPLE, Items.CHICKEN,
                Items.PORKCHOP, Items.GOLDEN_CARROT, Items.COOKED_BEEF);
        for (int slot = 0; slot < grid.getContainerSize(); slot++)
            grid.setItem(slot, new ItemStack(mixedIngredients.get(slot)));
        h.assertTrue(meat.matches(grid, world), "The meat recipe rejected a mix of Ice and Fire dragon meal meats");
        var rawResult = meat.assemble(grid, world.registryAccess());
        h.assertTrue(rawResult.is(ModItems.BUCKTHORN_DRAGON_MEAL.get()) && rawResult.getCount() == 1, "Wrong meat recipe yield");
        grid.setItem(4, new ItemStack(Items.NETHER_STAR));
        h.assertFalse(meat.matches(grid, world), "The meat recipe still accepted a Nether Star");
        grid.setItem(4, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
        grid.setItem(1, new ItemStack(Items.GOLDEN_APPLE));
        h.assertFalse(meat.matches(grid, world), "The meat recipe still accepted a golden apple in the top row");

        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            grid.setItem(slot, new ItemStack(IafItemRegistry.DRAGON_MEAL.get()));
        }
        grid.setItem(1, new ItemStack(Items.GOLDEN_APPLE));
        grid.setItem(7, new ItemStack(Items.GOLDEN_CARROT));
        h.assertTrue(prepared.matches(grid, world), "The dragon meal recipe rejected seven dragon meals and two gold foods");
        var preparedResult = prepared.assemble(grid, world.registryAccess());
        h.assertTrue(preparedResult.is(ModItems.BUCKTHORN_DRAGON_MEAL.get()) && preparedResult.getCount() == 1,
                "Wrong dragon meal recipe yield");
        grid.setItem(0, new ItemStack(IafItemRegistry.SICKLY_DRAGON_MEAL.get()));
        h.assertFalse(prepared.matches(grid, world), "The dragon meal recipe accepted sickly dragon meal");
        grid.setItem(0, new ItemStack(IafItemRegistry.DRAGON_MEAL.get()));
        grid.setItem(4, new ItemStack(Items.NETHER_STAR));
        h.assertFalse(prepared.matches(grid, world), "The old Nether Star grid still matched the dragon meal recipe");
        grid.setItem(4, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
        h.assertFalse(prepared.matches(grid, world), "The dragon meal recipe accepted an enchanted apple instead of the center meal");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "buckthorn_bait")
    public static void growsTheSameWildDragonThroughTheNativeInteraction(GameTestHelper h) {
        var dragon = dragon(h);
        var player = player(h);
        var celebration = new FeedCelebration();
        MinecraftForge.EVENT_BUS.register(celebration);
        try {
            int age = 60 * 24_000 + 1_200;
            dragon.setAgeInTicks(age);
            var access = (DragonCommandAccessor) dragon;
            access.dragonmaid$refreshCommandAttributes();
            dragon.refreshDimensions();
            dragon.updateParts();
            dragon.setInSittingPose(true);
            dragon.setHunger(20);
            dragon.setHealth(20);
            float oldMaximum = dragon.getMaxHealth();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.BUCKTHORN_DRAGON_MEAL.get(), 3));

            h.assertTrue(dragon.mobInteract(player, InteractionHand.MAIN_HAND).consumesAction(),
                    "Native body interaction did not feed");
            h.assertTrue(dragon.getDragonStage() == 4 && dragon.getAgeInTicks() == age + 25 * 24_000,
                    "First meal did not add a true stage and preserve partial day");
            h.assertTrue(!dragon.isSleeping() && dragon.isAgingDisabled() && !dragon.isTame()
                    && dragon.getOwnerUUID() == null && dragon.getMaxHealth() > oldMaximum && dragon.getHunger() == 40,
                    "Wake, attributes, wild state or native feeding hunger changed incorrectly");
            float expected = Math.min(dragon.getMaxHealth(), 20 + dragon.getMaxHealth() * .75F);
            h.assertTrue(Math.abs(dragon.getHealth() - expected) < .01F, "Healing did not use the new maximum");
            var regen = dragon.getEffect(MobEffects.REGENERATION);
            var absorption = dragon.getEffect(MobEffects.ABSORPTION);
            var resistance = dragon.getEffect(MobEffects.DAMAGE_RESISTANCE);
            var fireResistance = dragon.getEffect(MobEffects.FIRE_RESISTANCE);
            h.assertTrue(regen != null && regen.getAmplifier() == 1 && regen.getDuration() == 400
                    && absorption != null && absorption.getAmplifier() == 3 && absorption.getDuration() == 2400
                    && resistance != null && resistance.getAmplifier() == 0 && resistance.getDuration() == 6000
                    && fireResistance != null && fireResistance.getAmplifier() == 0 && fireResistance.getDuration() == 6000,
                    "The enchanted golden apple effects did not transfer");
            var wing = new EntityDragonPart(dragon, 1, 120, .4F, .3F, .3F, 1);
            wing.setParent(dragon);
            h.assertTrue(wing.interact(player, InteractionHand.MAIN_HAND).consumesAction(),
                    "Native multipart interaction did not forward the feed");
            h.assertTrue(dragon.getDragonStage() == 5 && player.getMainHandItem().getCount() == 1,
                    "Exactly two meals should take a stage-three dragon to stage five");
            h.assertTrue(!dragon.mobInteract(player, InteractionHand.MAIN_HAND).consumesAction()
                    && dragon.getAgeInTicks() == age + 50 * 24_000 && player.getMainHandItem().getCount() == 1,
                    "A stage-five dragon consumed a third meal");
            h.assertTrue(celebration.totems == 2 && celebration.chimes == 2,
                    "The special sounds must play once for each successful meal, including multipart interaction");
            h.succeed();
        } finally {
            MinecraftForge.EVENT_BUS.unregister(celebration);
            dragon.discard();
        }
    }

    public static final class FeedCelebration {
        private int totems, chimes;

        @SubscribeEvent
        public void onSound(PlayLevelSoundEvent.AtPosition event) {
            if (event.getSound() == null) return;
            if (event.getSound().value() == SoundEvents.TOTEM_USE) totems++;
            if (event.getSound().value() == SoundEvents.AMETHYST_BLOCK_CHIME) chimes++;
        }
    }

    @GameTest(template = "empty", batch = "buckthorn_bait")
    public static void unsuitableTargetsDoNotConsumeTheMealOrHarvestTheCorpse(GameTestHelper h) {
        var dragon = dragon(h);
        var player = player(h);
        try {
            dragon.setAgeInDays(60);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.BUCKTHORN_DRAGON_MEAL.get(), 2));
            int age = dragon.getAgeInTicks();
            dragon.tame(player);
            h.assertTrue(!dragon.mobInteract(player, InteractionHand.MAIN_HAND).consumesAction(),
                    "The tamed dragon consumed the meal");
            dragon.setTame(false);
            dragon.setOwnerUUID(null);
            dragon.setModelDead(true);
            int deathStage = dragon.getDeathStage();
            dragon.interactAt(player, Vec3.ZERO, InteractionHand.MAIN_HAND);
            dragon.mobInteract(player, InteractionHand.MAIN_HAND);
            h.assertTrue(dragon.getAgeInTicks() == age && player.getMainHandItem().getCount() == 2
                    && dragon.getDeathStage() == deathStage, "Rejected interactions modified state");
            h.succeed();
        } finally {
            dragon.discard();
        }
    }

    @GameTest(template = "empty", batch = "buckthorn_bait")
    public static void usesNativeHandSelectionAndPreservesRegularDragonMeal(GameTestHelper h) {
        var dragon = dragon(h);
        var player = player(h);
        player.setPos(dragon.position());
        h.getLevel().addNewPlayer(player);
        try {
            dragon.setAgeInTicks(0);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.BUCKTHORN_DRAGON_MEAL.get(), 2));
            h.assertTrue(dragon.mobInteract(player, InteractionHand.OFF_HAND).consumesAction()
                    && dragon.getAgeInDays() == 25 && player.getOffhandItem().getCount() == 1,
                    "An empty main hand did not allow native offhand feeding");
            dragon.tame(player);
            dragon.setAgingDisabled(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(IafItemRegistry.DRAGON_MEAL.get(), 2));
            var result = dragon.mobInteract(player, InteractionHand.MAIN_HAND);
            h.assertTrue(result.consumesAction()
                    && dragon.getAgeInDays() == 26 && dragon.isOwnedBy(player)
                    && player.getMainHandItem().getCount() == 1 && player.getOffhandItem().getCount() == 1,
                    "Ordinary dragon meal: result=" + result + ", age=" + dragon.getAgeInDays()
                            + ", owner=" + dragon.isOwnedBy(player) + ", agingDisabled=" + dragon.isAgingDisabled()
                            + ", main/off counts=" + player.getMainHandItem().getCount() + "/" + player.getOffhandItem().getCount());
            h.succeed();
        } finally {
            dragon.discard();
            h.getLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
        }
    }

    private static EntityDragonBase dragon(GameTestHelper h) {
        var dragon = IafEntityRegistry.FIRE_DRAGON.get().create(h.getLevel());
        dragon.setPos(h.absoluteVec(new Vec3(3, 5, 3)));
        dragon.setNoAi(true);
        dragon.setAgingDisabled(true);
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }

    private static FakePlayer player(GameTestHelper h) {
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "BuckthornTest"));
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }
}
