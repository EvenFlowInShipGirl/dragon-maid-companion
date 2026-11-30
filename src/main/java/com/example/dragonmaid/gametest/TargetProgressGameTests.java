package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.combat.BreathProfile;
import com.example.dragonmaid.combat.GuardEscort;
import com.example.dragonmaid.combat.GuardTargetProgress;
import com.example.dragonmaid.combat.HumanoidTargetGoal;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class TargetProgressGameTests {
    @GameTest(template = "empty")
    public static void noAiClearsSelectedTarget(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            var enemy = f.enemy(new Vec3(1.5, 0, 0));
            f.dragon.setTarget(enemy);
            h.assertTrue(f.dragon.isNoAi(), "Fixture must isolate natural AI");
            f.goal.tick();
            h.assertTrue(f.dragon.getTarget() == null && f.dragon.isNoAi(),
                    "NoAI retained a combat target or was cleared by targeting");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void temporaryWallKeepsTargetAndUsableShotClearsFailure(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            var target = f.enemy(new Vec3(Math.min(6, BreathProfile.forDragon(f.dragon).range() * 0.7), 0, 0));
            int wallX = (int) Math.floor(2.5 + (target.getX() - f.dragon.getX()) / 2);
            for (int y = 2; y <= 5; y++) for (int z = 1; z <= 5; z++)
                h.setBlock(new BlockPos(wallX, y, z), Blocks.STONE);
            h.assertTrue(!BreathProfile.forDragon(f.dragon).canHit(f.dragon, target), "Fixture wall does not obstruct the shot");
            f.dragon.setTarget(target);
            f.ticks(0, GuardTargetProgress.STALLED_TICKS - GuardTargetProgress.CHECK_INTERVAL_TICKS);
            h.assertTrue(f.dragon.getTarget() == target, "Short obstruction discarded the prepared target");
            for (int y = 2; y <= 5; y++) for (int z = 1; z <= 5; z++)
                h.setBlock(new BlockPos(wallX, y, z), Blocks.AIR);
            h.assertTrue(BreathProfile.forDragon(f.dragon).canHit(f.dragon, target), "Fixture shot did not become usable");
            f.ticks(GuardTargetProgress.STALLED_TICKS, GuardTargetProgress.MAX_SEEK_TICKS + 20);
            h.assertTrue(f.dragon.getTarget() == target, "Usable shot was discarded because no attack was fired");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void stalledGuardReselectsAndDoesNotImmediatelyRetrySameThreat(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            // This null-target assertion requires no foreign enemies from neighboring test fixtures.
            f.owner.setPos(f.owner.getX(), h.getLevel().getMaxBuildHeight() - 80, f.owner.getZ());
            f.dragon.setPos(f.owner.position());
            var unreachable = f.unreachableEnemy();
            unreachable.setTarget(f.owner);
            var alternative = f.enemy(new Vec3(0, 0, 2));
            f.dragon.setTarget(unreachable);
            f.ticks(0, GuardTargetProgress.STALLED_TICKS);
            h.assertTrue(f.dragon.getTarget() == alternative, "Stalled guard did not choose a usable alternative");
            alternative.discard();
            f.ticks(GuardTargetProgress.STALLED_TICKS + 10,
                    GuardTargetProgress.STALLED_TICKS + GuardTargetProgress.RETRY_TICKS - 10);
            h.assertTrue(f.dragon.getTarget() == null, "Continuing owner threat immediately bypassed retry delay");
            f.tick(GuardTargetProgress.STALLED_TICKS + GuardTargetProgress.RETRY_TICKS);
            h.assertTrue(f.dragon.getTarget() == unreachable, "Expired retry delay permanently blacklisted a living enemy");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void newOwnerHitAndCloseRetaliationStillPreempt(GameTestHelper h) {
        try (var f = new Fixture(h)) {
            var unreachable = f.unreachableEnemy();
            var alternative = f.enemy(new Vec3(0, 0, 2));
            f.dragon.setTarget(unreachable);
            f.ticks(0, GuardTargetProgress.STALLED_TICKS);
            h.assertTrue(f.dragon.getTarget() == alternative, "Fixture did not defer the unreachable target");
            f.owner.tickCount = GuardTargetProgress.STALLED_TICKS + 1;
            f.owner.setLastHurtByMob(unreachable);
            f.tick(GuardTargetProgress.STALLED_TICKS + 1);
            h.assertTrue(f.dragon.getTarget() == unreachable, "A new hit on the owner could not interrupt deferral");
            var close = f.enemy(new Vec3(1.5, 0, 0));
            close.setTarget(f.dragon);
            f.dragon.tickCount = GuardTargetProgress.STALLED_TICKS + 2;
            f.dragon.setLastHurtByMob(close);
            f.tick(GuardTargetProgress.STALLED_TICKS + 2);
            h.assertTrue(f.dragon.getTarget() == close, "Fresh close retaliation no longer preempts distant aiming");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void movementAllowsDetourButNotEndlessUnhittableCircling(GameTestHelper h) {
        var progress = new GuardTargetProgress();
        UUID target = UUID.randomUUID();
        h.assertTrue(!progress.shouldAbandon(target, 0, Vec3.ZERO, false, true), "New pursuit was abandoned");
        for (int tick = 10; tick < GuardTargetProgress.MAX_SEEK_TICKS; tick += 10) {
            h.assertTrue(!progress.shouldAbandon(target, tick, new Vec3(tick * 0.05, 0, 0), false, true),
                    "Moving along a detour did not receive progress grace: " + tick);
        }
        h.assertTrue(progress.shouldAbandon(target, GuardTargetProgress.MAX_SEEK_TICKS,
                new Vec3(30, 0, 0), false, true), "Movement kept a target with no attack opportunity forever");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void retryRequiresNewHitOrRestoredAttackOpportunity(GameTestHelper h) {
        var progress = new GuardTargetProgress();
        UUID target = UUID.randomUUID();
        var previous = new GuardTargetProgress.ThreatState(40, 50, 60);
        progress.defer(target, 200, previous);
        h.assertTrue(!progress.maySelect(target, 210, false, previous), "Same recent hits undid deferral");
        h.assertTrue(!progress.maySelect(target, 220, false, GuardTargetProgress.ThreatState.NONE), "Expired recent-hit window undid deferral");
        h.assertTrue(progress.maySelect(target, 230, false, new GuardTargetProgress.ThreatState(41, 50, 60)), "New self-hit timestamp was ignored");
        progress.defer(target, 240, previous);
        h.assertTrue(progress.maySelect(target, 250, false, new GuardTargetProgress.ThreatState(40, 51, 60)), "New owner-hit timestamp was ignored");
        progress.defer(target, 260, previous);
        h.assertTrue(progress.maySelect(target, 270, false, new GuardTargetProgress.ThreatState(40, 50, 61)), "New owner-attack timestamp was ignored");
        progress.defer(target, 280, previous);
        h.assertTrue(progress.maySelect(target, 290, true, previous), "Restored attack position did not bypass deferral");
        var companionHit = new GuardTargetProgress.ThreatState(40, 50, 60, 1);
        progress.defer(target, 300, companionHit);
        h.assertTrue(!progress.maySelect(target, 310, false, companionHit), "Same companion hit undid deferral");
        h.assertTrue(progress.maySelect(target, 320, false,
                new GuardTargetProgress.ThreatState(40, 50, 60, 2)), "Fresh companion damage did not allow rescue retry");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void retryMemoryExpiresAndIsBounded(GameTestHelper h) {
        var progress = new GuardTargetProgress();
        UUID oldest = UUID.randomUUID();
        progress.defer(oldest, 0, GuardTargetProgress.ThreatState.NONE);
        for (int i = 0; i < 40; i++) progress.defer(UUID.randomUUID(), 0, GuardTargetProgress.ThreatState.NONE);
        h.assertTrue(!progress.isDeferred(oldest, 10), "Retry memory retained unlimited old UUIDs");
        UUID newest = UUID.randomUUID();
        progress.defer(newest, 10, GuardTargetProgress.ThreatState.NONE);
        h.assertTrue(progress.isDeferred(newest, 10 + GuardTargetProgress.RETRY_TICKS - 1), "Retry ended too early");
        h.assertTrue(!progress.isDeferred(newest, 10 + GuardTargetProgress.RETRY_TICKS), "Retry never expired");
        progress.defer(newest, 300, GuardTargetProgress.ThreatState.NONE);
        progress.reset();
        h.assertTrue(!progress.isDeferred(newest, 301), "Goal stop retained old target suppression");
        h.succeed();
    }

    /** Tick only the real target selector, so these tests do not depend on attack damage or live navigation timing. */
    private static final class Fixture implements AutoCloseable {
        private final GameTestHelper h;
        private final ServerPlayer owner;
        private final EntityDragonBase dragon;
        private final HumanoidTargetGoal goal;
        private final List<Zombie> enemies = new ArrayList<>();

        private Fixture(GameTestHelper h) {
            this.h = h;
            owner = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "TargetProgress"));
            owner.setPos(h.absoluteVec(new Vec3(2.5, 2, 2.5)));
            h.getLevel().addNewPlayer(owner);
            dragon = IafEntityRegistry.FIRE_DRAGON.get().create(h.getLevel());
            dragon.setAgeInDays(60);
            dragon.growDragon(0);
            dragon.tame(owner);
            dragon.setNoAi(true);
            dragon.setNoGravity(true);
            dragon.setPos(owner.position());
            DragonForms.state(dragon).dragonmaid$setHumanoid(true);
            dragon.setCommand(2);
            h.getLevel().addFreshEntity(dragon);
            goal = new HumanoidTargetGoal(dragon);
            h.assertTrue(GuardEscort.owner(dragon) == owner, "Fixture owner was not resolved");
        }

        private Zombie enemy(Vec3 offset) {
            var enemy = EntityType.ZOMBIE.create(h.getLevel());
            enemy.setNoAi(true);
            enemy.setNoGravity(true);
            enemy.setPos(dragon.position().add(offset));
            h.getLevel().addFreshEntity(enemy);
            enemies.add(enemy);
            return enemy;
        }

        private Zombie unreachableEnemy() {
            var enemy = enemy(new Vec3(0, BreathProfile.forDragon(dragon).range()
                    + Math.min(4, DragonMaidConfig.GUARD_COMBAT_RADIUS.get() * 0.5), 0));
            h.assertTrue(GuardEscort.reachableTarget(dragon, enemy) && dragon.hasLineOfSight(enemy)
                    && !BreathProfile.forDragon(dragon).canHit(dragon, enemy), "Fixture target is not a visible, unreachable guard target");
            return enemy;
        }

        private void tick(int tick) {
            dragon.tickCount = tick;
            owner.tickCount = tick;
            // Exercise the selector synchronously, without a world tick running navigation/combat.
            boolean noAi = dragon.isNoAi();
            dragon.setNoAi(false);
            try { goal.tick(); } finally { dragon.setNoAi(noAi); }
        }

        private void ticks(int from, int through) {
            for (int tick = from; tick <= through; tick += GuardTargetProgress.CHECK_INTERVAL_TICKS) tick(tick);
        }

        @Override public void close() {
            goal.stop();
            enemies.forEach(Entity::discard);
            dragon.discard();
            h.getLevel().removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
        }
    }
}
