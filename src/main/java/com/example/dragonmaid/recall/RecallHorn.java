package com.example.dragonmaid.recall;

import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.ItemDragonHorn;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

/** The horn remains a portable container, while its payload has one world-owned transfer credential. */
public final class RecallHorn {
    static final String RECEIPT = "DragonMaidRecall";
    private RecallHorn() {}

    public static InteractionResult capture(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!(target instanceof EntityDragonBase dragon) || !RecallTracking.supported(dragon)) return null;
        if (player.isSpectator() || hand != InteractionHand.MAIN_HAND || !dragon.isOwnedBy(player)) return InteractionResult.FAIL;
        // Creative Player.interactOn passes an item copy to the item callback. The transfer must
        // update the real held horn, just as IAF's native implementation does.
        ItemStack held = player.getItemInHand(hand);
        if (!(held.getItem() instanceof ItemDragonHorn) || held.getCount() != 1
                || !ItemStack.isSameItemSameTags(stack, held)) return InteractionResult.FAIL;
        if (HumanoidLife.isInjured(dragon)) {
            if (!player.level().isClientSide) player.displayClientMessage(Component.translatable("message.dragonmaid.injury_no_horn"), true);
            return InteractionResult.FAIL;
        }
        if (!dragon.isAlive() || dragon.isModelDead() || dragon.isPassenger() || dragon.isVehicle()
                || held.hasTag() && (!held.getTag().getCompound("EntityTag").isEmpty()
                        || !held.getTag().getString("DragonHornEntityID").isEmpty()))
            return InteractionResult.FAIL;
        if (!(player.level() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        RecallLedger ledger = RecallLedger.get(level);
        RecallLedger.Entry current = ledger.observe(dragon);
        if (current == null || current.state() != RecallLedger.State.WORLD || !RecallTracking.matches(dragon, current)
                || !ledger.reserve(dragon.getUUID())) return InteractionResult.FAIL;
        RecallLedger.Transfer transfer = null;
        CompoundTag oldTag = held.getTag() == null ? null : held.getTag().copy();
        boolean snapshotWritten = false;
        try {
            CompoundTag snapshot = new CompoundTag();
            if (!dragon.save(snapshot) || !snapshot.hasUUID("UUID")
                    || !dragon.getUUID().equals(snapshot.getUUID("UUID"))
                    || player.getItemInHand(hand) != held || dragon.isRemoved()) return InteractionResult.FAIL;
            transfer = ledger.prepareTransfer(dragon.getUUID(), RecallLedger.State.HORN,
                    level.dimension().location().toString(), player.blockPosition(), dragon.getUUID(), snapshot);
            CompoundTag horn = held.getOrCreateTag();
            horn.put("EntityTag", transfer.after().snapshot().copy());
            horn.putString("DragonHornEntityID", ForgeRegistries.ENTITY_TYPES.getKey(dragon.getType()).toString());
            writeReceipt(horn, transfer.after());
            snapshotWritten = true;
            if (player.getItemInHand(hand) != held)
                throw new IllegalStateException("The held horn changed during capture");
            // Keep the durable pending transfer until IAF has actually removed the source.
            // EntityDragonBase removes its multipart entities first; another mod's removal
            // callback can throw before the dragon itself is marked removed.
            dragon.discard();
            if (!dragon.isRemoved()) throw new IllegalStateException("Dragon remained in world after horn capture");
            ledger.commitTransfer(transfer);
            player.swing(hand);
            level.playSound(null, player.blockPosition(), SoundEvents.ZOMBIE_VILLAGER_CONVERTED,
                    SoundSource.NEUTRAL, 3.0F, 0.75F);
            return InteractionResult.SUCCESS;
        } catch (RuntimeException failure) {
            if (!dragon.isRemoved()) {
                // Only clear the new horn data after the ledger has durably restored WORLD.
                // If rollback itself fails, keep the pending snapshot and receipt for recovery.
                if (transfer != null && ledger.pending(dragon.getUUID()) != null) {
                    try {
                        ledger.rollbackTransfer(transfer);
                        held.setTag(oldTag);
                    } catch (RuntimeException rollbackFailure) {
                        failure.addSuppressed(rollbackFailure);
                    }
                }
                org.slf4j.LoggerFactory.getLogger("DragonMaid/Recall").error("Horn capture failed; original retained", failure);
                return InteractionResult.FAIL;
            }
            // Once the source has gone, never erase the horn or its durable pending snapshot.
            // A subsequent observe/release can commit the pending HORN transfer if this fails.
            if (transfer != null && ledger.pending(dragon.getUUID()) != null) {
                try { ledger.commitTransfer(transfer); }
                catch (RuntimeException commitFailure) { failure.addSuppressed(commitFailure); }
            }
            org.slf4j.LoggerFactory.getLogger("DragonMaid/Recall").error("Horn capture encountered an error; stored snapshot retained", failure);
            return snapshotWritten ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        } finally { ledger.release(dragon.getUUID()); }
    }

    public static InteractionResult release(UseOnContext context) {
        ItemStack stack = context.getItemInHand();
        CompoundTag horn = stack.getTag();
        if (horn == null || horn.getCompound("EntityTag").isEmpty()) return null;
        EntityType<?> type = EntityType.byString(horn.getString("DragonHornEntityID")).orElse(null);
        if (type == null || !supportedType(type)) return null;
        if (context.getClickedFace() != Direction.UP || context.getPlayer() != null && context.getPlayer().isSpectator())
            return InteractionResult.FAIL;
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        RecallLedger.Entry entry;
        try { entry = observe(stack, level, context.getClickedPos()); }
        catch (RuntimeException failure) {
            org.slf4j.LoggerFactory.getLogger("DragonMaid/Recall").warn("Horn release is waiting for storage", failure);
            if (context.getPlayer() != null) context.getPlayer().displayClientMessage(
                    Component.translatable("message.dragonmaid.recall.horn_storage"), true);
            return InteractionResult.FAIL;
        }
        if (entry == null) {
            String message = horn.getCompound("EntityTag").isEmpty() ? "horn_expired" : "horn_unverified";
            if (context.getPlayer() instanceof ServerPlayer player && !horn.getCompound("EntityTag").isEmpty()) {
                try {
                    if (RecallHornRecovery.request(player, stack)) message = "horn_checking";
                } catch (RuntimeException failure) {
                    org.slf4j.LoggerFactory.getLogger("DragonMaid/Recall").warn("Horn recovery could not start", failure);
                    message = "horn_storage";
                }
            }
            if (context.getPlayer() != null) context.getPlayer().displayClientMessage(
                    Component.translatable("message.dragonmaid.recall." + message), true);
            return InteractionResult.FAIL;
        }
        if (!level.areEntitiesLoaded(new ChunkPos(context.getClickedPos()).toLong())) {
            if (context.getPlayer() != null) context.getPlayer().displayClientMessage(
                    Component.translatable("message.dragonmaid.recall.horn_destination_loading"), true);
            return InteractionResult.FAIL;
        }
        RecallLedger ledger = RecallLedger.get(level);
        if (!ledger.reserve(entry.dragon())) return InteractionResult.FAIL;
        RecallLedger.Transfer transfer = null;
        EntityDragonBase dragon = null;
        try {
            Entity created = type.create(level);
            if (!(created instanceof EntityDragonBase loaded)) return InteractionResult.FAIL;
            dragon = loaded;
            dragon.load(entry.snapshot().copy());
            dragon.setUUID(entry.dragon());
            dragon.absMoveTo(context.getClickedPos().getX() + 0.5D, context.getClickedPos().getY() + 1,
                    context.getClickedPos().getZ() + 0.5D, 180 + context.getHorizontalDirection().toYRot(), 0);
            CompoundTag current = new CompoundTag();
            if (!dragon.save(current)) return InteractionResult.FAIL;
            transfer = ledger.prepareTransfer(entry.dragon(), RecallLedger.State.WORLD,
                    level.dimension().location().toString(), dragon.blockPosition(), dragon.getUUID(), current);
            RecallTracking.stamp(dragon, transfer.after());
            if (!level.addFreshEntity(dragon)) throw new IllegalStateException("Dragon release target was not accepted");
            ledger.commitTransfer(transfer);
            clear(stack);
            return InteractionResult.SUCCESS;
        } catch (RuntimeException failure) {
            if (transfer != null && ledger.pending(entry.dragon()) != null) {
                // UUID lookup may not yet expose an accepted entity. Only the entity's
                // removed flag proves that this particular release target is gone.
                boolean targetGone = dragon == null || dragon.isRemoved();
                if (!targetGone) {
                    try { dragon.discard(); }
                    catch (RuntimeException removalFailure) { failure.addSuppressed(removalFailure); }
                    targetGone = dragon.isRemoved();
                }
                // A live target must keep its after-generation pending. Rolling back to the
                // horn while that entity remains would allow a second dragon to be released.
                if (targetGone) {
                    try { ledger.rollbackTransfer(transfer); }
                    catch (RuntimeException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
                }
            }
            org.slf4j.LoggerFactory.getLogger("DragonMaid/Recall").error("Horn release failed; escrow retained", failure);
            return InteractionResult.FAIL;
        } finally { ledger.release(entry.dragon()); }
    }

    private static boolean supportedType(EntityType<?> type) {
        return type == com.github.alexthe666.iceandfire.entity.IafEntityRegistry.FIRE_DRAGON.get()
                || type == com.github.alexthe666.iceandfire.entity.IafEntityRegistry.ICE_DRAGON.get()
                || type == com.github.alexthe666.iceandfire.entity.IafEntityRegistry.LIGHTNING_DRAGON.get();
    }

    enum CaptureRecovery { ROLLED_BACK, READY, WAIT }

    /** Source dimension and position are those before capture, not the horn carrier's position. */
    static ServerLevel captureSource(ServerLevel level, RecallLedger.Transfer transfer) {
        ResourceLocation id = ResourceLocation.tryParse(transfer.before().dimension());
        return id == null ? null : level.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    /**
     * A pending horn transfer can follow an interrupted removal or a failed rollback. Never
     * finalize it while its old world generation is still alive, or while its source chunk's
     * entities have not loaded. This only runs for an already-pending transfer.
     */
    static CaptureRecovery recoverCapture(ServerLevel level, RecallLedger ledger, RecallLedger.Transfer transfer) {
        if (transfer.before().state() != RecallLedger.State.WORLD || transfer.after().state() != RecallLedger.State.HORN)
            return CaptureRecovery.READY;
        ServerLevel source = captureSource(level, transfer);
        if (source == null) return CaptureRecovery.WAIT;
        for (ServerLevel dimension : level.getServer().getAllLevels()) {
            Entity live = dimension.getEntity(transfer.before().dragon());
            if (live == null || live.isRemoved()) continue;
            if (!(live instanceof EntityDragonBase) || !RecallTracking.matches(live, transfer.before()))
                return CaptureRecovery.WAIT;
            ledger.rollbackTransfer(transfer);
            return CaptureRecovery.ROLLED_BACK;
        }
        return source.areEntitiesLoaded(new ChunkPos(transfer.before().pos()).toLong())
                ? CaptureRecovery.READY : CaptureRecovery.WAIT;
    }

    /** Existing item ticks provide discovery without scanning unloaded chests or serializing live dragons. */
    public static void inventoryTick(ItemStack stack, Entity carrier) {
        if (carrier.level() instanceof ServerLevel level && level.getGameTime() % 20 == 0
                && stack.getItem() instanceof ItemDragonHorn && stack.hasTag()
                && !stack.getTag().getCompound("EntityTag").isEmpty()) {
            try { observe(stack, level, carrier.blockPosition()); }
            catch (RuntimeException failure) {
                // In particular, importing a pre-altar horn may fail to flush. The item remains
                // untouched and can be imported later; an inventory tick must not crash the server.
                org.slf4j.LoggerFactory.getLogger("DragonMaid/Recall").warn("Horn discovery is waiting for storage", failure);
            }
        }
    }

    public static RecallLedger.Entry observe(ItemStack stack, ServerLevel level, net.minecraft.core.BlockPos pos) {
        CompoundTag horn = stack.getTag();
        if (horn == null) return null;
        CompoundTag snapshot = horn.getCompound("EntityTag");
        if (snapshot.isEmpty() || !snapshot.hasUUID("Owner") || !snapshot.hasUUID("UUID")) return null;
        String type = horn.getString("DragonHornEntityID");
        EntityType<?> entityType = EntityType.byString(type).orElse(null);
        if (entityType == null || !supportedType(entityType)) return null;
        UUID id = horn.hasUUID("EntityUUID") ? horn.getUUID("EntityUUID") : snapshot.getUUID("UUID");
        RecallLedger ledger = RecallLedger.get(level);
        RecallLedger.Entry entry = ledger.entry(id);
        if (entry == null) {
            CompoundTag migration = snapshot.copy(); migration.putUUID("UUID", id);
            try { entry = ledger.importHorn(type, migration, level.dimension().location().toString(), pos); }
            catch (RuntimeException failure) {
                // importHorn restores its ledger entry on flush failure. Do not mutate the only
                // legacy horn snapshot until that import has been persisted successfully.
                org.slf4j.LoggerFactory.getLogger("DragonMaid/Recall").warn("Legacy horn import is waiting for storage", failure);
                return null;
            }
            if (entry != null) { horn.put("EntityTag", entry.snapshot().copy()); writeReceipt(horn, entry); }
        }
        CompoundTag receipt = horn.getCompound(RECEIPT);
        RecallLedger.Transfer outstanding = ledger.pending(id);
        if (outstanding != null && outstanding.before().state() == RecallLedger.State.HORN
                && outstanding.after().state() == RecallLedger.State.WORLD
                && matchesReceipt(receipt, outstanding.before())) {
            // The original horn is the before-generation of an interrupted release. It must
            // stay intact but cannot be used until that pending transfer is resolved.
            return null;
        }
        if (entry == null || entry.state() != RecallLedger.State.HORN || ledger.pending(id) != null
                || !matchesReceipt(receipt, entry)) {
            // A pending capture may have committed its item before an interrupted server save.
            RecallLedger.Transfer pending = ledger.pending(id);
            if (entry != null && pending != null && entry.state() == RecallLedger.State.HORN
                    && matchesReceipt(receipt, entry)) {
                // A recall request owns this transfer until its ticket is released.
                if (ledger.isReserved(id)) return null;
                try {
                    CaptureRecovery recovery = recoverCapture(level, ledger, pending);
                    if (recovery == CaptureRecovery.WAIT) return null;
                    if (recovery == CaptureRecovery.ROLLED_BACK) { clear(stack); return null; }
                    ledger.commitTransfer(pending);
                    return ledger.entry(id);
                } catch (RuntimeException failure) {
                    // The item and ledger remain authoritative while storage is unavailable;
                    // an inventory tick must never crash the server or destroy the receipt.
                    org.slf4j.LoggerFactory.getLogger("DragonMaid/Recall").warn("Horn recovery is waiting for storage", failure);
                    return null;
                }
            }
            clear(stack); return null;
        }
        return entry;
    }

    static boolean matchesReceipt(CompoundTag receipt, RecallLedger.Entry entry) {
        return receipt.hasUUID("Dragon") && entry.dragon().equals(receipt.getUUID("Dragon"))
                && receipt.hasUUID("Token") && entry.token().equals(receipt.getUUID("Token"))
                && receipt.getLong("Generation") == entry.generation();
    }

    private static void writeReceipt(CompoundTag horn, RecallLedger.Entry entry) {
        CompoundTag receipt = new CompoundTag(); receipt.putUUID("Dragon", entry.dragon());
        receipt.putLong("Generation", entry.generation()); receipt.putUUID("Token", entry.token());
        horn.put(RECEIPT, receipt);
    }
    public static void clear(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag != null) { tag.remove("DragonHornEntityID"); tag.remove("EntityTag"); tag.remove("EntityUUID"); tag.remove(RECEIPT); }
    }
}
