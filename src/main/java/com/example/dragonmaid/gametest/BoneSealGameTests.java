package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.BoneSealBonuses;
import com.example.dragonmaid.accessory.BoneSealBonuses.Stat;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.combat.BoneSealCombat;
import com.example.dragonmaid.combat.CompanionDamage;
import com.example.dragonmaid.combat.HumanoidGoal;
import com.example.dragonmaid.combat.TamedDragonResistance;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.citadel.animation.AnimationHandler;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.github.alexthe666.iceandfire.misc.IafDamageRegistry;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class BoneSealGameTests {
    @GameTest(template = "empty", batch = "bone_seal")
    public static void recipeAndAnvilUseTheActualSkullStage(GameTestHelper h) {
        var world = h.getLevel();
        var player = player(h);
        var grid = new TransientCraftingContainer(new AbstractContainerMenu(null, 0) {
            @Override public boolean stillValid(net.minecraft.world.entity.player.Player user) { return true; }
            @Override public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player user, int slot) {
                return ItemStack.EMPTY;
            }
        }, 3, 3);
        var ingredients = List.of(Items.COPPER_INGOT, IafItemRegistry.SILVER_INGOT.get(), Items.GOLD_INGOT,
                IafItemRegistry.DRAGON_BONE.get(), Items.NAME_TAG, IafItemRegistry.DRAGON_BONE.get(),
                IafItemRegistry.SAPPHIRE_GEM.get(), Items.AMETHYST_SHARD, Items.EMERALD);
        for (int slot = 0; slot < ingredients.size(); slot++) grid.setItem(slot, new ItemStack(ingredients.get(slot)));
        var recipe = (CraftingRecipe) world.getRecipeManager().byKey(new ResourceLocation(DragonMaid.MODID, "ancestral_bone_seal")).orElseThrow();
        h.assertTrue(recipe.matches(grid, world), "The nine ingredients do not match the bone seal recipe");
        ItemStack seal = recipe.assemble(grid, world.registryAccess());
        h.assertTrue(seal.is(ModItems.ANCESTRAL_BONE_SEAL.get()) && BoneSealBonuses.read(seal) == BoneSealBonuses.EMPTY,
                "Recipe does not yield a blank seal");
        h.assertTrue(BoneSealBonuses.appearanceStage(seal) == 1, "Blank seal does not use the base icon");
        seal.setHoverName(Component.literal("Named seal"));
        seal.setRepairCost(99);
        for (int stage = 1; stage <= 5; stage++) {
            var menu = new AnvilMenu(1, player.getInventory());
            player.containerMenu = menu;
            player.experienceLevel = stage - 1;
            menu.getSlot(0).set(seal.copy());
            menu.getSlot(1).set(skull(IafItemRegistry.DRAGON_SKULL_FIRE.get(), stage));
            h.assertTrue(menu.getCost() == stage && menu.getSlot(2).hasItem(), "Cost did not equal skull stage " + stage);
            menu.clicked(2, 0, ClickType.PICKUP, player);
            h.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(1).hasItem(), "Upgrade ignored insufficient experience");
            player.experienceLevel++;
            menu.clicked(2, 0, ClickType.PICKUP, player);
            var taken = menu.getCarried();
            var stats = BoneSealBonuses.read(taken);
            h.assertTrue(BoneSealBonuses.appearanceStage(taken) == 1
                    && BoneSealBonuses.appearanceStage(seal) == 1, "A single skull should keep the base icon");
            h.assertTrue(player.experienceLevel == 0 && menu.getSlot(0).getItem().isEmpty() && menu.getSlot(1).getItem().isEmpty()
                    && stats.percent(Stat.FIRE_RESISTANCE) == 2 * stage && stats.percent(Stat.AGAINST_ICE) == 2 * stage
                    && stats.percent(Stat.FIRE_BREATH) == 2 * stage && stats.percent(Stat.MELEE) == stage
                    && "Named seal".equals(taken.getHoverName().getString()), "Wrong stage effects, extraction or skull consumption");
        }
        var invalid = new AnvilMenu(2, player.getInventory());
        invalid.getSlot(0).set(seal.copy());
        invalid.getSlot(1).set(skull(IafItemRegistry.DRAGON_SKULL_FIRE.get(), 6));
        h.assertTrue(!invalid.getSlot(2).hasItem() && invalid.getCost() != 40, "Invalid skull stage was accepted");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "bone_seal")
    public static void mixedSkullsShareCapsAndAnvilRejectsOnlyFullySpentSkulls(GameTestHelper h) {
        var player = player(h);
        ItemStack seal = new ItemStack(ModItems.ANCESTRAL_BONE_SEAL.get());
        var fire = IafItemRegistry.DRAGON_SKULL_FIRE.get();
        var ice = IafItemRegistry.DRAGON_SKULL_ICE.get();
        var lightning = IafItemRegistry.DRAGON_SKULL_LIGHTNING.get();
        for (int i = 0; i < 4; i++) seal = preview(player, seal, fire, 5);
        seal = preview(player, seal, fire, 2);
        h.assertTrue(BoneSealBonuses.appearanceStage(seal) == 1, "A score below one third used the restored icon");
        seal = preview(player, seal, fire, 1);
        h.assertTrue(BoneSealBonuses.appearanceStage(seal) == 2, "Crossing one third did not use the restored icon");
        seal = preview(player, seal, fire, 2);
        var fireCapped = anvil(player, seal, fire, 5);
        h.assertTrue(fireCapped.getCost() == 40 && !fireCapped.getSlot(2).hasItem(), "Fire skull cap not signalled");
        for (int i = 0; i < 4; i++) seal = preview(player, seal, lightning, 5);
        seal = preview(player, seal, lightning, 3);
        h.assertTrue(BoneSealBonuses.appearanceStage(seal) == 2, "A score below two thirds used the awakened icon");
        seal = preview(player, seal, lightning, 1);
        h.assertTrue(BoneSealBonuses.appearanceStage(seal) == 3, "Crossing two thirds did not use the awakened icon");
        seal = preview(player, seal, lightning, 1);
        var mixed = BoneSealBonuses.read(seal);
        h.assertTrue(mixed.percent(Stat.AGAINST_ICE) == 50 && mixed.percent(Stat.AGAINST_FIRE) == 25
                && mixed.percent(Stat.LIGHTNING_RESISTANCE) == 50 && mixed.percent(Stat.LIGHTNING_BREATH) == 50
                && mixed.percent(Stat.BREATH_RECOVERY) == 25, "Mixed skulls missed a shared clamp or blocked other gains");
        for (int i = 0; i < 5; i++) seal = preview(player, seal, ice, 5);
        var reloaded = ItemStack.of(seal.save(new net.minecraft.nbt.CompoundTag()));
        h.assertTrue(BoneSealBonuses.appearanceStage(reloaded) == 3, "Maxed seal did not keep its awakened icon on reload");
        var full = BoneSealBonuses.read(reloaded);
        h.assertTrue(full.values().size() == Stat.values().length && full.percent(Stat.AGAINST_FIRE) == 50
                && full.percent(Stat.ICE_RESISTANCE) == 50 && full.percent(Stat.ICE_BREATH) == 50
                && full.percent(Stat.DAMAGE_REDUCTION) == 25 && full.percent(Stat.MELEE) == 25,
                "Mixed improvements exceeded cap or failed to survive stack serialization");
        player.setGameMode(GameType.CREATIVE);
        for (var skull : List.of(fire, ice, lightning)) {
            var capped = anvil(player, seal, skull, 1);
            capped.clicked(2, 0, ClickType.PICKUP, player);
            h.assertTrue(capped.getCost() == 40 && capped.getCarried().isEmpty() && capped.getSlot(1).hasItem(),
                    "A maxed repeat produced a result or consumed skull");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "bone_seal")
    public static void combatBonusesUseTheDamageTypeAndEnemySpeciesInBothForms(GameTestHelper h) {
        var player = player(h);
        var world = h.getLevel();
        var dragon = IafEntityRegistry.FIRE_DRAGON.get().create(world);
        var fire = IafEntityRegistry.FIRE_DRAGON.get().create(world);
        var ice = IafEntityRegistry.ICE_DRAGON.get().create(world);
        var lightning = IafEntityRegistry.LIGHTNING_DRAGON.get().create(world);
        var ally = IafEntityRegistry.ICE_DRAGON.get().create(world);
        var zombie = EntityType.ZOMBIE.create(world);
        dragon.tame(player);
        ally.tame(player);
        ItemStack seal = preview(player, new ItemStack(ModItems.ANCESTRAL_BONE_SEAL.get()), IafItemRegistry.DRAGON_SKULL_FIRE.get(), 5);
        seal = preview(player, seal, IafItemRegistry.DRAGON_SKULL_ICE.get(), 5);
        seal = preview(player, seal, IafItemRegistry.DRAGON_SKULL_LIGHTNING.get(), 5);
        var accessories = DragonForms.state(dragon).dragonmaid$getAccessories();
        try {
            for (boolean human : new boolean[]{false, true}) {
                DragonForms.state(dragon).dragonmaid$setHumanoid(human);
                accessories.setItem(0, seal);
                h.assertTrue(!DragonAccessories.accepts(seal, dragon), "A duplicate equipped seal was accepted");
                near(h, BoneSealCombat.outgoing(dragon, ice, IafDamageRegistry.causeDragonFireDamage(dragon)), 1.1 * 1.15);
                near(h, BoneSealCombat.outgoing(dragon, ally, IafDamageRegistry.causeDragonFireDamage(dragon)), 1.1);
                near(h, BoneSealCombat.outgoing(dragon, fire, IafDamageRegistry.causeDragonIceDamage(dragon)), 1.1 * 1.15);
                near(h, BoneSealCombat.outgoing(dragon, lightning, IafDamageRegistry.causeDragonLightningDamage(dragon)), 1.1);
                near(h, BoneSealCombat.outgoing(dragon, ice, dragon.damageSources().mobAttack(dragon)), 1.05 * 1.15);
                near(h, BoneSealCombat.outgoing(dragon, zombie, dragon.damageSources().mobAttack(dragon)), 1.05);
                near(h, BoneSealCombat.incoming(dragon, world.damageSources().fall()), .95);
                for (var enemy : List.of(fire, ice, lightning)) {
                    near(h, BoneSealCombat.incoming(dragon, world.damageSources().mobAttack(enemy)), .95 * .90);
                }
                var incoming = new LivingHurtEvent(dragon, IafDamageRegistry.causeDragonIceDamage(ice), 100);
                TamedDragonResistance.hurt(incoming);
                near(h, incoming.getAmount(), 100 * TamedDragonResistance.multiplier(dragon, incoming.getSource()) * .95 * .90);
                var outgoing = new LivingHurtEvent(ice, IafDamageRegistry.causeDragonFireDamage(dragon), 100);
                CompanionDamage.hurt(outgoing);
                near(h, outgoing.getAmount(), 100 * CompanionDamage.multiplier(outgoing.getSource()) * 1.1 * 1.15);
                accessories.setItem(0, ItemStack.EMPTY);
                near(h, BoneSealCombat.outgoing(dragon, ice, IafDamageRegistry.causeDragonFireDamage(dragon)), 1);
                near(h, BoneSealCombat.incoming(dragon, world.damageSources().fall()), 1);
            }
        } finally {
            List.of(dragon, fire, ice, lightning, ally, zombie).forEach(net.minecraft.world.entity.Entity::discard);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "bone_seal")
    public static void recoveryStartsAfterTheNativeShotAndRefillsHumanLightningFaster(GameTestHelper h) throws Exception {
        var dragon = IafEntityRegistry.LIGHTNING_DRAGON.get().create(h.getLevel());
        var player = player(h);
        dragon.tame(player);
        dragon.setAgeInDays(105);
        var seal = new ItemStack(ModItems.ANCESTRAL_BONE_SEAL.get());
        for (int i = 0; i < 5; i++) seal = preview(player, seal, IafItemRegistry.DRAGON_SKULL_LIGHTNING.get(), 5);
        DragonForms.state(dragon).dragonmaid$getAccessories().setItem(0, seal);
        try {
            h.assertTrue(BoneSealCombat.recoveryTicks(dragon, 60) == 48, "Recovery rate was not increased by 25 percent");
            var animation = EntityDragonBase.ANIMATION_FIRECHARGE;
            dragon.setAnimation(animation);
            dragon.setAnimationTick(19);
            AnimationHandler.INSTANCE.updateAnimations(dragon);
            h.assertTrue(dragon.getAnimation() == animation && dragon.getAnimationTick() == 20, "Native release tick was skipped");
            int shortenedEnd = 20 + BoneSealCombat.recoveryTicks(dragon, animation.getDuration() - 20);
            dragon.setAnimationTick(shortenedEnd - 1);
            AnimationHandler.INSTANCE.updateAnimations(dragon);
            h.assertTrue(shortenedEnd < animation.getDuration()
                    && dragon.getAnimation() == EntityDragonBase.NO_ANIMATION, "Native recovery did not finish early");
            DragonForms.state(dragon).dragonmaid$setHumanoid(true);
            var goal = new HumanoidGoal(dragon);
            var reserve = HumanoidGoal.class.getDeclaredField("lightningReserve");
            reserve.setAccessible(true);
            reserve.setInt(goal, 0);
            var recover = HumanoidGoal.class.getDeclaredMethod("recoverLightning");
            recover.setAccessible(true);
            for (int tick = 0; tick < 80; tick++) recover.invoke(goal);
            h.assertTrue(reserve.getInt(goal) == 100, "Exhausted lightning reserve did not refill in 80 ticks");
        } finally {
            dragon.discard();
        }
        h.succeed();
    }

    private static net.minecraftforge.common.util.FakePlayer player(GameTestHelper h) {
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "BoneSealTest"));
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static ItemStack skull(net.minecraft.world.item.Item kind, int stage) {
        var skull = new ItemStack(kind);
        skull.getOrCreateTag().putInt("Stage", stage);
        return skull;
    }

    private static AnvilMenu anvil(net.minecraftforge.common.util.FakePlayer player, ItemStack seal,
            net.minecraft.world.item.Item kind, int stage) {
        var menu = new AnvilMenu(3, player.getInventory());
        player.containerMenu = menu;
        menu.getSlot(0).set(seal);
        menu.getSlot(1).set(skull(kind, stage));
        return menu;
    }

    private static ItemStack preview(net.minecraftforge.common.util.FakePlayer player, ItemStack seal,
            net.minecraft.world.item.Item kind, int stage) {
        var output = anvil(player, seal, kind, stage).getSlot(2).getItem();
        if (output.isEmpty()) throw new IllegalStateException("An expected bone seal upgrade was unavailable");
        return output;
    }

    private static void near(GameTestHelper h, double actual, double expected) {
        h.assertTrue(Math.abs(actual - expected) < .0001, "Expected " + expected + ", got " + actual);
    }
}
