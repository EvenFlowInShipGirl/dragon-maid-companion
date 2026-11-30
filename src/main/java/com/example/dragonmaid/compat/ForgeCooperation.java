package com.example.dragonmaid.compat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.GuardEscort;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.mixin.DragonForgeInputAccessor;
import com.github.alexthe666.iceandfire.IceAndFire;
import com.github.alexthe666.iceandfire.block.IafBlockRegistry;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.tile.TileEntityDragonforge;
import com.github.alexthe666.iceandfire.entity.tile.TileEntityDragonforgeInput;
import com.github.alexthe666.iceandfire.message.MessageUpdateDragonforge;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Add a single unit per additional dragon while keeping IAF's ordinary first hit. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class ForgeCooperation {
    // No entity, block entity, level or player references are held by the values.
    private static final Map<TileEntityDragonforge, Batch> PENDING = new WeakHashMap<>();

    private static final class Batch {
        final long tick;
        final int startCookTime;
        final ItemStack input;
        final ItemStack blood;
        final ItemStack output;
        final Set<UUID> dragons = new HashSet<>();

        Batch(long tick, TileEntityDragonforge core) {
            this.tick = tick;
            this.startCookTime = core.cookTime;
            this.input = core.getItem(0).copy();
            this.blood = core.getItem(1).copy();
            this.output = core.getItem(2).copy();
        }
    }

    private ForgeCooperation() {}

    /** Preserve the original native collision, then credit its actual dragon if appropriate. */
    public static void fuelNative(TileEntityDragonforgeInput input, EntityDragonBase dragon) {
        input.onHitWithFlame();
        if (!(input.getLevel() instanceof ServerLevel level) || dragon.level() != level) return;
        TileEntityDragonforge core = ((DragonForgeInputAccessor) input).dragonmaid$getForgeCore();
        if (core != null) record(core, input, dragon);
    }

    /** Human-form work already validates its selected input; keep its original power call. */
    public static void fuelHuman(TileEntityDragonforge core, EntityDragonBase dragon) {
        core.transferPower(1);
        if (!(core.getLevel() instanceof ServerLevel level) || dragon.level() != level
                || dragon.burningTarget == null || !level.hasChunkAt(dragon.burningTarget)) return;
        if (level.getBlockEntity(dragon.burningTarget) instanceof TileEntityDragonforgeInput input)
            record(core, input, dragon);
    }

    private static void record(TileEntityDragonforge core, TileEntityDragonforgeInput input, EntityDragonBase dragon) {
        if (!(core.getLevel() instanceof ServerLevel level) || input.getLevel() != level || dragon.level() != level) return;
        long now = level.getGameTime();
        Batch batch = PENDING.get(core);
        // Native breath can collide with the same input many times in one tick. Once a
        // valid hit is recorded, do not repeat the structure and visibility checks.
        if (batch != null && batch.tick == now && batch.dragons.contains(dragon.getUUID())) return;
        if (!level.hasChunkAt(core.getBlockPos()) || level.getBlockEntity(core.getBlockPos()) != core
                || !level.hasChunkAt(input.getBlockPos()) || level.getBlockEntity(input.getBlockPos()) != input
                || dragon.isRemoved() || !dragon.isAlive() || dragon.isModelDead() || dragon.isBaby()
                || (DragonForms.isHumanoid(dragon) && dragon.getDragonStage() < 3)
                || dragon.burningTarget == null || !dragon.burningTarget.equals(input.getBlockPos())
                || !core.assembled() || !core.canSmelt()) return;
        boolean tameOrPhysicallyChained = dragon.isTame() || GuardEscort.hasChain(dragon);
        if (!tameOrPhysicallyChained || (DragonForms.isHumanoid(dragon) && !dragon.isTame())) return;
        var block = level.getBlockState(input.getBlockPos()).getBlock();
        int type = block == IafBlockRegistry.DRAGONFORGE_FIRE_INPUT.get() ? 0
                : block == IafBlockRegistry.DRAGONFORGE_ICE_INPUT.get() ? 1
                : block == IafBlockRegistry.DRAGONFORGE_LIGHTNING_INPUT.get() ? 2 : -1;
        if (type < 0 || type != dragon.dragonType.getIntFromType()
                || type != core.getFireType(core.getBlockState().getBlock())) return;
        Vec3 target = Vec3.atCenterOf(input.getBlockPos());
        // Match the forge target selector's eye-origin visibility test in both forms.
        Vec3 source = dragon.getEyePosition();
        var hit = level.clip(new ClipContext(source, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, dragon));
        if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(input.getBlockPos())) return;
        if (batch == null || batch.tick != now) {
            batch = new Batch(now, core);
            PENDING.put(core, batch);
        }
        batch.dragons.add(dragon.getUUID());
    }

    private static boolean sameStack(ItemStack a, ItemStack b) {
        return a.getCount() == b.getCount() && ItemStack.isSameItemSameTags(a, b);
    }

    /** Flush once after this world's entity and block-entity ticks, independent of their order. */
    @SubscribeEvent
    public static void afterWorldTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        Iterator<Map.Entry<TileEntityDragonforge, Batch>> iterator = PENDING.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            TileEntityDragonforge core = entry.getKey();
            Batch batch = entry.getValue();
            if (core == null || core.getLevel() == null || core.isRemoved()) { iterator.remove(); continue; }
            if (core.getLevel() != level) continue;
            iterator.remove();
            if (batch.tick != level.getGameTime() || batch.dragons.size() < 2 || !level.hasChunkAt(core.getBlockPos())
                    || level.getBlockEntity(core.getBlockPos()) != core || !core.assembled() || !core.canSmelt()
                    || core.cookTime <= 0 || core.cookTime < batch.startCookTime
                    || !sameStack(batch.input, core.getItem(0)) || !sameStack(batch.blood, core.getItem(1))
                    || !sameStack(batch.output, core.getItem(2))) continue;
            // Never invoke smeltItem here: original core ticking owns recipe completion and consumption.
            int limit = core.getMaxCookTime() - 1;
            if (limit <= core.cookTime) continue;
            int extra = batch.dragons.size() - 1;
            core.cookTime += Math.min(extra, limit - core.cookTime);
            core.setChanged();
            IceAndFire.sendMSGToAll(new MessageUpdateDragonforge(core.getBlockPos().asLong(), core.cookTime));
        }
    }
}
