package com.example.dragonmaid.movement;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Handles only doors on an existing human path; it never scans the surrounding world. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class HumanoidDoors {
    private static final Map<ServerLevel, Map<BlockPos, Opened>> OPENED = new WeakHashMap<>();
    private record Opened(DoorBlock block, long since) {}
    private record Passage(BlockPos first, BlockPos second, double x, double z, Direction facing) {}
    private Passage alignment;

    static boolean canOpen(Mob mob) {
        return mob instanceof EntityDragonBase dragon && DragonForms.isHumanoid(dragon)
                && dragon.isAlive() && !dragon.isModelDead()
                && DragonForms.state(dragon).dragonmaid$getKnowledgeLevel() >= 2;
    }

    static BlockPathTypes pathType(Mob mob, BlockGetter view, BlockPos pos, BlockPathTypes original) {
        if (original != BlockPathTypes.DOOR_WOOD_CLOSED && original != BlockPathTypes.DOOR_OPEN) return original;
        BlockState state = view.getBlockState(pos);
        if (!(state.getBlock() instanceof DoorBlock door) || !door.type().canOpenByHand()) return original;
        if (original == BlockPathTypes.DOOR_WOOD_CLOSED && !canOpen(mob)) return original;
        BlockPos lower = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
        return passage(mob, view, lower, canOpen(mob)) == null ? BlockPathTypes.BLOCKED : original;
    }

    private static Passage passage(Mob mob, BlockGetter view, BlockPos first, boolean allowOpening) {
        if (!mob.level().hasChunkAt(first)) return null;
        BlockState state = view.getBlockState(first);
        if (!(state.getBlock() instanceof DoorBlock door) || !door.type().canOpenByHand()
                || state.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER
                || (!state.getValue(DoorBlock.OPEN) && !allowOpening)) return null;
        Direction facing = state.getValue(DoorBlock.FACING);
        double x = first.getX() + .5, z = first.getZ() + .5;
        if (fits(mob, view, first, null, x, z)) return new Passage(first, null, x, z, facing);
        for (Direction side : new Direction[]{facing.getClockWise(), facing.getCounterClockWise()}) {
            BlockPos second = first.relative(side);
            if (!mob.level().hasChunkAt(second)) continue;
            BlockState other = view.getBlockState(second);
            if (!(other.getBlock() instanceof DoorBlock secondDoor) || !secondDoor.type().canOpenByHand()
                    || other.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER
                    || other.getValue(DoorBlock.FACING).getAxis() != facing.getAxis()
                    || (!other.getValue(DoorBlock.OPEN) && !allowOpening)) continue;
            double midX = x + side.getStepX() * .5, midZ = z + side.getStepZ() * .5;
            if (fits(mob, view, first, second, midX, midZ)) return new Passage(first, second, midX, midZ, facing);
        }
        return null;
    }

    /** Test the real collision box against door shapes as if only the chosen doors were open. */
    private static boolean fits(Mob mob, BlockGetter view, BlockPos first, BlockPos second, double x, double z) {
        double half = mob.getBbWidth() * .5;
        double epsilon = 1.0e-5;
        AABB bounds = new AABB(x - half + epsilon, first.getY() + epsilon, z - half + epsilon,
                x + half - epsilon, first.getY() + mob.getBbHeight() - epsilon, z + half - epsilon);
        int minX = net.minecraft.util.Mth.floor(bounds.minX), maxX = net.minecraft.util.Mth.floor(bounds.maxX);
        int minY = net.minecraft.util.Mth.floor(bounds.minY), maxY = net.minecraft.util.Mth.floor(bounds.maxY);
        int minZ = net.minecraft.util.Mth.floor(bounds.minZ), maxZ = net.minecraft.util.Mth.floor(bounds.maxZ);
        CollisionContext context = CollisionContext.of(mob);
        for (int bx = minX; bx <= maxX; bx++) for (int bz = minZ; bz <= maxZ; bz++) {
            BlockPos column = new BlockPos(bx, minY, bz);
            if (!mob.level().hasChunkAt(column)) return false;
            for (int by = minY; by <= maxY; by++) {
                BlockPos pos = new BlockPos(bx, by, bz);
                BlockState state = view.getBlockState(pos);
                if (state.getBlock() instanceof DoorBlock && (sameDoor(pos, first) || sameDoor(pos, second)))
                    state = state.setValue(DoorBlock.OPEN, true);
                VoxelShape shape = state.getCollisionShape(view, pos, context);
                for (AABB box : shape.toAabbs()) if (box.move(pos).intersects(bounds)) return false;
            }
        }
        return true;
    }

    private static boolean sameDoor(BlockPos pos, BlockPos lower) {
        return lower != null && pos.getX() == lower.getX() && pos.getZ() == lower.getZ()
                && (pos.getY() == lower.getY() || pos.getY() == lower.getY() + 1);
    }

    void beforeNavigation(Mob mob, PathNavigation navigation) {
        alignment = null;
        if (!canOpen(mob) || !(mob.level() instanceof ServerLevel level)) return;
        Path path = navigation.getPath();
        if (path == null || path.isDone()) return;
        int start = Math.max(0, path.getNextNodeIndex() - 1);
        int end = Math.min(path.getNodeCount(), path.getNextNodeIndex() + 3);
        for (int i = start; i < end; i++) {
            BlockPos node = path.getNodePos(i);
            for (int up = 0; up <= 1; up++) {
                BlockPos pos = node.above(up);
                if (!level.hasChunkAt(pos)) continue;
                BlockState state = level.getBlockState(pos);
                if (!(state.getBlock() instanceof DoorBlock door) || !door.type().canOpenByHand()) continue;
                BlockPos lower = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
                if (mob.distanceToSqr(Vec3.atCenterOf(lower)) > 6.25) continue;
                Passage candidate = passage(mob, level, lower, true);
                if (candidate == null) continue;
                open(level, mob, candidate.first());
                if (candidate.second() != null) open(level, mob, candidate.second());
                if (candidate.second() != null) alignment = candidate;
                return;
            }
        }
    }

    /** A wide dragon must steer through the seam, not the centre of one door leaf. */
    void afterNavigation(Mob mob, PathNavigation navigation, double speed) {
        if (alignment == null || !canOpen(mob)) return;
        Path path = navigation.getPath();
        if (path == null || path.isDone()) return;
        Vec3 next = path.getNextEntityPos(mob);
        double x = alignment.facing().getAxis() == Direction.Axis.Z ? alignment.x() : next.x;
        double z = alignment.facing().getAxis() == Direction.Axis.X ? alignment.z() : next.z;
        mob.getMoveControl().setWantedPosition(x, next.y, z, speed);
    }

    private static void open(ServerLevel level, Mob mob, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof DoorBlock door) || !door.type().canOpenByHand()
                || state.getValue(DoorBlock.OPEN)) return;
        door.setOpen(mob, level, state, pos, true);
        if (level.getBlockState(pos).getBlock() == door && level.getBlockState(pos).getValue(DoorBlock.OPEN))
            OPENED.computeIfAbsent(level, ignored -> new HashMap<>()).putIfAbsent(pos.immutable(), new Opened(door, level.getGameTime()));
    }

    /** Close only doors opened by a dragon, never an already-open or powered door. */
    @SubscribeEvent public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 10 != 0 || OPENED.isEmpty()) return;
        for (Iterator<Map.Entry<ServerLevel, Map<BlockPos, Opened>>> worlds = OPENED.entrySet().iterator(); worlds.hasNext();) {
            var world = worlds.next();
            ServerLevel level = world.getKey();
            if (level.getServer() != event.getServer()) continue;
            for (Iterator<Map.Entry<BlockPos, Opened>> it = world.getValue().entrySet().iterator(); it.hasNext();) {
                var entry = it.next();
                BlockPos pos = entry.getKey();
                if (!level.hasChunkAt(pos)) { it.remove(); continue; }
                BlockState state = level.getBlockState(pos);
                if (state.getBlock() != entry.getValue().block() || !state.getValue(DoorBlock.OPEN)
                        || state.getValue(DoorBlock.POWERED)) { it.remove(); continue; }
                if (level.getGameTime() - entry.getValue().since() < 20) continue;
                AABB occupied = new AABB(pos).expandTowards(0, 1, 0).inflate(.65, 0, .65);
                if (!level.getEntitiesOfClass(LivingEntity.class, occupied, e -> e.isAlive()).isEmpty()) continue;
                entry.getValue().block().setOpen(null, level, state, pos, false);
                it.remove();
            }
            if (world.getValue().isEmpty()) worlds.remove();
        }
    }
}
