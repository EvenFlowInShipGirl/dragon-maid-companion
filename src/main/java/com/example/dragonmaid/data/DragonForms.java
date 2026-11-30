package com.example.dragonmaid.data;

import com.example.dragonmaid.learning.Knowledge;
import com.example.dragonmaid.accessory.MiniatureForm;
import com.github.alexthe666.iceandfire.IafConfig;
import com.github.alexthe666.iceandfire.datagen.tags.IafBlockTags;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonPart;
import com.github.alexthe666.iceandfire.entity.EntityMutlipartPart;
import com.github.alexthe666.iceandfire.entity.util.DragonUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

import java.util.ArrayList;
import java.util.List;

public final class DragonForms {
    // Vanilla humanoid mesh: 32 pixels tall. Bent riding legs lift the feet by about 8.3 pixels.
    public static final float SEATED_MODEL_DROP = 0.52F;
    private DragonForms() {}

    public static boolean isHumanoid(Entity entity) {
        return entity instanceof DragonState state && state.dragonmaid$isHumanoid();
    }

    public static DragonState state(EntityDragonBase dragon) { return (DragonState) dragon; }

    public static Entity multipartParent(EntityMutlipartPart part) {
        Entity parent = part.getParent();
        if (parent != null || !part.level().isClientSide()) return parent;
        var uuid = part.getParentId();
        if (uuid == null) return null;
        // IAF only resolves a tracked part's parent UUID on the server.
        for (var dragon : part.level().getEntitiesOfClass(EntityDragonBase.class, part.getBoundingBox().inflate(64),
                dragon -> dragon.getUUID().equals(uuid))) return dragon;
        return null;
    }

    public static boolean withinManagementReach(EntityDragonBase dragon, Player player) {
        // Riding remains valid while the server is still updating the position of the seat.
        if (player.getVehicle() == dragon && dragon.getControllingPassenger() == player) return true;
        if (dragon.distanceToSqr(player) < 64) return true;
        if (isHumanoid(dragon) || dragon.getDragonStage() < 3) return false;
        var uuid = dragon.getUUID();
        // A large native dragon may have clickable parts much farther than eight blocks from its origin.
        return !dragon.level().getEntitiesOfClass(EntityDragonPart.class, player.getBoundingBox().inflate(8),
                part -> !part.isRemoved() && part.distanceToSqr(player) < 64 && uuid.equals(part.getParentId())).isEmpty();
    }

    public static boolean canManage(EntityDragonBase dragon, Player player) {
        return hasManagementPermission(dragon, player) && withinManagementReach(dragon, player);
    }

    public static EntityDragonBase managedMount(Player player) {
        return player != null && player.getVehicle() instanceof EntityDragonBase dragon
                && dragon.getControllingPassenger() == player && hasManagementPermission(dragon, player) ? dragon : null;
    }

    static boolean hasManagementPermission(EntityDragonBase dragon, Player player) {
        return player != null && player.isAlive() && !player.isSpectator()
                && dragon != null && dragon.isAlive() && !dragon.isModelDead()
                && !dragon.isRemoved() && dragon.level() == player.level()
                && dragon.isTame() && dragon.isOwnedBy(player);
    }

    public static boolean unlocked(EntityDragonBase dragon) {
        return dragon.isTame() && dragon.hasCustomName() && dragon.getDragonStage() >= 3
                && state(dragon).dragonmaid$getKnowledge() >= Knowledge.HUMAN_THRESHOLD;
    }

    public static float height(EntityDragonBase dragon) {
        return height(dragon, MiniatureForm.isSmall(dragon));
    }

    private static float height(EntityDragonBase dragon, boolean small) {
        // Keep the authored stage-entry heights and grow a little each day, like
        // native dragon render size. Whole days avoid new size/collision searches
        // on every natural age tick while using the existing synchronized age.
        float days = small ? 50F : dragon.getAgeInDays();
        boolean male = dragon.isMale();
        float stageFour = male ? 2.0F : 1.85F;
        if (days <= 75F) {
            return Mth.lerp(Mth.clamp((days - 50F) / 25F, 0F, 1F),
                    male ? 1.75F : 1.6F, stageFour);
        }
        return Mth.lerp(Mth.clamp((days - 75F) / 50F, 0F, 1F),
                stageFour, male ? 2.5F : 2.3F);
    }

