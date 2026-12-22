package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.BuckthornLure;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.entity.BuckthornBait;
import com.example.dragonmaid.entity.ModEntities;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.entity.IafDragonDestructionManager;
import com.github.alexthe666.iceandfire.entity.props.EntityDataProvider;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class BuckthornBaitGameTests {
    @GameTest(template = "empty", batch = "buckthorn_placement")
    public static void placingOneMealImmediatelyLuresWildDragons(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos support = h.absolutePos(new BlockPos(3, 1, 3));
        level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
        FakePlayer player = player(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.BUCKTHORN_DRAGON_MEAL.get(), 2));
        var hit = new BlockHitResult(Vec3.atCenterOf(support).add(0, .5, 0), Direction.UP, support, false);
        var context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        var item = ModItems.BUCKTHORN_DRAGON_MEAL.get();
        h.assertFalse(item.useOn(context).consumesAction(), "Ordinary block use unexpectedly placed the bait");
        player.setShiftKeyDown(true);
        var wall = support.above().east();
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        h.assertFalse(item.useOn(context).consumesAction(), "Enlarged bait clipped into an adjacent wall");
        h.assertTrue(player.getMainHandItem().getCount() == 2, "Blocked placement consumed a meal");
        level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
        h.assertTrue(item.useOn(context).consumesAction(), "Could not place bait on solid support");
        h.assertFalse(item.useOn(context).consumesAction(), "Placed twice on the same block");
        h.assertTrue(player.getMainHandItem().getCount() == 1, "Exactly one meal must leave the player's hand");

        var bait = level.getEntitiesOfClass(BuckthornBait.class, new AABB(support.above())).get(0);
        var box = bait.getBoundingBox();
        double ratio = 3.25 / 2.75;
        h.assertTrue(Math.abs(box.getXsize() - EntityType.SHEEP.getWidth() * ratio) < 1e-5
                && Math.abs(box.getZsize() - box.getXsize()) < 1e-5
                && Math.abs(box.getYsize() - EntityType.SHEEP.getHeight() * ratio) < 1e-5
                && Math.abs(box.minY - support.above().getY()) < 1e-5, "Bait bounds do not match its scale and feet");
        Vec3 start = bait.position();
        var sleeper = wild(h, start.add(4, 0, 0));
        var attacker = wild(h, start.add(-5, 0, 0));
        var edge = wild(h, start.add(64, 0, 0));
        var outside = wild(h, start.add(-65, 0, 0));
        edge.setNoGravity(true);
        outside.setNoGravity(true);
        var tamed = wild(h, start.add(0, 0, -5));
        tamed.tame(player);
        var zombie = EntityType.ZOMBIE.create(level);
        zombie.setPos(start.add(10, 0, 0));
        zombie.setNoAi(true);
        level.addFreshEntity(zombie);
        sleeper.setInSittingPose(true);
        attacker.setTarget(zombie);
        h.succeedWhen(() -> {
            h.assertTrue(!sleeper.isSleeping() && sleeper.getTarget() == bait && attacker.getTarget() == bait,
                    "Placement alone must wake a sleeper and replace an existing combat target");
            try {
                player.setShiftKeyDown(false);
                h.assertFalse(bait.interact(player, InteractionHand.MAIN_HAND).consumesAction(),
                        "A full main hand was allowed to pick up bait");

                // The GameTest arena doesn't guarantee that a chunk four chunks away is ticking.
                edge.setPos(start.add(64, 0, 0));
                outside.setPos(start.add(-65, 0, 0));
                BuckthornLure.offer(edge, bait);
                BuckthornLure.offer(outside, bait);
                h.assertTrue(edge.getTarget() == bait && outside.getTarget() != bait && tamed.getTarget() != bait,
                        "Wrong target eligibility at 64 blocks or for a tame dragon");
                attacker.setTarget(zombie);
                h.assertTrue(attacker.getTarget() == bait, "Another target request overrode the lure");
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                h.assertTrue(player.interactOn(bait, InteractionHand.MAIN_HAND).consumesAction()
                                && bait.isRemoved() && player.getMainHandItem().is(ModItems.BUCKTHORN_DRAGON_MEAL.get()),
                        "Empty-handed pickup failed");
                h.assertTrue(attacker.getTarget() == zombie, "The original target was not restored");
            } finally {
                bait.discard();
                sleeper.discard();
                attacker.discard();
                edge.discard();
                outside.discard();
                tamed.discard();
                zombie.discard();
            }
        });
    }

    @GameTest(template = "empty", batch = "buckthorn_fall", timeoutTicks = 60)
    public static void baitFallsToLowerGroundAndKeepsItsLure(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos floor = h.absolutePos(new BlockPos(8, 1, 8));
        for (var pos : BlockPos.betweenClosed(floor.offset(-3, 0, -3), floor.offset(3, 0, 3))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        BlockPos support = floor.above(4);
        level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
        var player = player(h);
        var bait = ModEntities.BUCKTHORN_BAIT.get().create(level);
        bait.place(support.above(), player);
        var old = bait.saveWithoutId(new CompoundTag());
        old.putBoolean("NoGravity", true);
        bait.load(old);
        h.assertFalse(bait.isNoGravity(), "Previously placed bait still has its old no-gravity flag");
        level.addFreshEntity(bait);
        Vec3 start = bait.position();
        var dragon = wild(h, start.add(8, 4, 0));
        dragon.setFlying(true);
        BuckthornLure.offer(dragon, bait);
        h.assertTrue(dragon.getTarget() == bait, "The dragon failed to target the bait before the fall");
        level.removeBlock(support, false);

        h.succeedWhen(() -> {
            double landedY = floor.getY() + 1.0;
            h.assertTrue(bait.isAlive() && bait.onGround() && Math.abs(bait.getY() - landedY) < .01,
                    "Bait did not land on the lower floor: " + bait.position());
            h.assertTrue(dragon.getTarget() == bait, "Falling ended the lure");
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, bait.getBoundingBox().expandTowards(0, 5, 0),
                    drop -> drop.getItem().is(ModItems.BUCKTHORN_DRAGON_MEAL.get())).isEmpty(), "The bait became a drop");
            dragon.moveTo(start.x + 8, start.y + 4, start.z, 90, 0);
            dragon.setFlying(true);
            BuckthornLure.approachFlight(dragon);
            var landingTarget = dragon.flightManager.getFlightTarget();
            h.assertTrue(landingTarget != null && Math.abs(landingTarget.y - (landedY + 1.2)) < .01,
                    "The dragon is still trying to land at the bait's old height");
            player.setPos(bait.position().add(0, 0, 1));
            h.assertTrue(player.interactOn(bait, InteractionHand.MAIN_HAND).consumesAction() && bait.isRemoved()
                    && player.getMainHandItem().is(ModItems.BUCKTHORN_DRAGON_MEAL.get()), "Landed bait could not be recovered");
            dragon.discard();
        });
    }

    @GameTest(template = "empty", batch = "buckthorn_pickup")
    public static void emptyMainHandPicksUpExactlyOneMealAndReleasesLure(GameTestHelper h) {
        var level = h.getLevel();
        var support = h.absolutePos(new BlockPos(5, 1, 5));
        level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
        var player = player(h);
        var bait = ModEntities.BUCKTHORN_BAIT.get().create(level);
        bait.place(support.above(), player);
        level.addFreshEntity(bait);
        var dragon = wild(h, bait.position().add(5, 0, 0));
        BuckthornLure.offer(dragon, bait);
        h.assertTrue(dragon.getTarget() == bait, "Lure fixture failed");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        h.assertFalse(player.interactOn(bait, InteractionHand.OFF_HAND).consumesAction(), "Offhand collected bait");
        h.assertTrue(player.getMainHandItem().isEmpty(), "Offhand interaction changed the main hand");
        h.assertTrue(player.interactOn(bait, InteractionHand.MAIN_HAND).consumesAction(), "Main hand pickup failed");
        h.assertTrue(bait.isRemoved() && dragon.getTarget() != bait && !bait.eat(dragon),
                "A recovered bait could still be chased or eaten");
        var recovered = player.getMainHandItem();
        h.assertTrue(recovered.is(ModItems.BUCKTHORN_DRAGON_MEAL.get()) && recovered.getCount() == 1,
                "Pickup did not return exactly one meal directly to the hand");
        h.assertTrue(player.getOffhandItem().is(Items.SHIELD), "Pickup changed the offhand");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        h.assertFalse(player.interactOn(bait, InteractionHand.MAIN_HAND).consumesAction(), "Repeated pickup duplicated bait");
        h.assertTrue(player.getMainHandItem().isEmpty(), "Repeated pickup generated an extra meal");
        dragon.discard();
        h.succeed();
    }

    @GameTest(template = "empty", batch = "buckthorn_immunity")
    public static void placedMealIgnoresPotionsAndTheThreeNativeBreaths(GameTestHelper h) {
        var level = h.getLevel();
        var support = h.absolutePos(new BlockPos(5, 1, 5));
        level.setBlockAndUpdate(support, Blocks.BEDROCK.defaultBlockState());
        var player = player(h);
        var bait = ModEntities.BUCKTHORN_BAIT.get().create(level);
        bait.place(support.above(), player);
        level.addFreshEntity(bait);

        float health = bait.getHealth();
        h.assertTrue(bait.fireImmune(), "Bait type lost fire immunity");
        h.assertFalse(bait.hurt(level.damageSources().playerAttack(player), health * 2), "Direct hit hurt bait");
        h.assertFalse(bait.addEffect(new MobEffectInstance(MobEffects.POISON, 60)), "Bait accepted poison");
        h.assertFalse(bait.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60)), "Bait accepted slowness");
        bait.forceAddEffect(new MobEffectInstance(MobEffects.GLOWING, 60), player);
        h.assertTrue(bait.getActiveEffects().isEmpty(), "Bait accepted a forced status effect");
        var oldTag = new CompoundTag();
        bait.addAdditionalSaveData(oldTag);
        var effects = new ListTag();
        effects.add(new MobEffectInstance(MobEffects.POISON, 60).save(new CompoundTag()));
        oldTag.put("ActiveEffects", effects);
        bait.readAdditionalSaveData(oldTag);
        h.assertTrue(bait.getActiveEffects().isEmpty(), "Bait retained a saved potion effect");
        var frozen = EntityDataProvider.getCapability(bait).orElseThrow(IllegalStateException::new).frozenData;
        for (var type : java.util.List.of(IafEntityRegistry.FIRE_DRAGON, IafEntityRegistry.ICE_DRAGON,
                IafEntityRegistry.LIGHTNING_DRAGON)) {
            EntityDragonBase dragon = type.get().create(level);
            Vec3 source = bait.position().add(4, 0, 0);
            dragon.setAgeInDays(25);
            dragon.moveTo(source.x, source.y, source.z, 90, 0);
            level.addFreshEntity(dragon);
            h.assertTrue(dragon.hasLineOfSight(bait), "Breath fixture has blocked line of sight");
            IafDragonDestructionManager.destroyAreaBreath(level, bait.blockPosition(), dragon);
            IafDragonDestructionManager.destroyAreaCharge(level, bait.blockPosition(), dragon);
            h.assertTrue(bait.isAlive() && bait.getHealth() == health && bait.getRemainingFireTicks() <= 0
                    && !frozen.isFrozen && bait.getDeltaMovement().equals(Vec3.ZERO), "Breath affected bait: " + type.getId());
            dragon.discard();
        }
        bait.discard();
        h.succeed();
    }

    @GameTest(template = "empty", batch = "buckthorn_bite", timeoutTicks = 240)
    public static void twoWildDragonsApproachButOnlyOneCompletesTheBite(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos support = h.absolutePos(new BlockPos(3, 2, 3));
        for (BlockPos pos : BlockPos.betweenClosed(support.offset(-12, 0, -8), support.offset(12, 0, 8))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var player = player(h);
        var bait = ModEntities.BUCKTHORN_BAIT.get().create(level);
        bait.place(support.above(), player);
        level.addFreshEntity(bait);
        var first = wild(h, bait.position().add(6, 0, 0));
        var second = wild(h, bait.position().add(-7, 0, 0));
        int age = first.getAgeInTicks();
        var sawEat = new boolean[1];
        h.onEachTick(() -> {
            boolean firstBiting = first.getAnimation() == EntityDragonBase.ANIMATION_EAT;
            boolean secondBiting = second.getAnimation() == EntityDragonBase.ANIMATION_EAT;
            h.assertFalse(firstBiting && secondBiting, "Two dragons opened the same bite");
            if (firstBiting || secondBiting) sawEat[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(!bait.isAlive(), "Dragons have not reached the bait: " + first.position() + " " + second.position()
                    + ", bait=" + bait.position() + ", target=" + (first.getTarget() == bait) + "/" + (second.getTarget() == bait));
            h.assertTrue(sawEat[0], "The bait was consumed without the native eating animation");
            h.assertTrue(first.getAgeInTicks() + second.getAgeInTicks() == age * 2 + 25 * 24_000,
                    "Exactly one dragon must receive the meal");
            h.assertTrue(first.getTarget() != bait && second.getTarget() != bait, "A dragon kept chasing eaten bait");
            first.discard();
            second.discard();
        });
    }

    @GameTest(template = "empty", batch = "buckthorn_landing", timeoutTicks = 300)
    public static void airborneDragonLandsBeforeEating(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos support = h.absolutePos(new BlockPos(3, 2, 3));
        for (BlockPos pos : BlockPos.betweenClosed(support.offset(-17, 0, -11), support.offset(17, 0, 11))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var player = player(h);
        var bait = ModEntities.BUCKTHORN_BAIT.get().create(level);
        bait.place(support.above(), player);
        level.addFreshEntity(bait);
        var dragon = IafEntityRegistry.LIGHTNING_DRAGON.get().create(level);
        dragon.setAgeInDays(60);
        dragon.setAgingDisabled(true);
        Vec3 start = bait.position().add(13, 6, 0);
        dragon.moveTo(start.x, start.y, start.z, 90, 0);
        dragon.growDragon(0);
        dragon.refreshDimensions();
        dragon.setFlying(true);
        level.addFreshEntity(dragon);
        int age = dragon.getAgeInTicks();
        var luredInAir = new boolean[1];
        h.onEachTick(() -> {
            if (dragon.getTarget() == bait && dragon.isFlying()) luredInAir[0] = true;
            if (dragon.getAnimation() == EntityDragonBase.ANIMATION_EAT) {
                h.assertTrue(dragon.onGround() && !dragon.isFlying() && !dragon.isHovering(),
                        "The dragon began eating in the air");
            }
        });
        h.succeedWhen(() -> {
            h.assertFalse(bait.isAlive(), "The airborne dragon did not land and eat: " + dragon.position()
                    + ", bait=" + bait.position() + ", flying=" + dragon.isFlying() + "/" + dragon.isHovering());
            h.assertTrue(luredInAir[0], "Bait did not lure the airborne dragon");
            h.assertTrue(dragon.getAgeInTicks() == age + 25 * 24_000, "The flying dragon did not get one meal");
            dragon.discard();
        });
    }

    private static EntityDragonBase wild(GameTestHelper h, Vec3 pos) {
        var dragon = IafEntityRegistry.FIRE_DRAGON.get().create(h.getLevel());
        dragon.setAgingDisabled(true);
        dragon.setAgeInDays(5);
        dragon.moveTo(pos.x, pos.y, pos.z, 0, 0);
        dragon.refreshDimensions();
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }

    private static FakePlayer player(GameTestHelper h) {
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "PlacedBaitQA"));
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }
}
