package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.BuckthornLure;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.entity.BuckthornBait;
import com.example.dragonmaid.entity.ModEntities;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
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
        h.assertTrue(item.useOn(context).consumesAction(), "Could not place bait on solid support");
        h.assertFalse(item.useOn(context).consumesAction(), "Placed twice on the same block");
        h.assertTrue(player.getMainHandItem().getCount() == 1, "Exactly one meal must leave the player's hand");

        var bait = level.getEntitiesOfClass(BuckthornBait.class, new AABB(support.above())).get(0);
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
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                h.assertFalse(bait.interact(player, InteractionHand.MAIN_HAND).consumesAction(),
                        "Ground food still exposes a second interaction");

                // The GameTest arena doesn't guarantee that a chunk four chunks away is ticking.
                edge.setPos(start.add(64, 0, 0));
                outside.setPos(start.add(-65, 0, 0));
                BuckthornLure.offer(edge, bait);
                BuckthornLure.offer(outside, bait);
                h.assertTrue(edge.getTarget() == bait && outside.getTarget() != bait && tamed.getTarget() != bait,
                        "Wrong target eligibility at 64 blocks or for a tame dragon");
                attacker.setTarget(zombie);
                h.assertTrue(attacker.getTarget() == bait, "Another target request overrode the lure");
                level.removeBlock(support, false);
                bait.tick();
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