    public static EntityDimensions humanoidDimensions(EntityDragonBase dragon) {
        return humanoidDimensions(dragon, dragon.getPose());
    }

    public static boolean isSeated(EntityDragonBase dragon) {
        return dragon.isOrderedToSit() && !dragon.isPassenger() && !dragon.isVehicle()
                && !dragon.isSleeping() && !dragon.isModelDead();
    }

    public static float modelScale(EntityDragonBase dragon) { return height(dragon) / 2F; }

    public static EntityDimensions humanoidDimensions(EntityDragonBase dragon, Pose pose) {
        return humanoidDimensions(dragon, pose, MiniatureForm.isSmall(dragon));
    }

    public static EntityDimensions humanoidDimensions(EntityDragonBase dragon, Pose pose, boolean small) {
        float standing = height(dragon, small);
        float actual = isSeated(dragon) ? standing - SEATED_MODEL_DROP * (standing / 2F)
                : pose == Pose.CROUCHING ? standing * 0.85F : standing;
        return EntityDimensions.scalable(0.6F * standing / 1.8F, actual);
    }

    public static EntityDimensions dragonDimensions(EntityDragonBase dragon) {
        return dragon.getType().getDimensions().scale(Math.min(MiniatureForm.visualSize(dragon) * 0.35F, 7F));
    }

