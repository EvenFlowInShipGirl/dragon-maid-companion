package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidWater;
import com.example.dragonmaid.movement.HumanoidAmphibiousNavigation;
import com.example.dragonmaid.movement.HumanoidMoveControl;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Full entity-tick regressions; compiled locally, run only when game testing is authorized. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class WaterMovementGameTests {
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void submergedBreathOriginRespectsPoseAndWalls(GameTestHelper h) {
        pool(h);
        var dragon = human(h, IafEntityRegistry.ICE_DRAGON.get(), 125, 8, false);
        dragon.setNoAi(true);
        dragon.setPos(h.absoluteVec(new Vec3(8, 3, 6)));
        h.runAfterDelay(5, () -> {
            h.assertTrue(HumanoidWater.submerged(dragon), "Test dragon must be underwater");
            dragon.setOnGround(true);
            h.assertTrue(HumanoidWater.breathOrigin(dragon).distanceToSqr(dragon.getEyePosition()) < 1e-8,
                    "Standing dragon must use the standing origin");
            dragon.setOnGround(false);
            dragon.yBodyRot = 0;
            dragon.setYHeadRot(0);
            dragon.setXRot(0);
            Vec3 forward = HumanoidWater.breathOrigin(dragon);
            h.assertTrue(forward.z > dragon.getZ() + .5 && forward.y < dragon.getEyeY(),
                    "Swimming origin must move forward and down with the horizontal body");
            dragon.setXRot(30);
            h.assertTrue(HumanoidWater.breathOrigin(dragon).y < forward.y - .1,
                    "Swimming origin did not follow body pitch");
            dragon.setXRot(0);
            dragon.setYHeadRot(90);
            h.assertTrue(HumanoidWater.breathOrigin(dragon).x < forward.x - .1,
                    "Swimming origin did not follow head yaw");
            dragon.setYHeadRot(0);
            BlockPos obstruction = BlockPos.containing(forward);
            h.getLevel().setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
            Vec3 blocked = HumanoidWater.breathOrigin(dragon);
            h.assertTrue(blocked.z < obstruction.getZ(), "Swimming origin moved through a wall");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void iceDivesAcrossAllHumanStages(GameTestHelper h) {
        pool(h);
        EntityIceDragon[] dragons = new EntityIceDragon[3];
        double[] initialY = new double[3];
        int[] ages = {60, 90, 125};
        for (int i = 0; i < dragons.length; i++) {
            dragons[i] = (EntityIceDragon) human(h, IafEntityRegistry.ICE_DRAGON.get(), ages[i], 4 + 4 * i, false);
            initialY[i] = dragons[i].getY();
        }
        h.runAfterDelay(3, () -> {
            for (int i = 0; i < dragons.length; i++) {
                var dragon = dragons[i];
                h.assertTrue(dragon.getNavigation() instanceof HumanoidAmphibiousNavigation
                        && dragon.getMoveControl() instanceof HumanoidMoveControl
                        && !dragon.useFlyingPathFinder(), "Water replaced humanoid swimming with flight");
                Vec3 destination = h.absoluteVec(new Vec3(4 + 4 * i, 2, 11));
                var path = dragon.getNavigation().createPath(destination.x, destination.y, destination.z, 0);
                h.assertTrue(path != null && path.canReach(), "No reachable underwater path at stage " + dragon.getDragonStage());
                dragon.getNavigation().moveTo(path, 1.0);
            }
        });
        h.runAfterDelay(65, () -> {
            for (int i = 0; i < dragons.length; i++) {
                var dragon = dragons[i];
                h.assertTrue(dragon.getY() < initialY[i] - 1.5 && dragon.isInWater(), "Ice dragon did not actively dive");
                h.assertTrue(!dragon.isFlying() && !dragon.useFlyingPathFinder(), "Swimming started flying");
                DragonForms.state(dragon).dragonmaid$setHumanoid(false);
                h.assertTrue(!(dragon.getMoveControl() instanceof HumanoidMoveControl)
                        && !(dragon.getNavigation() instanceof HumanoidAmphibiousNavigation), "Dragon form retained humanoid movement");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 130)
    public static void waterlineSettlesWithoutRepeatedJumps(GameTestHelper h) {
        pool(h);
        EntityDragonBase[] dragons = {
                human(h, IafEntityRegistry.FIRE_DRAGON.get(), 125, 4, true),
                human(h, IafEntityRegistry.ICE_DRAGON.get(), 125, 8, true),
                human(h, IafEntityRegistry.LIGHTNING_DRAGON.get(), 125, 12, true)};
        for (var dragon : dragons) dragon.setDeltaMovement(0, 0.8, 0);
        double[] settledY = new double[dragons.length];
        h.runAfterDelay(40, () -> {
            for (int i = 0; i < dragons.length; i++) settledY[i] = dragons[i].getY();
        });
        for (int tick = 41; tick <= 110; tick++) h.runAfterDelay(tick, () -> {
            for (int i = 0; i < dragons.length; i++) {
                var dragon = dragons[i];
                h.assertTrue(dragon.isInWater() && Math.abs(dragon.getY() - settledY[i]) < 0.15,
                        "Surface floating repeatedly leaves water or oscillates: " + dragon.getType());
                h.assertTrue(Math.abs(dragon.getDeltaMovement().y) <= 0.091, "Unbounded upward water velocity");
            }
        });
        h.runAfterDelay(111, h::succeed);
    }

    private static EntityDragonBase human(GameTestHelper h, EntityType<? extends EntityDragonBase> type,
                                          int age, int x, boolean rest) {
        var dragon = type.create(h.getLevel());
        dragon.setGender(true);
        dragon.setAgeInDays(age);
        dragon.growDragon(0);
        dragon.setCommand(rest ? 1 : 0);
        DragonForms.state(dragon).dragonmaid$setKnowledge(300);
        DragonForms.state(dragon).dragonmaid$setHumanoid(true);
        dragon.refreshDimensions();
        dragon.setPos(h.absoluteVec(new Vec3(x, 8 - dragon.getEyeHeight() + 0.15, 4)));
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }

    private static void pool(GameTestHelper h) {
        for (int x = 0; x <= 15; x++) for (int z = 0; z <= 15; z++) for (int y = 0; y <= 8; y++) {
            boolean wall = x == 0 || x == 15 || z == 0 || z == 15 || y == 0;
            h.setBlock(new BlockPos(x, y, z), wall ? Blocks.STONE : y <= 7 ? Blocks.WATER : Blocks.AIR);
        }
    }
}
