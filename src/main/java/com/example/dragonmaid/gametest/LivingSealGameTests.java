package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.BoneSealBonuses;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.LivingSealImprint;
import com.example.dragonmaid.combat.LivingSealCombat;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.BoneSealAnvil;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class LivingSealGameTests {
    @GameTest(template = "empty", batch = "living_seal")
    public static void inheritsAndUnlocks(GameTestHelper h) {
        var level = h.getLevel();
        var grid = new TransientCraftingContainer(new AbstractContainerMenu(null, 0) {
            @Override public boolean stillValid(net.minecraft.world.entity.player.Player player) { return true; }
            @Override public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player player, int slot) {
                return ItemStack.EMPTY;
            }
        }, 3, 3);
        ItemStack original = new ItemStack(ModItems.ANCESTRAL_BONE_SEAL.get());
        BoneSealBonuses.read(original).applyUpgrade(original, BoneSealBonuses.Skull.FIRE, 5);
        List<ItemStack> ingredients = List.of(stack("amphithere_feather"), stack("hippogryph_talon"),
                stack("stymphalian_bird_feather"), stack("cyclops_eye"), original, stack("cockatrice_eye"),
                stack("troll_tusk"), stack("hydra_fang"), stack("sea_serpent_fang"));
        for (int i = 0; i < ingredients.size(); i++) grid.setItem(i, ingredients.get(i));
        var recipe = (CraftingRecipe) level.getRecipeManager()
                .byKey(new ResourceLocation(DragonMaid.MODID, "living_bone_seal")).orElseThrow();
        h.assertTrue(recipe.matches(grid, level), "Ring recipe did not match");
        ItemStack seal = recipe.assemble(grid, level.registryAccess());
        h.assertTrue(seal.is(ModItems.LIVING_MEMORY_SEAL.get()), "Ring recipe yielded the wrong item");
        h.assertTrue(BoneSealBonuses.read(original).values().equals(BoneSealBonuses.read(seal).values()),
                "Upgrading lost the original skull bonuses");
        FakePlayer player = player(h);
        var skullIds = List.of("cyclops", "troll", "hydra", "cockatrice", "seaserpent", "hippogryph",
                "amphithere", "stymphalian");
        for (int i = 0; i < skullIds.size(); i++) {
            int cost = 5 + i;
            player.experienceLevel = cost;
            var anvil = new AnvilMenu(1, player.getInventory());
            player.containerMenu = anvil;
            anvil.getSlot(0).set(seal.copy());
            anvil.getSlot(1).set(stack(skullIds.get(i) + "_skull"));
            h.assertTrue(anvil.getCost() == cost && anvil.getSlot(2).hasItem(), "Incorrect fee for skull " + i);
            int stage = i < 2 ? 1 : i < 5 ? 2 : 3;
            h.assertTrue(LivingSealImprint.appearanceStage(anvil.getSlot(2).getItem()) == stage, "Incorrect icon stage");
            h.assertTrue(!LivingSealImprint.values()[i].unlocked(seal), "Preview mutated input");
            anvil.clicked(2, 0, ClickType.PICKUP, player);
            seal = anvil.getCarried();
            h.assertTrue(player.experienceLevel == 0 && !anvil.getSlot(1).hasItem()
                    && LivingSealImprint.values()[i].unlocked(seal), "Taking anvil output did not commit enhancement");
        }
        var reloaded = ItemStack.of(seal.save(new CompoundTag()));
        reloaded.getOrCreateTagElement("DragonMaidLivingSeal").putString("Active", "troll");
        h.assertTrue(LivingSealImprint.unlockedCount(reloaded) == 8, "Legacy selector hid other imprints");
        var duplicate = new AnvilMenu(2, player.getInventory());
        duplicate.getSlot(0).set(reloaded);
        duplicate.getSlot(1).set(stack("troll_skull"));
        h.assertTrue(!duplicate.getSlot(2).hasItem(), "Repeat skull produced an output");

        var ender = new ItemStack(ModItems.OLD_WORLD_ENDER_SEAL.get());
        LivingSealImprint.HYDRA.unlock(ender);
        var transformed = new AnvilMenu(3, player.getInventory());
        transformed.getSlot(0).set(ender);
        transformed.getSlot(1).set(stack("troll_skull"));
        h.assertTrue(transformed.getCost() == 6 && transformed.getSlot(2).getItem().is(ModItems.OLD_WORLD_ENDER_SEAL.get())
                && LivingSealImprint.unlockedCount(transformed.getSlot(2).getItem()) == 2,
                "The transformed seal did not allow an additional imprint at the inherited price");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "living_seal")
    public static void finalSealAcceptsDragonSkullsAgain(GameTestHelper h) {
        ItemStack seal = new ItemStack(ModItems.OLD_WORLD_ENDER_SEAL.get());
        BoneSealBonuses.read(seal).applyUpgrade(seal, BoneSealBonuses.Skull.FIRE, 5);
        LivingSealImprint.HYDRA.unlock(seal);
        FakePlayer player = player(h);
        var anvil = new AnvilMenu(1, player.getInventory());
        player.containerMenu = anvil;

        var skulls = List.of("dragon_skull_fire", "dragon_skull_ice", "dragon_skull_lightning");
        var types = BoneSealBonuses.Skull.values();
        for (int i = 0; i < skulls.size(); i++) {
            int stage = i + 3;
            ItemStack material = stack(skulls.get(i));
            material.getOrCreateTag().putInt("Stage", stage);
            material.setCount(2);
            ItemStack oldSeal = seal.copy();
            var expected = BoneSealBonuses.read(seal);
            ItemStack expectedSeal = seal.copy();
            expected.applyUpgrade(expectedSeal, types[i], stage);

            player.experienceLevel = stage;
            anvil.getSlot(0).set(seal);
            anvil.getSlot(1).set(material);
            ItemStack preview = anvil.getSlot(2).getItem();
            h.assertTrue(anvil.getCost() == stage && ItemStack.matches(preview, expectedSeal),
                    "The final seal did not preview the matching dragon skull upgrade");
            h.assertTrue(ItemStack.matches(seal, oldSeal), "The preview modified the original seal");
            anvil.clicked(2, 0, ClickType.PICKUP, player);
            seal = anvil.getCarried();
            h.assertTrue(ItemStack.matches(seal, expectedSeal) && LivingSealImprint.HYDRA.unlocked(seal)
                            && player.experienceLevel == 0 && anvil.getSlot(1).getItem().getCount() == 1,
                    "Taking the final seal did not preserve the imprint or consume exactly one skull");
            anvil.setCarried(ItemStack.EMPTY);
        }

        ItemStack fireSkull = stack("dragon_skull_fire");
        fireSkull.getOrCreateTag().putInt("Stage", 5);
        for (int i = 0; i < 5; i++)
            BoneSealBonuses.read(seal).applyUpgrade(seal, BoneSealBonuses.Skull.FIRE, 5);
        anvil.getSlot(0).set(seal);
        anvil.getSlot(1).set(fireSkull);
        h.assertTrue(anvil.getCost() == BoneSealAnvil.TOO_EXPENSIVE && !anvil.getSlot(2).hasItem(),
                "A fully capped skull did not show the existing too expensive result");

        anvil.getSlot(0).set(new ItemStack(ModItems.LIVING_MEMORY_SEAL.get()));
        h.assertTrue(!anvil.getSlot(2).hasItem() && anvil.getCost() != BoneSealAnvil.TOO_EXPENSIVE,
                "The intermediate seal accepted a dragon skull");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "living_seal")
    public static void rhythmGroupsHitsAndFlightUsesTheWornImprint(GameTestHelper h) {
        var dragon = dragon(h);
        var target = EntityType.ZOMBIE.create(h.getLevel());
        equip(dragon, LivingSealImprint.STYMPHALIAN);
        var source = h.getLevel().damageSources().mobAttack(dragon);
        var first = LivingSealCombat.beginAttack(dragon);
        for (int i = 0; i < 3; i++) {
            LivingSealCombat.hit(dragon, first, () -> {
                near(h, amount(target, source, 10), 10);
                LivingSealCombat.afterMitigation(new LivingDamageEvent(target, source, 8));
                return true;
            });
        }
        LivingSealCombat.beginAttack(dragon); // A miss gives no stack.
        var next = LivingSealCombat.beginAttack(dragon);
        LivingSealCombat.hit(dragon, next, () -> {
            near(h, amount(target, source, 10), 10.8);
            return true;
        });
        dragon.setFlying(true);
        var dragonState = DragonForms.state(dragon);
        dragonState.dragonmaid$setBladeMotion(14, 0x155555);
        double speed = dragon.getFlightSpeedModifier();
        equip(dragon, LivingSealImprint.AMPHITHERE);
        h.assertTrue(dragonState.dragonmaid$hasSealSwiftness() && dragonState.dragonmaid$getAction() == 14
                && dragonState.dragonmaid$getMeleeMotion() == 0x155555, "Swift flight modified an existing action field");
        dragonState.dragonmaid$setBladeMotion(9, 0x155554);
        h.assertTrue(dragonState.dragonmaid$hasSealSwiftness() && dragonState.dragonmaid$getAction() == 9
                && dragonState.dragonmaid$getMeleeMotion() == 0x155554, "Starting an animation cleared the flight flag");
        near(h, dragon.getFlightSpeedModifier(), speed * 1.2);
        dragon.setFlying(false);
        h.assertTrue(!DragonAccessories.accepts(new ItemStack(ModItems.ANCESTRAL_BONE_SEAL.get()), dragon),
                "Both seals could be equipped together");
        dragon.discard();
        target.discard();
        h.succeed();
    }

    @GameTest(template = "empty", batch = "living_seal")
    public static void projectileAndRetaliationRules(GameTestHelper h) {
        var dragon = dragon(h);
        var archer = EntityType.SKELETON.create(h.getLevel());
        var other = EntityType.ZOMBIE.create(h.getLevel());
        Arrow arrow = new Arrow(h.getLevel(), archer);
        var shot = h.getLevel().damageSources().arrow(arrow, archer);
        equip(dragon, LivingSealImprint.TROLL, LivingSealImprint.CYCLOPS, LivingSealImprint.COCKATRICE,
                LivingSealImprint.HYDRA);
        near(h, amount(dragon, shot, 10), 7);
        near(h, amount(dragon, h.getLevel().damageSources().explosion(arrow, archer), 10), 10);
        dragon.setHealth(dragon.getMaxHealth() - 15);
        float before = dragon.getHealth();
        LivingSealCombat.afterMitigation(new LivingDamageEvent(dragon, shot, 0));
        h.assertTrue(!archer.hasEffect(MobEffects.WEAKNESS) && !archer.hasEffect(MobEffects.WITHER),
                "No health loss still retaliated");
        LivingSealCombat.afterMitigation(new LivingDamageEvent(dragon, shot, 2));
        h.assertTrue(archer.getEffect(MobEffects.WEAKNESS) != null
                && archer.getEffect(MobEffects.WEAKNESS).getAmplifier() == 2
                && archer.getEffect(MobEffects.WEAKNESS).getDuration() == 100, "Wrong weakness or recipient");
        LivingSealCombat.afterMitigation(new LivingDamageEvent(dragon, h.getLevel().damageSources().mobAttack(other), 2));
        h.assertTrue(other.hasEffect(MobEffects.WEAKNESS) && other.hasEffect(MobEffects.WITHER),
                "A different attacker inherited the archer's cooldown");
        h.assertTrue(archer.getEffect(MobEffects.WITHER) != null
                && archer.getEffect(MobEffects.WITHER).getAmplifier() == 2, "Both retaliation effects must apply to the same hit");
        for (int i = 0; i < 20; i++) LivingSealCombat.tick(new LivingEvent.LivingTickEvent(dragon));
        near(h, dragon.getHealth(), before + .6);
        dragon.discard();
        archer.discard();
        other.discard();
        h.succeed();
    }

    @GameTest(template = "empty", batch = "living_seal", timeoutTicks = 220)
    public static void retaliationCooldownFollowsAttacker(GameTestHelper h) {
        var weaknessWearer = dragon(h);
        var bothWearer = dragon(h);
        var attacker = h.spawn(EntityType.ZOMBIE, new BlockPos(1, 2, 1));
        attacker.setNoAi(true);
        attacker.setNoGravity(true);
        attacker.setInvulnerable(true);
        equip(weaknessWearer, LivingSealImprint.CYCLOPS);
        equip(bothWearer, LivingSealImprint.CYCLOPS, LivingSealImprint.COCKATRICE);
        var hit = h.getLevel().damageSources().mobAttack(attacker);
        LivingSealCombat.afterMitigation(new LivingDamageEvent(weaknessWearer, hit, 1));
        h.assertTrue(attacker.hasEffect(MobEffects.WEAKNESS) && !attacker.hasEffect(MobEffects.WITHER),
                "The single-imprint seal applied the wrong effects");
        var initialWeakness = attacker.getEffect(MobEffects.WEAKNESS);
        attacker.removeEffect(MobEffects.WEAKNESS);
        LivingSealCombat.afterMitigation(new LivingDamageEvent(bothWearer, hit, 1));
        h.assertTrue(!attacker.hasEffect(MobEffects.WEAKNESS) && attacker.hasEffect(MobEffects.WITHER),
                "Changing wearers reset Weakness or the cooldown blocked Wither");
        attacker.addEffect(initialWeakness);

        var effects = List.of(MobEffects.WEAKNESS, MobEffects.WITHER);
        h.runAfterDelay(89, () -> {
            LivingSealCombat.afterMitigation(new LivingDamageEvent(bothWearer, hit, 1));
            for (var effect : effects) {
                var active = attacker.getEffect(effect);
                h.assertTrue(active != null && active.getDuration() < 20,
                        "The debuff expired or refreshed before the 90-tick cooldown");
            }
        });
        for (long refreshTick : List.of(90L, 180L)) {
            h.runAfterDelay(refreshTick, () -> {
                for (var effect : effects) {
                    h.assertTrue(attacker.hasEffect(effect), "The effect expired before the attacker could refresh it");
                }
                LivingSealCombat.afterMitigation(new LivingDamageEvent(bothWearer, hit, 1));
                for (var effect : effects) {
                    var applied = attacker.getEffect(effect);
                    h.assertTrue(applied != null && applied.getAmplifier() == 2 && applied.getDuration() == 100,
                            "Expected a fresh level III effect for five seconds at tick " + refreshTick);
                }
                if (refreshTick == 180) {
                    attacker.discard();
                    weaknessWearer.discard();
                    bothWearer.discard();
                    h.succeed();
                }
            });
        }
    }

    @GameTest(template = "empty", batch = "living_seal")
    public static void hydraRefundsOverlappingActualLoss(GameTestHelper h) {
        var dragon = dragon(h);
        equip(dragon, LivingSealImprint.HYDRA);
        dragon.setHealth(dragon.getMaxHealth() - 12);
        float startingHealth = dragon.getHealth();
        var source = h.getLevel().damageSources().fall();
        LivingSealCombat.afterMitigation(new LivingDamageEvent(dragon, source, 8));
        for (int i = 0; i < 10; i++) LivingSealCombat.tick(new LivingEvent.LivingTickEvent(dragon));
        near(h, dragon.getHealth(), startingHealth + .6);
        LivingSealCombat.afterMitigation(new LivingDamageEvent(dragon, source, 4));
        for (int i = 0; i < 10; i++) LivingSealCombat.tick(new LivingEvent.LivingTickEvent(dragon));
        near(h, dragon.getHealth(), startingHealth + 1.5);
        for (int i = 0; i < 15; i++) LivingSealCombat.tick(new LivingEvent.LivingTickEvent(dragon));
        near(h, dragon.getHealth(), startingHealth + 1.8);
        dragon.discard();
        h.succeed();
    }

    @GameTest(template = "empty", batch = "living_seal")
    public static void descentChargesAndIsSpentOnRelease(GameTestHelper h) {
        var dragon = dragon(h);
        var target = EntityType.ZOMBIE.create(h.getLevel());
        equip(dragon, LivingSealImprint.HIPPOGRYPH);
        dragon.setOnGround(false);
        dragon.setDeltaMovement(0, -.2, 0);
        for (int i = 0; i <= 100; i++) LivingSealCombat.tick(new LivingEvent.LivingTickEvent(dragon));
        var source = h.getLevel().damageSources().mobAttack(dragon);
        LivingSealCombat.hit(dragon, LivingSealCombat.beginAttack(dragon), () -> {
            near(h, amount(target, source, 10), 20);
            return true;
        });
        LivingSealCombat.tick(new LivingEvent.LivingTickEvent(dragon));
        LivingSealCombat.hit(dragon, LivingSealCombat.beginAttack(dragon), () -> {
            near(h, amount(target, source, 10), 10);
            return true;
        });
        dragon.discard();
        target.discard();
        h.succeed();
    }

    @GameTest(template = "empty", batch = "living_seal")
    public static void waterChargeUsesWaterAndIsSpentOnRelease(GameTestHelper h) {
        var dragon = dragon(h);
        var target = EntityType.ZOMBIE.create(h.getLevel());
        equip(dragon, LivingSealImprint.SEA_SERPENT, LivingSealImprint.STYMPHALIAN);
        var source = h.getLevel().damageSources().mobAttack(dragon);
        LivingSealCombat.hit(dragon, LivingSealCombat.beginAttack(dragon), () -> {
            LivingSealCombat.afterMitigation(new LivingDamageEvent(target, source, 8));
            return true;
        });
        BlockPos water = h.absolutePos(new BlockPos(2, 2, 2));
        h.getLevel().setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
        dragon.setPos(Vec3.atBottomCenterOf(water));
        dragon.baseTick();
        h.assertTrue(dragon.isInWater(), "Expected water around the dragon");
        for (int i = 0; i < 160; i++) LivingSealCombat.tick(new LivingEvent.LivingTickEvent(dragon));
        var spentOnMiss = LivingSealCombat.beginAttack(dragon);
        LivingSealCombat.hit(dragon, spentOnMiss, () -> {
            near(h, amount(target, source, 10), 20.8);
            return false;
        });
        LivingSealCombat.hit(dragon, LivingSealCombat.beginAttack(dragon), () -> {
            near(h, amount(target, source, 10), 10.8);
            return true;
        });
        for (int i = 0; i < 160; i++) LivingSealCombat.tick(new LivingEvent.LivingTickEvent(dragon));
        var arrow = new Arrow(h.getLevel(), dragon);
        LivingSealCombat.rememberShot(dragon, arrow);
        equip(dragon, LivingSealImprint.TROLL);
        near(h, amount(target, h.getLevel().damageSources().arrow(arrow, dragon), 10), 20.8);
        dragon.discard();
        target.discard();
        h.succeed();
    }

    private static float amount(LivingEntity target, net.minecraft.world.damagesource.DamageSource source, float amount) {
        var hurt = new LivingHurtEvent(target, source, amount);
        LivingSealCombat.modifyDamage(hurt);
        return hurt.getAmount();
    }

    private static void equip(EntityDragonBase dragon, LivingSealImprint... imprints) {
        ItemStack seal = new ItemStack(ModItems.LIVING_MEMORY_SEAL.get());
        for (var imprint : imprints) imprint.unlock(seal);
        DragonForms.state(dragon).dragonmaid$getAccessories().setItem(0, seal);
    }

    private static EntityDragonBase dragon(GameTestHelper h) {
        var dragon = IafEntityRegistry.FIRE_DRAGON.get().create(h.getLevel());
        dragon.tame(player(h));
        dragon.setHealth(dragon.getMaxHealth());
        return dragon;
    }

    private static FakePlayer player(GameTestHelper h) {
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "LivingSealTest"));
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static ItemStack stack(String path) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("iceandfire", path));
        return new ItemStack(java.util.Objects.requireNonNull(item, path));
    }

    private static void near(GameTestHelper h, double actual, double expected) {
        h.assertTrue(Math.abs(actual - expected) < .001, "Expected " + expected + ", got " + actual);
    }
}
