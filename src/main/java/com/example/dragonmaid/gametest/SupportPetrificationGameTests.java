package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.KnowledgeSupport;
import com.example.dragonmaid.combat.MiniatureCombat;
import com.example.dragonmaid.combat.MiniatureLightningCharge;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.petrification.DragonPetrification;
import com.github.alexthe666.iceandfire.entity.*;
import com.github.alexthe666.iceandfire.misc.IafSoundRegistry;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Real server ticks cover removal/support boundaries; no world-clock jumps or client required. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class SupportPetrificationGameTests {
    @GameTest(template = "empty", batch = "support_stone_windup", timeoutTicks = 800)
    public static void petrifyingMiniatureWindupPreventsNewAttacks(GameTestHelper h) {
        Scene[] current = new Scene[1];
        long[] waitUntil = new long[1];
        var sequence = h.startSequence();
        for (int index = 0; index < species().size(); index++) {
            final int which = index;
            sequence.thenExecute(() -> {
                var f = current[0] = new Scene(h, species().get(which), false, true);
                try {
                    long shotAt = startAim(h, f);
                    waitUntil[0] = Math.max(h.getLevel().getGameTime() + 45, shotAt + 10);
                    f.petrify(h);
                } catch (RuntimeException | Error e) { f.close(); throw e; }
            }).thenWaitUntil(() -> h.assertTrue(h.getLevel().getGameTime() >= waitUntil[0], "Wait beyond pending shot"))
            .thenExecute(() -> {
                var f = current[0];
                try {
                    h.assertTrue(f.dragon.isRemoved() && f.statue != null && !f.statue.isRemoved(),
                            "Stone transfer did not remain committed");
                    h.assertTrue(f.launches == 0 && f.bolts().isEmpty(), "Petrified pending shot fired later");
                    h.assertTrue(f.enemy.getHealth() == 200,
                            "Target lost health after petrification: " + f.enemy.getLastDamageSource());
                    System.out.println("HANDOFF_STONE_WINDUP_OK species=" + which + " launches=" + f.launches);
                } finally { f.close(); }
            });
        }
        sequence.thenSucceed();
    }

    private static List<EntityType<? extends EntityDragonBase>> species() {
        return List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get(),
                IafEntityRegistry.LIGHTNING_DRAGON.get());
    }

    @GameTest(template = "empty", batch = "support_stone_positive", timeoutTicks = 800)
    public static void liveMiniaturesStillFireAfterActualWindup(GameTestHelper h) {
        Scene[] current = new Scene[1];
        // Register once, before scheduled execution: GameTest's tick-task map cannot be
        // mutated by registering hundreds of onEachTick callbacks from inside a running task.
        h.onEachTick(() -> {
            var f = current[0];
            if (f != null && !f.closed && !f.dragon.isRemoved()) {
                f.dragon.setPos(f.start); f.dragon.setDeltaMovement(Vec3.ZERO); f.dragon.setTarget(f.enemy);
            }
        });
        var sequence = h.startSequence();
        for (int index = 0; index < species().size(); index++) {
            final int which = index;
            sequence.thenExecute(() -> {
                var f = current[0] = new Scene(h, species().get(which), false, true);
                try { startAim(h, f); } catch (RuntimeException | Error e) { f.close(); throw e; }
            }).thenWaitUntil(() -> h.assertTrue(current[0].launches > 0 && current[0].enemy.getHealth() < 200,
                    "Live positive control has not launched and hit, species=" + which))
            .thenExecute(() -> {
                var f = current[0];
                try {
                    System.out.println("HANDOFF_LIVE_SHOT_OK species=" + which + " launches=" + f.launches);
                } finally { f.close(); }
            });
        }
        sequence.thenSucceed();
    }

    @GameTest(template = "empty", batch = "support_stone_observation", timeoutTicks = 100)
    public static void launchedBoltAfterPetrificationRemainsAnObservation(GameTestHelper h) {
        var f = new Scene(h, IafEntityRegistry.LIGHTNING_DRAGON.get(), false, true);
        try {
            launchBolt(f);
            var bolts = f.bolts();
            h.assertTrue(bolts.size() == 1, "In-flight observation did not launch a real bolt");
            var launch = bolts.get(0);
            float health = f.enemy.getHealth();
            var statue = f.petrify(h);
            h.runAfterDelay(4, () -> {
                try {
                    h.assertTrue(f.dragon.isRemoved() && !statue.isRemoved(), "Shooter did not become stone");
                    // Whether the existing projectile survives is pending design: deliberately no assertion.
                    System.out.println("HANDOFF_PENDING_PROJECTILE_OBSERVATION removed=" + launch.isRemoved()
                            + " healthBefore=" + health + " healthAfter=" + f.enemy.getHealth());
                } finally { f.close(); }
                h.succeed();
            });
        } catch (RuntimeException | Error e) { f.close(); throw e; }
    }

    @GameTest(template = "empty", batch = "support_recovery", timeoutTicks = 80)
    public static void recoveryRestNaturallyExtinguishesOwnerInBothForms(GameTestHelper h) {
        Scene[] current = new Scene[1];
        var sequence = h.startSequence();
        for (boolean human : new boolean[]{false, true}) {
            sequence.thenExecute(() -> {
                var f = current[0] = new Scene(h, IafEntityRegistry.ICE_DRAGON.get(), human, false);
                try { f.rest(h); f.owner.setRemainingFireTicks(1009); }
                catch (RuntimeException | Error e) { f.close(); throw e; }
            }).thenIdle(8).thenExecute(() -> {
                var f = current[0];
                try {
                    h.assertTrue(!f.owner.isOnFire() && f.launches == 1, "Recovery rest did not naturally rescue owner");
                    h.assertTrue(f.owner.getHealth() == 20 && f.owner.getTicksFrozen() == 0,
                            "Support breath harmed or froze the owner");
                    h.assertTrue(f.dragon.getCommand() == 1 && f.dragon.isOrderedToSit()
                                    && !f.dragon.isModelDead() && !f.dragon.isSleeping(),
                            "Rescue interrupted recovery rest or re-entered injury");
                    System.out.println("HANDOFF_NATURAL_REST_RESCUE_OK human=" + human);
                } finally { f.close(); }
            });
        }
        sequence.thenSucceed();
    }

    @GameTest(template = "empty", batch = "support_recovery")
    public static void rescueStillRespectsKnowledgeRangeSightAndInactiveStates(GameTestHelper h) {
        for (boolean human : new boolean[]{false, true}) for (int condition = 0; condition < 6; condition++) {
            try (var f = new Scene(h, IafEntityRegistry.ICE_DRAGON.get(), human, false)) {
                if (condition < 4) f.rest(h);
                switch (condition) {
                    case 0 -> DragonForms.state(f.dragon).dragonmaid$setKnowledgeLevel(1);
                    case 1 -> f.owner.setPos(f.start.add(0, 0, 50));
                    case 2 -> {
                        for (int x = -3; x <= 3; x++) for (int y = -1; y < 12; y++) {
                            BlockPos p = BlockPos.containing(f.start).offset(x, y, 3);
                            f.wall.add(p); h.getLevel().setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
                        }
                    }
                    case 3 -> f.dragon.setNoAi(true);
                    case 4 -> {
                        f.dragon.setInSittingPose(true);
                        h.assertTrue(f.dragon.isSleeping(), "Sleeping negative-control fixture did not sleep");
                    }
                    case 5 -> { f.dragon.setHealth(0); f.dragon.setModelDead(true); }
                }
                f.owner.setRemainingFireTicks(1009);
                KnowledgeSupport.assist(f.dragon);
                h.assertTrue(f.owner.isOnFire() && f.launches == 0,
                        "Ineligible support rescued owner: human=" + human + ", condition=" + condition);
                if (condition < 4) h.assertTrue(f.dragon.getCommand() == 1 && f.dragon.isOrderedToSit(),
                        "Rejected rescue changed recovery rest");
            }
        }
        h.succeed();
    }

    private static void launchBolt(Scene f) {
        try {
            var launch = MiniatureLightningCharge.class.getDeclaredMethod("launch", EntityDragonBase.class, Vec3.class, Vec3.class);
            launch.setAccessible(true);
            launch.invoke(null, f.dragon, f.dragon.getHeadPosition(),
                    f.enemy.getBoundingBox().getCenter().subtract(f.dragon.getHeadPosition()).normalize());
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    private static long startAim(GameTestHelper h, Scene f) {
        f.dragon.setTarget(f.enemy);
        MiniatureCombat.tick(f.dragon, h.getLevel());
        try {
            var field = MiniatureCombat.class.getDeclaredField("AIMS"); field.setAccessible(true);
            Object aim = ((Map<?, ?>) field.get(null)).get(f.dragon);
            h.assertTrue(aim != null, "Fixture did not enter actual miniature windup");
            var target = aim.getClass().getDeclaredField("target"); target.setAccessible(true);
            var shotAt = aim.getClass().getDeclaredField("shotAt"); shotAt.setAccessible(true);
            long due = shotAt.getLong(aim);
            h.assertTrue(f.enemy.getUUID().equals(target.get(aim)) && due > h.getLevel().getGameTime()
                            && f.launches == 0, "Windup target/time missing or shot already fired");
            return due;
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    public static final class Scene implements AutoCloseable {
        final GameTestHelper h;
        final Vec3 start;
        final ServerPlayer owner;
        final EntityDragonBase dragon;
        final LivingEntity enemy;
        final List<Entity> spawned = new ArrayList<>();
        final List<BlockPos> wall = new ArrayList<>();
        EntityStoneStatue statue;
        int launches;
        boolean closed;

        Scene(GameTestHelper h, EntityType<? extends EntityDragonBase> species, boolean human, boolean mini) {
            this.h = h;
            Vec3 anchor = h.absoluteVec(new Vec3(3, 0, 3));
            start = new Vec3(anchor.x, h.getLevel().getMaxBuildHeight() - 25, anchor.z);
            owner = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "HandoffQA"));
            owner.setNoGravity(true); owner.setPos(start.add(0, 0, 7)); h.getLevel().addNewPlayer(owner);
            dragon = species.create(h.getLevel()); dragon.tame(owner); dragon.setAgeInDays(51); dragon.growDragon(0);
            dragon.setNoGravity(true); dragon.setCommand(0); dragon.setPos(start);
            dragon.setYRot(0); dragon.setYHeadRot(0); dragon.setYBodyRot(0);
            var state = DragonForms.state(dragon); state.dragonmaid$setKnowledge(1000);
            state.dragonmaid$setKnowledgeLevel(2); state.dragonmaid$setHumanoid(human);
            if (mini) state.dragonmaid$getAccessories().setItem(0, new ItemStack(ModItems.MINIATURE_CHARM.get()));
            h.getLevel().addFreshEntity(dragon); spawned.add(dragon); dragon.setHealth(dragon.getMaxHealth());
            // Husk does not burn in sunlight, so missing sniper damage cannot be confused with sun damage.
            enemy = EntityType.HUSK.create(h.getLevel()); enemy.setNoGravity(true);
            ((net.minecraft.world.entity.Mob) enemy).setNoAi(true);
            enemy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200); enemy.setHealth(200);
            enemy.getAttribute(Attributes.ARMOR).setBaseValue(0);
            enemy.setPos(start.add(0, 0, 12)); h.getLevel().addFreshEntity(enemy); spawned.add(enemy);
            MinecraftForge.EVENT_BUS.register(this);
        }

        void rest(GameTestHelper h) {
            dragon.setModelDead(true); dragon.setHealth(dragon.getMaxHealth()); dragon.setModelDead(false);
            h.assertTrue(dragon.getCommand() == 1 && dragon.isOrderedToSit() && !dragon.isNoAi(),
                    "Fixture did not enter fully recovered rest with AI available");
        }

        EntityStoneStatue petrify(GameTestHelper h) {
            statue = DragonPetrification.buildStatue(dragon); statue.setPos(dragon.position());
            h.assertTrue(DragonPetrification.addStatue(h.getLevel(), statue), "Actual stone transfer rejected");
            spawned.add(statue);
            h.assertTrue(dragon.isRemoved() && !statue.isRemoved(), "Stone transfer failed to replace dragon");
            return statue;
        }

        List<MiniatureLightningCharge> bolts() {
            return h.getLevel().getEntitiesOfClass(MiniatureLightningCharge.class,
                    enemy.getBoundingBox().inflate(32), bolt -> bolt.getOwner() == dragon);
        }

        @SubscribeEvent public void sound(PlayLevelSoundEvent.AtPosition event) {
            Vec3 source = DragonForms.isHumanoid(dragon)
                    ? com.example.dragonmaid.data.HumanoidWater.breathOrigin(dragon) : dragon.getHeadPosition();
            if (event.getSound() == null || event.getPosition().distanceToSqr(source) > 1) return;
            var sound = event.getSound().value();
            if (sound == IafSoundRegistry.FIREDRAGON_BREATH || sound == IafSoundRegistry.ICEDRAGON_BREATH
                    || sound == IafSoundRegistry.LIGHTNINGDRAGON_BREATH) launches++;
        }

        @Override public void close() {
            if (closed) return;
            closed = true; MinecraftForge.EVENT_BUS.unregister(this);
            bolts().forEach(Entity::discard); wall.forEach(p -> h.getLevel().removeBlock(p, false));
            spawned.forEach(Entity::discard);
            h.getLevel().removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
        }
    }
}