    /** WorldBorder.isWithinBounds(AABB) only requires intersection, not full containment. */
    public static boolean containedInLoadedWorld(EntityDragonBase dragon, AABB bounds) {
        var level = dragon.level();
        var border = level.getWorldBorder();
        return bounds.minY >= level.getMinBuildHeight() && bounds.maxY <= level.getMaxBuildHeight()
                && bounds.minX >= border.getMinX() && bounds.maxX <= border.getMaxX()
                && bounds.minZ >= border.getMinZ() && bounds.maxZ <= border.getMaxZ()
                && level.hasChunksAt(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                        BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ));
    }

    /** Query only: terrain is left intact until the original dragon-form logic handles it. */
    public static boolean canExpandToDragon(EntityDragonBase dragon, AABB bounds) {
        if (!containedInLoadedWorld(dragon, bounds)
                || !dragon.level().getEntityCollisions(dragon, bounds).isEmpty()) return false;
        var collisions = new BlockCollisions<BlockPos>(dragon.level(), dragon, bounds, false,
                (pos, shape) -> pos.immutable());
        if (!collisions.hasNext()) return true;
        if (dragon.getDragonStage() < 3 || !DragonUtils.canGrief(dragon)
                || !ForgeEventFactory.getMobGriefingEvent(dragon.level(), dragon)) return false;
        while (collisions.hasNext()) {
            BlockPos pos = collisions.next();
            if (!state(dragon).dragonmaid$canBreakBlock(pos, dragon.level().getBlockState(pos))) return false;
        }
        return true;
    }

    /** Clear only intersecting tree blocks after the original space checks all pass. */
    private static boolean clearIntersectingTrees(EntityDragonBase dragon, AABB bounds) {
        var level = dragon.level();
        List<BlockPos> trees = new ArrayList<>();
        List<BlockPos> allBlocks = new ArrayList<>();
        var collisions = new BlockCollisions<BlockPos>(level, dragon, bounds, false,
                (pos, shape) -> pos.immutable());
        while (collisions.hasNext()) {
            BlockPos pos = collisions.next();
            var block = level.getBlockState(pos);
            if (!allBlocks.contains(pos)) allBlocks.add(pos);
            if ((block.is(BlockTags.LOGS) || block.is(BlockTags.LEAVES)) && !trees.contains(pos))
                trees.add(pos);
        }
        if (trees.isEmpty()) return true;
        // A player may explicitly request a seated dragon's transformation. Sitting is
        // not a terrain permission; sleeping and all IAF grief/break checks still apply.
        if (level.isClientSide || dragon.getDragonStage() < 3 || dragon.isSleeping()
                || !DragonUtils.canGrief(dragon) || !ForgeEventFactory.getMobGriefingEvent(level, dragon))
            return false;
        // Preflight all colliding terrain, including other mods' living-entity protection
        // hooks, before touching any tree. Never partially clear a tree when another
        // intersecting obstacle is protected from the dragon.
        for (BlockPos pos : allBlocks) {
            var block = level.getBlockState(pos);
            if (!state(dragon).dragonmaid$canBreakBlock(pos, block)
                    || !ForgeEventFactory.onEntityDestroyBlock(dragon, pos, block)) return false;
        }
        for (BlockPos pos : trees) {
            var block = level.getBlockState(pos);
            // A dynamic tree can collapse connected branches during the previous removal.
            if (!(block.is(BlockTags.LOGS) || block.is(BlockTags.LEAVES))) continue;
            if (!state(dragon).dragonmaid$canBreakBlock(pos, block)) return false;
            boolean drops = !block.is(IafBlockTags.DRAGON_BLOCK_BREAK_NO_DROPS)
                    && dragon.getRandom().nextFloat() <= IafConfig.dragonBlockBreakingDropChance;
            if (!level.destroyBlock(pos, drops, dragon)) return false;
        }
        return canExpandToDragon(dragon, bounds);
    }

    /**
     * Only used after expansion at the current position fails. Try a bounded horizontal
     * move onto real ground, with the entire existing humanoid body clear along the way
     * and the complete dragon body clear at the destination. Never load new chunks.
     */
    private static Vec3 nearbyDragonPosition(EntityDragonBase dragon, EntityDimensions dimensions) {
        var level = dragon.level();
        Vec3 origin = dragon.position();
        // Rings are ordered by squared distance, so we never choose a farther safe spot first.
        for (int distanceSquared = 1; distanceSquared <= 16; distanceSquared++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    if (dx * dx + dz * dz != distanceSquared) continue;
                    Vec3 destination = origin.add(dx, 0, dz);
                    AABB bounds = dimensions.makeBoundingBox(destination).deflate(0.01);
                    AABB path = dragon.getBoundingBox().expandTowards(dx, 0, dz).deflate(0.01);
                    if (!containedInLoadedWorld(dragon, bounds) || !containedInLoadedWorld(dragon, path)) continue;
                    BlockPos groundPos = BlockPos.containing(destination.x, destination.y - 0.01, destination.z);
                    var ground = level.getBlockState(groundPos);
                    // Tree crowns and branches are not safe places to relocate a large dragon.
                    if (ground.is(BlockTags.LEAVES) || ground.is(BlockTags.LOGS)
                            || !ground.isFaceSturdy(level, groundPos, Direction.UP)) continue;
                    if (!level.noCollision(dragon, path) || !level.noCollision(dragon, bounds)) continue;
                    return destination;
                }
            }
        }
        return null;
    }

    public static boolean toggle(EntityDragonBase dragon, Player player) {
        if (!canManage(dragon, player)) return false;
        boolean human = isHumanoid(dragon);
        if (!human && !unlocked(dragon)) {
            player.displayClientMessage(Component.translatable("message.dragonmaid.locked"), true);
            return false;
        }
        // Only transform on the ground; never drop passengers. Breakable terrain may surround a returning dragon.
        if (!dragon.onGround() || dragon.isPassenger() || dragon.isVehicle()) {
            player.displayClientMessage(Component.translatable("message.dragonmaid.ground_required"), true);
            return false;
        }
        EntityDimensions next = human ? dragonDimensions(dragon) : humanoidDimensions(dragon);
        AABB bounds = next.makeBoundingBox(dragon.position()).deflate(0.01);
        Vec3 destination = dragon.position();
        if (human && (!canExpandToDragon(dragon, bounds) || !clearIntersectingTrees(dragon, bounds)))
            destination = nearbyDragonPosition(dragon, next);
        if (destination == null || !human && !dragon.level().noCollision(dragon, bounds)) {
            player.displayClientMessage(Component.translatable(human
                    ? "message.dragonmaid.dragon_form_blocked" : "message.dragonmaid.no_space"), true);
            return false;
        }
        if (human && !destination.equals(dragon.position())) {
            dragon.getNavigation().stop();
            dragon.setPos(destination);
        }
        state(dragon).dragonmaid$setHumanoid(!human);
        dragon.setDeltaMovement(Vec3.ZERO);
        FormChangeEffects.emit(dragon);
        if (!human && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            com.example.dragonmaid.advancement.DragonAdvancements.award(serverPlayer,
                    com.example.dragonmaid.advancement.DragonAdvancements.CLOSER_COMPANION);
            com.example.dragonmaid.advancement.HumanoidCompanions.check(serverPlayer);
        }
        player.displayClientMessage(Component.translatable(human
                ? "message.dragonmaid.dragon_form" : "message.dragonmaid.human_form"), true);
        return true;
    }
}
