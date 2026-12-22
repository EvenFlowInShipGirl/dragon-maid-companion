package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.data.InjuryRecovery;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class HumanoidGrowthGameTests {
    private static final int DAY = 24000;
    private static final float EPSILON = 0.000005F;

    @GameTest(template = "empty")
    public static void heightAnchorsAndDailyGrowthAcrossSpecies(GameTestHelper h) {
        int[] days = {0, 49, 50, 60, 75, 85, 100, 125};
        float[][] expected = {
                {1.6F, 1.6F, 1.6F, 1.7F, 1.85F, 1.94F, 2.075F, 2.3F},
                {1.75F, 1.75F, 1.75F, 1.85F, 2F, 2.1F, 2.25F, 2.5F}
        };
        try (var fixture = new Fixture(h)) {
            for (var type : species()) for (boolean male : new boolean[]{false, true}) {
                var dragon = fixture.dragon(type, male, true);
                for (int i = 0; i < days.length; i++) {
                    dragon.setAgeInDays(days[i]);
                    float height = expected[male ? 1 : 0][i];
                    near(h, DragonForms.height(dragon), height, "Age height " + days[i] + " " + label(dragon));
                    near(h, DragonForms.modelScale(dragon), height / 2F, "Model scale " + label(dragon));
                    var dimensions = dragon.getDimensions(Pose.STANDING);
                    near(h, dimensions.height, height, "Standing dimensions " + label(dragon));
                    near(h, dimensions.width, height / 3F, "Width did not follow height " + label(dragon));
                }
                dragon.setAgeInTicks(62 * DAY);
                float startOfDay = DragonForms.height(dragon);
                dragon.setAgeInTicks(63 * DAY - 1);
                near(h, DragonForms.height(dragon), startOfDay, "Grew before a complete day " + label(dragon));
                dragon.setAgeInTicks(63 * DAY);
                h.assertTrue(DragonForms.height(dragon) > startOfDay, "Complete day did not grow " + label(dragon));
                dragon.setAgeInTicks(Integer.MAX_VALUE);
                near(h, DragonForms.height(dragon), male ? 2.5F : 2.3F, "Adult height was not capped " + label(dragon));
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void stageBoundariesKeepOrdinaryDailyIncrements(GameTestHelper h) {
        try (var fixture = new Fixture(h)) {
            for (var type : species()) for (boolean male : new boolean[]{false, true}) {
                var dragon = fixture.dragon(type, male, true);
                float at73 = atDay(dragon, 73), at74 = atDay(dragon, 74), at75 = atDay(dragon, 75);
                float at98 = atDay(dragon, 98), at99 = atDay(dragon, 99), at100 = atDay(dragon, 100);
                near(h, at75 - at74, at74 - at73, "Four-stage transition jumped " + label(dragon));
                near(h, at100 - at99, at99 - at98, "Five-stage transition jumped " + label(dragon));
                h.assertTrue(at75 > at74 && at75 - at74 < 0.011F,
                        "Four-stage day is not a small growth increment " + label(dragon));
                h.assertTrue(at100 > at99 && at100 - at99 < 0.021F,
                        "Five-stage day is not a small growth increment " + label(dragon));
                h.assertTrue(atDay(dragon, 101) > at100, "Growth stopped at stage five " + label(dragon));
                h.assertTrue(atDay(dragon, 125) > atDay(dragon, 124), "Growth stopped before day 125 " + label(dragon));
                near(h, atDay(dragon, 126), atDay(dragon, 125), "Growth continued past adult height " + label(dragon));
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void realMealUpdatesHumanBoundsAndEyesOnNativeTick(GameTestHelper h) {
        try (var fixture = new Fixture(h)) {
            for (var type : species()) for (boolean male : new boolean[]{false, true}) {
                var dragon = fixture.dragon(type, male, true);
                feedAndCheck(fixture, dragon, 74, Pose.STANDING, false, male ? 2F : 1.85F);
                h.assertTrue(dragon.getDragonStage() == 4, "Meal did not reach stage four " + label(dragon));
                feedAndCheck(fixture, dragon, 99, Pose.STANDING, false, male ? 2.25F : 2.075F);
                h.assertTrue(dragon.getDragonStage() == 5, "Meal did not reach stage five " + label(dragon));
                feedAndCheck(fixture, dragon, 60, Pose.STANDING, true, male ? 1.86F : 1.71F);
                feedAndCheck(fixture, dragon, 85, Pose.CROUCHING, false, male ? 2.11F : 1.949F);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dragonFormKeepsNativeMealGrowth(GameTestHelper h) {
        try (var fixture = new Fixture(h)) {
            for (var type : species()) {
                var dragon = fixture.dragon(type, false, false);
                dragon.setAgeInDays(60);
                dragon.tick();
                int age = dragon.getAgeInDays();
                float size = dragon.getRenderSize(), height = dragon.getBbHeight(), width = dragon.getBbWidth();
                fixture.owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(IafItemRegistry.DRAGON_MEAL.get(), 2));
                h.assertTrue(dragon.mobInteract(fixture.owner, InteractionHand.MAIN_HAND).consumesAction(),
                        "Native form did not eat dragon meal " + label(dragon));
                h.assertTrue(dragon.getAgeInDays() == age + 1 && dragon.getRenderSize() > size,
                        "Native dragon growth changed " + label(dragon));
                dragon.tick();
                var nativeDimensions = DragonForms.dragonDimensions(dragon);
                h.assertTrue(!DragonForms.isHumanoid(dragon) && dragon.getBbHeight() > height && dragon.getBbWidth() > width,
                        "Native bounds stopped growing " + label(dragon));
                near(h, dragon.getBbHeight(), nativeDimensions.height, "Native height was replaced " + label(dragon));
                near(h, dragon.getBbWidth(), nativeDimensions.width, "Native width was replaced " + label(dragon));
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void innateArmorKeepsGrowingAfterDay125(GameTestHelper h) {
        try (var fixture = new Fixture(h)) {
            for (var type : species()) for (boolean human : new boolean[]{false, true}) {
                var dragon = fixture.dragon(type, false, human);
                String form = label(dragon) + (human ? " humanoid" : " dragon");
                dragon.setAgeInDays(125);
                dragon.growDragon(0);
                near(h, (float) dragon.getAttributeBaseValue(Attributes.ARMOR), 20, "Day 125 armor " + form);
                float matureHealth = dragon.getMaxHealth();
                dragon.setAgeInTicks(126 * DAY - 1);
                dragon.tick();
                h.assertTrue(dragon.getAgeInDays() == 126, "Daily age did not advance " + form);
                near(h, (float) dragon.getAttributeBaseValue(Attributes.ARMOR), 20.152F, "Day 126 armor " + form);
                near(h, dragon.getMaxHealth(), matureHealth, "Health grew past its age cap " + form);

                dragon.setAgeInDays(200);
                // Simulate a save made with the old innate armor cap in effect.
                dragon.getAttribute(Attributes.ARMOR).setBaseValue(20);
                var loaded = type.create(h.getLevel());
                fixture.dragons.add(loaded);
                loaded.load(dragon.saveWithoutId(new CompoundTag()));
                h.assertTrue(DragonForms.isHumanoid(loaded) == human, "Reload lost the dragon's form " + form);
                near(h, (float) loaded.getAttributeBaseValue(Attributes.ARMOR), 31.4F, "Reloaded day 200 armor " + form);

                // IAF applies an additional armor point even when no dragon armor is equipped.
                dragon.setAgeInDays(245);
                dragon.growDragon(0);
                near(h, dragon.getArmorValue(), 39, "Unequipped day 245 armor " + form);
                dragon.dragonInventory.setItem(1, new ItemStack(IafItemRegistry.DRAGONARMOR_IRON_0.get()));
                near(h, dragon.getArmorValue(), 40, "Total armor with equipment " + form);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void injuryKeepsAgeAndHumanHeightFrozen(GameTestHelper h) {
        try (var fixture = new Fixture(h)) {
            for (var type : species()) {
                var dragon = fixture.dragon(type, false, true);
                dragon.setAgeInTicks(62 * DAY + DAY / 2);
                dragon.tick();
                int age = dragon.getAgeInTicks();
                float height = DragonForms.height(dragon);
                dragon.setHealth(0);
                dragon.setModelDead(true);
                h.assertTrue(HumanoidLife.isInjured(dragon), "Injury fixture was not tracked " + label(dragon));
                dragon.growDragon(1);
                dragon.setAgeInTicks(age + DAY);
                dragon.setAgeInDays(64);
                fixture.owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(IafItemRegistry.DRAGON_MEAL.get(), 2));
                dragon.mobInteract(fixture.owner, InteractionHand.MAIN_HAND);
                DragonForms.state(dragon).dragonmaid$setRecoveryTicks(DAY - 1);
                InjuryRecovery.tick(dragon);
                dragon.tick();
                h.assertTrue(dragon.getAgeInTicks() == age && dragon.isModelDead(),
                        "Injury meal/daily recovery advanced age " + label(dragon));
                h.assertTrue(dragon.getHealth() >= InjuryRecovery.MINIMUM_MEAL_HEAL + InjuryRecovery.DAILY_HEAL,
                        "Growth freeze interfered with injury healing " + label(dragon));
                near(h, DragonForms.height(dragon), height, "Injury changed human height " + label(dragon));
                near(h, dragon.getBbHeight(), height, "Injury changed actual height " + label(dragon));
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void reloadPreservesFractionalAgeAndDailyHeight(GameTestHelper h) {
        try (var fixture = new Fixture(h)) {
            int index = 0;
            for (var type : species()) {
                boolean male = index++ == 1;
                var original = fixture.dragon(type, male, true);
                int age = 87 * DAY + DAY / 2;
                original.setAgeInTicks(age);
                var tag = original.saveWithoutId(new CompoundTag());
                var loaded = type.create(h.getLevel());
                fixture.dragons.add(loaded);
                loaded.load(tag);
                h.assertTrue(DragonForms.isHumanoid(loaded) && loaded.isMale() == male && loaded.isOwnedBy(fixture.owner),
                        "Reload lost form/gender/owner " + label(loaded));
                h.assertTrue(loaded.getAgeInTicks() == age, "Reload rounded fractional age " + label(loaded));
                near(h, DragonForms.height(loaded), male ? 2.12F : 1.958F, "Reload restored wrong daily height " + label(loaded));
                loaded.tick();
                near(h, loaded.getBbHeight(), male ? 2.12F : 1.958F, "Reload actual height stayed stale " + label(loaded));
                near(h, loaded.getBbWidth(), (male ? 2.12F : 1.958F) / 3F, "Reload actual width stayed stale " + label(loaded));
            }
        }
        h.succeed();
    }

    private static void feedAndCheck(Fixture fixture, EntityDragonBase dragon, int days, Pose pose,
                                     boolean seated, float expectedHeight) {
        var h = fixture.h;
        dragon.setCommand(seated ? 1 : 0);
        dragon.setPose(pose);
        dragon.setAgeInDays(days);
        dragon.tick();
        h.assertTrue(dragon.getPose() == pose && DragonForms.isSeated(dragon) == seated,
                "Meal pose fixture changed " + label(dragon) + ": pose=" + dragon.getPose()
                        + ", seated=" + DragonForms.isSeated(dragon) + ", sleeping=" + dragon.isSleeping());
        float beforeHeight = dragon.getBbHeight(), beforeWidth = dragon.getBbWidth(), beforeEye = dragon.getEyeHeight();
        fixture.owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(IafItemRegistry.DRAGON_MEAL.get(), 2));
        h.assertTrue(dragon.mobInteract(fixture.owner, InteractionHand.MAIN_HAND).consumesAction(),
                "Human did not eat dragon meal " + label(dragon));
        h.assertTrue(dragon.getAgeInDays() == days + 1 && fixture.owner.getMainHandItem().getCount() == 1,
                "Meal did not consume once and grow one day " + label(dragon));
        near(h, DragonForms.height(dragon), expectedHeight, "Meal gave wrong standing height " + label(dragon));
        near(h, DragonForms.modelScale(dragon), expectedHeight / 2F, "Meal left model scale stale " + label(dragon));
        // Exercise Ice and Fire's existing refreshDimensions call, rather than refreshing from the test.
        dragon.tick();
        float actualHeight = seated ? expectedHeight * 0.74F
                : pose == Pose.CROUCHING ? expectedHeight * 0.85F : expectedHeight;
        near(h, dragon.getBbHeight(), actualHeight, "Meal left actual pose height stale " + label(dragon));
        near(h, dragon.getBbWidth(), expectedHeight / 3F, "Meal left actual width stale " + label(dragon));
        near(h, (float) dragon.getBoundingBox().getYsize(), actualHeight, "Meal left collision box height stale " + label(dragon));
        near(h, (float) dragon.getBoundingBox().getXsize(), expectedHeight / 3F, "Meal left collision box width stale " + label(dragon));
        h.assertTrue(dragon.getBbHeight() > beforeHeight && dragon.getBbWidth() > beforeWidth,
                "Meal did not grow actual collision bounds " + label(dragon));
        h.assertTrue(dragon.getEyeHeight() > beforeEye && dragon.getEyeHeight() < dragon.getBbHeight(),
                "Meal left eye height stale or outside bounds " + label(dragon));
    }

    private static float atDay(EntityDragonBase dragon, int day) {
        dragon.setAgeInDays(day);
        return DragonForms.height(dragon);
    }

    private static void near(GameTestHelper h, float actual, float expected, String message) {
        h.assertTrue(Math.abs(actual - expected) < EPSILON,
                message + ": actual=" + actual + ", expected=" + expected);
    }

    private static String label(EntityDragonBase dragon) {
        return dragon.getType() + (dragon.isMale() ? " male" : " female");
    }

    private static List<EntityType<? extends EntityDragonBase>> species() {
        return List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get(), IafEntityRegistry.LIGHTNING_DRAGON.get());
    }

    private static final class Fixture implements AutoCloseable {
        private final GameTestHelper h;
        private final ServerPlayer owner;
        private final List<EntityDragonBase> dragons = new ArrayList<>();

        private Fixture(GameTestHelper h) {
            this.h = h;
            owner = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "HumanGrowth"));
            owner.setPos(h.absoluteVec(new Vec3(4.5, 20, 4.5)));
            owner.setGameMode(GameType.SURVIVAL);
            h.getLevel().addNewPlayer(owner);
        }

        private EntityDragonBase dragon(EntityType<? extends EntityDragonBase> type, boolean male, boolean human) {
            var dragon = type.create(h.getLevel());
            dragons.add(dragon);
            dragon.setGender(male);
            dragon.setAgeInDays(60);
            dragon.growDragon(0);
            dragon.tame(owner);
            dragon.setCustomName(Component.literal("Growth Test"));
            dragon.setNoAi(true);
            dragon.setNoGravity(true);
            dragon.setCommand(0);
            dragon.setPos(owner.position().add(1, 0, 0));
            dragon.setOnGround(true);
            DragonForms.state(dragon).dragonmaid$setKnowledge(300);
            if (human) DragonForms.state(dragon).dragonmaid$setHumanoid(true);
            h.getLevel().addFreshEntity(dragon);
            // Body-growth assertions need an awake pose. Native lightning dragons can
            // otherwise go to sleep on the manual tick, depending on the shared world time.
            if (human) DragonForms.state(dragon).dragonmaid$wakeForOwnerDamage(h.getLevel().getGameTime() + 1, null);
            return dragon;
        }

        @Override public void close() {
            dragons.forEach(Entity::discard);
            h.getLevel().removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
        }
    }
}
