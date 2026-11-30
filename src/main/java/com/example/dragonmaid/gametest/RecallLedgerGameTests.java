package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.example.dragonmaid.recall.RecallHorn;
import com.example.dragonmaid.recall.RecallLedger;
import com.example.dragonmaid.recall.RecallTracking;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class RecallLedgerGameTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void hornTransferPreservesIdentityAndExpiresCopies(GameTestHelper h) {
        Fixture f = new Fixture(h);
        h.runAfterDelay(5, () -> {
            try (f) {
                EntityDragonBase dragon = f.dragon(true);
                UUID id = dragon.getUUID();
                ItemStack horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get());
                f.owner.setItemInHand(InteractionHand.MAIN_HAND, horn);
                h.assertTrue(horn.getItem().interactLivingEntity(horn, f.owner, dragon, InteractionHand.MAIN_HAND) == InteractionResult.SUCCESS,
                        "Could not capture an owned healthy dragon");
                RecallLedger ledger = RecallLedger.get(h.getLevel());
                h.assertTrue(dragon.isRemoved() && ledger.entry(id).state() == RecallLedger.State.HORN, "Horn escrow missing");
                h.assertTrue(ledger.entry(id).snapshot().getInt("AgeTicks") == 60 * 24000, "Exact age was not escrowed");
                ItemStack copy = horn.copy();
                UseOnContext use = new UseOnContext(f.owner, InteractionHand.MAIN_HAND,
                        new BlockHitResult(f.owner.position(), Direction.UP, f.owner.blockPosition().below(), false));
                h.assertTrue(horn.getItem().useOn(use) == InteractionResult.SUCCESS, "Could not release horn escrow");
                Entity loaded = h.getLevel().getEntity(id);
                h.assertTrue(loaded instanceof EntityDragonBase && RecallTracking.matches(loaded, ledger.entry(id)),
                        "Released identity/generation mismatch");
                f.entities.add(loaded);
                h.assertTrue(ledger.entry(id).state() == RecallLedger.State.WORLD && ledger.entry(id).snapshot().isEmpty(),
                        "World entry retained an ordinary stale full snapshot");
                h.assertTrue(RecallHorn.observe(copy, h.getLevel(), f.owner.blockPosition()) == null
                        && copy.getTag().getCompound("EntityTag").isEmpty(), "Copied old horn could release a duplicate");
                h.assertTrue(horn.getTag().getCompound("EntityTag").isEmpty(), "Released horn did not become empty");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void legacyHornImportAndPendingPersistence(GameTestHelper h) {
        try (Fixture f = new Fixture(h)) {
            EntityDragonBase unobserved = f.dragon(false);
            CompoundTag snapshot = unobserved.saveWithoutId(new CompoundTag());
            snapshot.putString("id", "iceandfire:ice_dragon");
            ItemStack original = new ItemStack(IafItemRegistry.DRAGON_HORN.get());
            original.getOrCreateTag().putString("DragonHornEntityID", "iceandfire:ice_dragon");
            original.getOrCreateTag().put("EntityTag", snapshot);
            ItemStack stale = original.copy();
            RecallLedger.Entry entry = RecallHorn.observe(original, h.getLevel(), f.owner.blockPosition());
            h.assertTrue(entry != null && entry.state() == RecallLedger.State.HORN, "Legacy owned horn was not imported");
            h.assertTrue(RecallHorn.observe(stale, h.getLevel(), f.owner.blockPosition()) == null, "Legacy duplicate was imported twice");
            RecallLedger ledger = RecallLedger.get(h.getLevel());
            RecallLedger.Transfer transfer = ledger.prepareTransfer(entry.dragon(), RecallLedger.State.WORLD,
                    entry.dimension(), entry.pos(), entry.dragon(), entry.snapshot());
            RecallLedger restored = RecallLedger.load(ledger.save(new CompoundTag()));
            h.assertTrue(restored.pending(entry.dragon()) != null && restored.entry(entry.dragon()).generation() == entry.generation() + 1,
                    "Interrupted transaction did not survive SavedData round trip");
            h.assertTrue(restored.pending(entry.dragon()).before().state() == RecallLedger.State.HORN
                    && restored.pending(entry.dragon()).after().snapshot().hasUUID("UUID"), "Recovery lost authoritative source data");
            CompoundTag previousAttempt = transfer.after().snapshot().copy();
            RecallLedger.Transfer redirected = ledger.retargetRecovery(transfer, entry.dimension(), entry.pos().offset(32, 0, 0), entry.dragon());
            h.assertTrue(redirected.after().generation() > transfer.after().generation()
                    && !RecallTracking.matches(previousAttempt, redirected.after()), "Recovery retarget retained a previously saved target credential");
            ledger.rollbackTransfer(redirected);
            h.assertTrue(RecallHorn.observe(original, h.getLevel(), entry.pos()) != null, "Rollback invalidated the original horn");
            RecallLedger invalid = new RecallLedger();
            CompoundTag noOwner = snapshot.copy(); noOwner.remove("Owner");
            h.assertTrue(invalid.importHorn(entry.type(), noOwner, entry.dimension(), entry.pos()) == null, "Unowned dragon imported");
            CompoundTag executed = snapshot.copy(); executed.getCompound("DragonMaid").putBoolean("Executed", true);
            h.assertTrue(invalid.importHorn(entry.type(), executed, entry.dimension(), entry.pos()) == null, "Executed dragon imported");
            CompoundTag corpse = snapshot.copy(); corpse.putBoolean("ModelDead", true); corpse.putFloat("Health", 0);
            corpse.getCompound("DragonMaid").putBoolean("LifeTracked", false);
            h.assertTrue(invalid.importHorn(entry.type(), corpse, entry.dimension(), entry.pos()) == null, "Permanent corpse imported");
            h.assertTrue(invalid.owned(f.owner.getUUID()).isEmpty(), "Rejected dragons leaked into the owner index");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void voidEscrowRetainsInjuryAndExecutionIsPermanent(GameTestHelper h) {
        try (Fixture f = new Fixture(h)) {
            EntityDragonBase healthy = f.dragon(true);
            healthy.setPos(healthy.getX(), h.getLevel().getMinBuildHeight() - 80, healthy.getZ());
            healthy.checkBelowWorld();
            RecallLedger ledger = RecallLedger.get(h.getLevel());
            RecallLedger.Entry entry = ledger.entry(healthy.getUUID());
            h.assertTrue(healthy.isRemoved() && entry.state() == RecallLedger.State.VOID && entry.injured(),
                    "Healthy void dragon did not enter recoverable injury escrow");
            h.assertTrue(entry.snapshot().getFloat("Health") == 0 && entry.snapshot().getCompound("DragonMaid").getBoolean("Humanoid"),
                    "Void escrow lost health or form");
            EntityDragonBase injured = f.dragon(true);
            injured.setHealth(0); injured.setModelDead(true); injured.setHealth(7);
            h.assertTrue(HumanoidLife.isInjured(injured) && RecallTracking.rescueVoid(injured), "Existing injury not rescued");
            h.assertTrue(ledger.entry(injured.getUUID()).snapshot().getFloat("Health") == 7, "Existing injury health was overwritten");
            EntityDragonBase executed = f.dragon(true);
            CompoundTag old = executed.saveWithoutId(new CompoundTag());
            DragonForms.state(executed).dragonmaid$setExecuted(true);
            h.assertTrue(ledger.entry(executed.getUUID()).state() == RecallLedger.State.DEAD
                    && ledger.owned(f.owner.getUUID()).stream().noneMatch(e -> e.dragon().equals(executed.getUUID())),
                    "Executed dragon remains recallable");
            executed.discard();
            EntityDragonBase stale = IafEntityRegistry.ICE_DRAGON.get().create(h.getLevel());
            stale.load(old); f.entities.add(stale);
            h.assertTrue(!h.getLevel().addFreshEntity(stale), "An old pre-execution copy was admitted");
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void rapidGrowthCoalescesSummaryWithoutSnapshot(GameTestHelper h) {
        Fixture f = new Fixture(h);
        EntityDragonBase dragon = f.dragon(true);
        RecallLedger ledger = RecallLedger.get(h.getLevel());
        int initial = ledger.entry(dragon.getUUID()).ageTicks();
        for (int i = 0; i < 120; i++) dragon.growDragon(1);
        h.assertTrue(ledger.entry(dragon.getUUID()).ageTicks() == initial, "Each meal synchronously rewrote the summary");
        h.runAfterDelay(3, () -> {
            try (f) {
                RecallLedger.Entry entry = ledger.entry(dragon.getUUID());
                h.assertTrue(entry.ageTicks() / 24000 == 180 && entry.snapshot().isEmpty(),
                        "Coalesced growth did not retain final age or created unnecessary full snapshots");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void nativeNaturalDayBoundaryUpdatesSummary(GameTestHelper h) {
        Fixture f = new Fixture(h);
        EntityDragonBase dragon = f.dragon(true);
        dragon.setAgeInTicks(61 * 24000 - 1);
        RecallLedger ledger = RecallLedger.get(h.getLevel());
        ledger.observe(dragon);
        new com.github.alexthe666.iceandfire.entity.IafDragonLogic(dragon).updateDragonServer();
        h.assertTrue(dragon.getAgeInTicks() == 61 * 24000, "Native server logic did not cross the day boundary");
        h.assertTrue(ledger.entry(dragon.getUUID()).ageTicks() == 61 * 24000 - 1, "Natural growth bypassed event coalescing");
        h.runAfterDelay(3, () -> {
            try (f) {
                h.assertTrue(ledger.entry(dragon.getUUID()).ageTicks() / 24000 == 61
                        && ledger.entry(dragon.getUUID()).snapshot().isEmpty(), "Natural daily growth summary was not updated");
            }
            h.succeed();
        });
    }

    private static final class Fixture implements AutoCloseable {
        final GameTestHelper h;
        final ServerPlayer owner;
        final List<Entity> entities = new ArrayList<>();
        Fixture(GameTestHelper h) {
            this.h = h;
            owner = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "RecallLedgerQA"));
            owner.setPos(h.absoluteVec(new Vec3(4.5, 20, 4.5)));
            owner.setGameMode(GameType.SURVIVAL);
            h.getLevel().addNewPlayer(owner);
        }
        EntityDragonBase dragon(boolean spawn) {
            EntityDragonBase dragon = IafEntityRegistry.ICE_DRAGON.get().create(h.getLevel());
            entities.add(dragon); dragon.tame(owner); dragon.setAgeInDays(60); dragon.growDragon(0);
            dragon.setCustomName(Component.literal("Recall Ledger QA")); dragon.setNoAi(true); dragon.setNoGravity(true);
            dragon.setPos(owner.position()); dragon.setOnGround(true);
            DragonForms.state(dragon).dragonmaid$setKnowledge(300);
            DragonForms.state(dragon).dragonmaid$setHumanoid(true);
            if (spawn) h.assertTrue(h.getLevel().addFreshEntity(dragon), "Fixture dragon did not spawn");
            return dragon;
        }
        @Override public void close() {
            entities.forEach(entity -> { if (!entity.isRemoved()) entity.discard(); });
            h.getLevel().removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
        }
    }
}
