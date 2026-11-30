package com.example.dragonmaid.item;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.compat.OldWorldEnderCompat;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.network.OldWorldEnderActivation;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonPart;
import com.github.alexthe666.iceandfire.entity.EntityStoneStatue;
import java.util.Comparator;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.WeakHashMap;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class OldWorldEnderRitual {
    static final double REQUIRED_CURSED_FRACTION = .995;
    private static final ResourceLocation STONE = new ResourceLocation("enigmaticlegacy", "cursed_stone");
    private static final int THUNDER_DURATION = 2 * 60 * 20;
    private static final int RING_BOLTS = 6;
    private static final int OUTER_RING_BOLTS = 16;
    private static final int OUTER_RING_DELAY = 7;
    private static final int OUTER_RING_SPACING = 8;
    private static final double OUTER_RING_MIN_RADIUS = 44;
    private static final double OUTER_RING_MAX_RADIUS = 48;
    private static final Map<ServerLevel, PriorityQueue<OuterStrike>> OUTER_STRIKES = new WeakHashMap<>();
    private static final String MESSAGE = "message.dragonmaid.old_world_ender_seal.";

    private OldWorldEnderRitual() {}

    @SubscribeEvent
    public static void hit(PlayerInteractEvent.EntityInteractSpecific event) {
        handle(event, event.getTarget(), event.getTarget().position().add(event.getLocalPos()));
    }

    @SubscribeEvent
    public static void interact(PlayerInteractEvent.EntityInteract event) {
        handle(event, event.getTarget(), event.getTarget().getBoundingBox().getCenter());
    }

    private static void handle(PlayerInteractEvent event, Entity selected, Vec3 effectAt) {
        Player player = event.getEntity();
        if (!OldWorldEnderCompat.available() || event.getHand() != InteractionHand.MAIN_HAND
                || player.isSpectator() || player.isSecondaryUseActive()
                || !player.getMainHandItem().is(ModItems.LIVING_MEMORY_SEAL.get())) return;
        Entity target = selected instanceof EntityDragonPart part ? DragonForms.multipartParent(part) : selected;
        if (!(target instanceof EntityDragonBase) && !(target instanceof EntityStoneStatue)) return;
        ItemStack offering = player.getOffhandItem();
        boolean hasStone = !offering.isEmpty() && STONE.equals(ForgeRegistries.ITEMS.getKey(offering.getItem()));
        if (!hasStone && !(target instanceof EntityDragonBase dragon && dragon.isModelDead())) return;

        consume(event, InteractionResult.sidedSuccess(player.level().isClientSide));
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        if (!(target instanceof EntityDragonBase dragon) || !validRemains(dragon)) {
            player.displayClientMessage(Component.translatable(MESSAGE + "remains"), true);
        } else if (!hasStone) {
            player.displayClientMessage(Component.translatable(MESSAGE + "stone"), true);
        } else if (!OldWorldEnderCompat.wearsCursedRing(player)) {
            player.displayClientMessage(Component.translatable(MESSAGE + "ring"), true);
        } else if (!(OldWorldEnderCompat.sufferingFraction(player) >= REQUIRED_CURSED_FRACTION)) {
            player.displayClientMessage(Component.translatable(MESSAGE + "time"), true);
        } else {
            Vec3 safePoint = selected.getBoundingBox().inflate(.5).contains(effectAt)
                    ? effectAt : selected.getBoundingBox().getCenter();
            convert(serverPlayer, dragon, safePoint, offering);
        }
    }

    private static void consume(PlayerInteractEvent event, InteractionResult result) {
        event.setCanceled(true);
        event.setCancellationResult(result);
    }

    private static boolean validRemains(EntityDragonBase dragon) {
        return !dragon.isRemoved() && dragon.isModelDead() && !HumanoidLife.isInjured(dragon)
                && dragon.getDragonStage() == 5 && !dragon.isTame() && dragon.getOwnerUUID() == null;
    }

    private static void convert(ServerPlayer player, EntityDragonBase remains, Vec3 effectAt, ItemStack offering) {
        ItemStack result = new ItemStack(ModItems.OLD_WORLD_ENDER_SEAL.get());
        var original = player.getMainHandItem().getTag();
        if (original != null) result.setTag(original.copy());
        offering.shrink(1);
        player.setItemInHand(InteractionHand.MAIN_HAND, result);

        ServerLevel level = player.serverLevel();
        if (level.dimension() == Level.OVERWORLD) level.setWeatherParameters(0, THUNDER_DURATION, true, true);
        for (int i = 0; i < RING_BOLTS; i++) {
            double angle = (i + level.random.nextDouble()) * 2 * Math.PI / RING_BOLTS;
            double radius = 6 + level.random.nextDouble() * 4;
            BlockPos ground = BlockPos.containing(remains.getX() + radius * Math.cos(angle), remains.getY(),
                    remains.getZ() + radius * Math.sin(angle));
            if (!level.hasChunkAt(ground)) continue;
            BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ground);
            if (Math.abs(surface.getY() - remains.getY()) <= 6) ground = surface;
            strike(level, Vec3.atBottomCenterOf(ground));
        }
        strike(level, player.position());
        scheduleOuterRing(level, player.position());
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, effectAt.x, effectAt.y, effectAt.z, 30, .4, .55, .4, .08);
        level.playSound(null, effectAt.x, effectAt.y, effectAt.z, SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1, 1);
        OldWorldEnderActivation.send(player, result);
    }

    private static void scheduleOuterRing(ServerLevel level, Vec3 origin) {
        BlockPos[] targets = new BlockPos[OUTER_RING_BOLTS];
        double phase = level.random.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < targets.length; i++) {
            double angle = phase + (i + level.random.nextDouble()) * 2 * Math.PI / targets.length;
            double radius = OUTER_RING_MIN_RADIUS
                    + level.random.nextDouble() * (OUTER_RING_MAX_RADIUS - OUTER_RING_MIN_RADIUS);
            targets[i] = BlockPos.containing(origin.x + radius * Math.cos(angle), origin.y,
                    origin.z + radius * Math.sin(angle));
        }
        var queue = OUTER_STRIKES.computeIfAbsent(level,
                ignored -> new PriorityQueue<>(Comparator.comparingLong(OuterStrike::tick)));
        long slot = level.getGameTime() + OUTER_RING_DELAY;
        for (BlockPos column : Util.shuffledCopy(targets, level.random)) {
            queue.add(new OuterStrike(slot + level.random.nextInt(OUTER_RING_SPACING), column));
            slot += OUTER_RING_SPACING;
        }
    }

    @SubscribeEvent
    public static void tickOuterRing(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        var queue = OUTER_STRIKES.get(level);
        if (queue == null) return;
        while (!queue.isEmpty() && queue.peek().tick() <= level.getGameTime()) {
            BlockPos column = queue.remove().column();
            if (!level.hasChunkAt(column) || !level.getWorldBorder().isWithinBounds(column)) continue;
            // In dimensions with a ceiling the heightmap points above the chamber where the ritual took place.
            BlockPos ground = level.dimensionType().hasCeiling() ? column
                    : level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            var bolt = new OuterLightning(level);
            bolt.moveTo(Vec3.atBottomCenterOf(ground));
            level.addFreshEntity(bolt);
        }
        if (queue.isEmpty()) OUTER_STRIKES.remove(level);
    }

    @SubscribeEvent
    public static void clearOuterRing(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) OUTER_STRIKES.remove(level);
    }

    private static void strike(ServerLevel level, Vec3 pos) {
        var bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(pos);
            level.addFreshEntity(bolt);
        }
    }

    private record OuterStrike(long tick, BlockPos column) {}

    private static final class OuterLightning extends LightningBolt {
        OuterLightning(ServerLevel level) {
            super(EntityType.LIGHTNING_BOLT, level);
            setVisualOnly(true);
        }

        @Override public void tick() {
            // Clients render the vanilla bolt. Skip block and entity interactions on the server.
            if (tickCount >= 40) discard();
        }
    }
}
