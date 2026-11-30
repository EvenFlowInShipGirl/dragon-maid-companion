package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.movement.HumanoidHazards;
import com.github.alexthe666.iceandfire.block.IafBlockRegistry;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class HazardNavigationGameTests {
    @GameTest(template = "empty")
    public static void lavaRouteDependsOnSpecies(GameTestHelper h) { route(h, false); }

    @GameTest(template = "empty")
    public static void iceSpikeRouteDependsOnSpecies(GameTestHelper h) { route(h, true); }

    private static void route(GameTestHelper h, boolean spikes) {
        for (int x = 0; x <= 11; x++) for (int z = 0; z <= 11; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 6; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int z = 1; z <= 9; z++) h.setBlock(new BlockPos(5, spikes ? 2 : 1, z),
                spikes ? IafBlockRegistry.DRAGON_ICE_SPIKES.get() : Blocks.LAVA);
        for (var type : java.util.List.of(IafEntityRegistry.FIRE_DRAGON.get(),
                IafEntityRegistry.ICE_DRAGON.get(), IafEntityRegistry.LIGHTNING_DRAGON.get())) {
            EntityDragonBase dragon = type.create(h.getLevel());
            dragon.setAgeInDays(60);
            dragon.growDragon(0);
            dragon.setNoAi(true);
            float originalLava = dragon.getPathfindingMalus(BlockPathTypes.LAVA);
            float originalFire = dragon.getPathfindingMalus(BlockPathTypes.DANGER_FIRE);
            DragonForms.state(dragon).dragonmaid$setHumanoid(true);
            dragon.setPos(h.absoluteVec(new Vec3(2.5, 2, 5.5)));
            dragon.setOnGround(true);
            boolean immune = spikes ? dragon instanceof EntityIceDragon : dragon instanceof EntityFireDragon;
            Vec3 destination = h.absoluteVec(new Vec3(9.5, 2, 5.5));
            var path = dragon.getNavigation().createPath(destination.x, destination.y, destination.z, 0);
            h.assertTrue(path != null && path.canReach(), "No route around/through hazard: " + type);
            boolean crossed = false;
            BlockPos origin = h.absolutePos(BlockPos.ZERO);
            for (int i = 0; i < path.getNodeCount(); i++) {
                var node = path.getNode(i);
                if (node.x == origin.getX() + 5 && node.z >= origin.getZ() + 1 && node.z <= origin.getZ() + 9)
                    crossed = true;
            }
            h.assertTrue(crossed == immune, "Wrong elemental route: " + type + ", spikes=" + spikes);
            if (spikes) {
                BlockPos landing = h.absolutePos(new BlockPos(5, 3, 5));
                var landingType = HumanoidHazards.pathType(dragon, h.getLevel(), landing.getX(), landing.getY(), landing.getZ(),
                        WalkNodeEvaluator.getBlockPathTypeStatic(h.getLevel(), landing.mutable()));
                h.assertTrue((landingType == BlockPathTypes.BLOCKED) != immune, "Teleport landing ignores spike damage");
            }
            DragonForms.state(dragon).dragonmaid$setHumanoid(false);
            h.assertTrue(dragon.getPathfindingMalus(BlockPathTypes.LAVA) == originalLava
                    && dragon.getPathfindingMalus(BlockPathTypes.DANGER_FIRE) == originalFire, "Human hazard costs leak into dragon form");
            dragon.discard();
        }
        h.succeed();
    }
}
