package com.example.dragonmaid.recall;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.registries.ForgeRegistries;

/** World-owned identity and escrow, independent of the lifetime of any altar or horn. */
public final class RecallLedger extends SavedData {
    public static final String ID = "dragonmaid_recall";
    public enum State { WORLD, HORN, VOID, STONE, DEAD }
    public record Entry(UUID dragon, UUID owner, String type, String name, boolean male,
            int ageTicks, int knowledge, int knowledgeLevel, boolean humanoid, boolean injured,
            State state, String dimension, BlockPos pos, UUID holder, long generation,
            UUID token, CompoundTag snapshot) {}
    public record Transfer(UUID id, Entry before, Entry after) {}

    private final Map<UUID, Entry> entries = new HashMap<>();
    private final Map<UUID, Set<UUID>> owners = new HashMap<>();
    private final Map<UUID, Transfer> pending = new HashMap<>();
    private final Set<UUID> reserved = new HashSet<>();
    private ServerLevel storageLevel;
    private long revision;

    public static RecallLedger get(ServerLevel level) {
        ServerLevel overworld = level.getServer().overworld();
        RecallLedger ledger = overworld.getDataStorage().computeIfAbsent(RecallLedger::load, RecallLedger::new, ID);
        ledger.storageLevel = overworld;
        return ledger;
    }

    public Entry entry(UUID dragon) { return entries.get(dragon); }
    public long revision() { return revision; }
    public List<Entry> owned(UUID owner) {
        return owners.getOrDefault(owner, Set.of()).stream().map(entries::get)
                .filter(e -> e != null && e.state() != State.DEAD)
                .sorted(Comparator.comparing(Entry::name).thenComparing(e -> e.dragon().toString())).toList();
    }
    public boolean reserve(UUID dragon) { return !pending.containsKey(dragon) && reserved.add(dragon); }
    public boolean isReserved(UUID dragon) { return reserved.contains(dragon); }
    public boolean reserveRecovery(UUID dragon) { return reserved.add(dragon); }
    public void release(UUID dragon) { reserved.remove(dragon); }
    public Transfer pending(UUID dragon) { return pending.get(dragon); }
    public Collection<Transfer> pendingTransfers() { return List.copyOf(pending.values()); }

    private void put(Entry entry) {
        Entry old = entries.put(entry.dragon(), entry);
        if (old != null && !old.owner().equals(entry.owner())) {
            Set<UUID> index = owners.get(old.owner());
            if (index != null) index.remove(entry.dragon());
        }
        owners.computeIfAbsent(entry.owner(), ignored -> new HashSet<>()).add(entry.dragon());
        revision++;
        setDirty();
    }

    /** No entity serialization here; repeated feeding only replaces a compact in-memory summary. */
    public Entry observe(EntityDragonBase dragon) {
        if (!RecallTracking.supported(dragon) || dragon.getOwnerUUID() == null) return null;
        Entry old = entry(dragon.getUUID());
        if (old != null && (old.state() != State.WORLD || pending.containsKey(old.dragon())
                || !RecallTracking.matches(dragon, old))) return old;
        if (DragonForms.state(dragon).dragonmaid$isExecuted()) {
            if (old != null) markDead(dragon.getUUID());
            return entry(dragon.getUUID());
        }
        if (!dragon.isAlive() && !HumanoidLife.isInjured(dragon)) return old;
        var state = DragonForms.state(dragon);
        Entry next = new Entry(dragon.getUUID(), dragon.getOwnerUUID(),
                ForgeRegistries.ENTITY_TYPES.getKey(dragon.getType()).toString(), dragon.getName().getString(),
                dragon.isMale(), dragon.getAgeInTicks(), state.dragonmaid$getKnowledge(),
                state.dragonmaid$getKnowledgeLevel(), DragonForms.isHumanoid(dragon), HumanoidLife.isInjured(dragon),
                State.WORLD, dragon.level().dimension().location().toString(), dragon.blockPosition(), dragon.getUUID(),
                old == null ? 0 : old.generation(), old == null ? UUID.randomUUID() : old.token(), new CompoundTag());
        if (!next.equals(old)) put(next);
        RecallTracking.stamp(dragon, next);
        return next;
    }

    /** Import a previously unobserved legacy horn. An existing identity can never be overwritten. */
    public Entry importHorn(String type, CompoundTag snapshot, String dimension, BlockPos position) {
        if (!snapshot.hasUUID("UUID") || !snapshot.hasUUID("Owner")) return null;
        UUID id = snapshot.getUUID("UUID");
        if (entries.containsKey(id)) return null;
        CompoundTag maid = snapshot.getCompound("DragonMaid");
        boolean injured = com.example.dragonmaid.data.LifeStateMigration.trackedOnLoad(maid, snapshot.getInt("DeathStage"))
                && snapshot.getBoolean("ModelDead");
        if (maid.getBoolean("Executed") || !injured && (snapshot.getBoolean("ModelDead") || snapshot.getFloat("Health") <= 0)) return null;
        String name = "";
        try { Component c = Component.Serializer.fromJson(snapshot.getString("CustomName")); if (c != null) name = c.getString(); }
        catch (RuntimeException ignored) { }
        Entry imported = new Entry(id, snapshot.getUUID("Owner"), type, name, snapshot.getBoolean("Gender"),
                snapshot.getInt("AgeTicks"), maid.getInt("Knowledge"), knowledgeLevel(maid),
                maid.getBoolean("Humanoid"), injured,
                State.HORN, dimension, position, id, 1, UUID.randomUUID(), snapshot.copy());
        RecallTracking.stamp(imported.snapshot(), imported);
        put(imported);
        try { flush(); }
        catch (RuntimeException failure) {
            entries.remove(id); owners.getOrDefault(imported.owner(), new HashSet<>()).remove(id);
            revision++; setDirty(); throw failure;
        }
        return imported;
    }

    /** Preparing is durable before the source is removed. Pending records survive interrupted transfers. */
    public Transfer prepareTransfer(UUID dragon, State target, String dimension, BlockPos pos,
            UUID holder, CompoundTag authoritativeSnapshot) {
        Entry before = entry(dragon);
        if (before == null || before.state() == State.DEAD || pending.containsKey(dragon))
            throw new IllegalStateException("Dragon has no available recall identity: " + dragon);
        if (authoritativeSnapshot == null || authoritativeSnapshot.isEmpty())
            throw new IllegalArgumentException("A transfer requires an authoritative snapshot");
        Entry after = new Entry(before.dragon(), before.owner(), before.type(), before.name(), before.male(),
                before.ageTicks(), before.knowledge(), before.knowledgeLevel(), before.humanoid(), before.injured(),
                target, dimension, pos.immutable(), holder, before.generation() + 1, UUID.randomUUID(),
                authoritativeSnapshot.copy());
        RecallTracking.stamp(after.snapshot(), after);
        Transfer transfer = new Transfer(UUID.randomUUID(), before, after);
        pending.put(dragon, transfer);
        put(after);
        try { flush(); }
        catch (RuntimeException failure) { pending.remove(dragon); put(before); throw failure; }
        return transfer;
    }

    public void commitTransfer(Transfer transfer) {
        requireCurrent(transfer);
        Entry after = transfer.after();
        if (storageLevel != null && (after.state() == State.WORLD || after.state() == State.STONE))
            RecallPersistence.checkpoint(storageLevel, after);
        if (after.state() == State.WORLD) put(withSnapshot(after, new CompoundTag()));
        pending.remove(after.dragon());
        setDirty();
        try { flush(); }
        catch (RuntimeException failure) { put(after); pending.put(after.dragon(), transfer); throw failure; }
    }

    public void rollbackTransfer(Transfer transfer) {
        requireCurrent(transfer);
        put(transfer.before());
        pending.remove(transfer.before().dragon());
        try { flush(); }
        catch (RuntimeException failure) {
            put(transfer.after()); pending.put(transfer.after().dragon(), transfer); throw failure;
        }
    }

    /** Redirect a recovery with a new generation, invalidating any target saved by an earlier failed attempt. */
    public Transfer retargetRecovery(Transfer current, String dimension, BlockPos pos, UUID holder) {
        return retargetRecovery(current, dimension, pos, holder, current.after().snapshot());
    }

    /** Supply the new target's authoritative snapshot when a recall changes its state. */
    public Transfer retargetRecovery(Transfer current, String dimension, BlockPos pos, UUID holder,
                                     CompoundTag authoritativeSnapshot) {
        requireCurrent(current);
        if (authoritativeSnapshot == null || authoritativeSnapshot.isEmpty())
            throw new IllegalArgumentException("A transfer requires an authoritative snapshot");
        Entry e = current.after();
        Entry after = new Entry(e.dragon(), e.owner(), e.type(), e.name(), e.male(), e.ageTicks(), e.knowledge(),
                e.knowledgeLevel(), e.humanoid(), e.injured(), e.state(), dimension, pos.immutable(), holder,
                e.generation() + 1, UUID.randomUUID(), authoritativeSnapshot.copy());
        RecallTracking.stamp(after.snapshot(), after);
        Transfer redirected = new Transfer(current.id(), current.before(), after);
        pending.put(after.dragon(), redirected); put(after);
        try { flush(); }
        catch (RuntimeException failure) { pending.put(e.dragon(), current); put(e); throw failure; }
        return redirected;
    }

    private void requireCurrent(Transfer transfer) {
        Transfer current = pending.get(transfer.after().dragon());
        if (current == null || !current.id().equals(transfer.id())
                || current.after().generation() != transfer.after().generation()
                || !current.after().token().equals(transfer.after().token()))
            throw new IllegalStateException("Transfer is no longer current");
    }

    public void markDead(UUID dragon) {
        Entry old = entries.get(dragon);
        if (old == null || old.state() == State.DEAD) return;
        Transfer interrupted = pending.remove(dragon);
        put(new Entry(old.dragon(), old.owner(), old.type(), old.name(), old.male(), old.ageTicks(),
                old.knowledge(), old.knowledgeLevel(), old.humanoid(), false, State.DEAD, old.dimension(),
                old.pos(), old.holder(), old.generation() + 1, UUID.randomUUID(), new CompoundTag()));
        try { flush(); }
        catch (RuntimeException failure) {
            put(old); if (interrupted != null) pending.put(dragon, interrupted); throw failure;
        }
    }

    /** Updates an already authorized statue without changing its unique transfer credential. */
    public Entry observeStone(UUID dragon, UUID owner, String type, CompoundTag dragonSnapshot, Entity statue) {
        Entry old = entry(dragon);
        if (old != null && (old.state() != State.STONE || pending.containsKey(dragon)
                || !RecallTracking.matches(statue, old))) return old;
        CompoundTag outer = new CompoundTag();
        if (!statue.save(outer)) return old;
        CompoundTag maid = dragonSnapshot.getCompound("DragonMaid");
        String name = old == null ? "" : old.name();
        if (old == null) try { Component c = Component.Serializer.fromJson(dragonSnapshot.getString("CustomName"));
            if (c != null) name = c.getString(); } catch (RuntimeException ignored) { }
        Entry next = new Entry(dragon, owner, type, name, dragonSnapshot.getBoolean("Gender"),
                dragonSnapshot.getInt("AgeTicks"), maid.getInt("Knowledge"), knowledgeLevel(maid),
                maid.getBoolean("Humanoid"), com.example.dragonmaid.data.LifeStateMigration.trackedOnLoad(maid,
                        dragonSnapshot.getInt("DeathStage")) && dragonSnapshot.getBoolean("ModelDead"),
                State.STONE, statue.level().dimension().location().toString(), statue.blockPosition(), statue.getUUID(),
                old == null ? 0 : old.generation(), old == null ? UUID.randomUUID() : old.token(), outer);
        RecallTracking.stamp(statue, next);
        RecallTracking.stamp(outer, next);
        if (!next.equals(old)) put(next);
        return next;
    }

    private static Entry withSnapshot(Entry e, CompoundTag snapshot) {
        return new Entry(e.dragon(), e.owner(), e.type(), e.name(), e.male(), e.ageTicks(), e.knowledge(),
                e.knowledgeLevel(), e.humanoid(), e.injured(), e.state(), e.dimension(), e.pos(), e.holder(),
                e.generation(), e.token(), snapshot);
    }

    private static int knowledgeLevel(CompoundTag maid) {
        int xp = maid.getInt("Knowledge");
        int rank = maid.contains("KnowledgeLevel", Tag.TAG_ANY_NUMERIC) ? maid.getInt("KnowledgeLevel")
                : com.example.dragonmaid.learning.Knowledge.level(xp);
        return com.example.dragonmaid.learning.Knowledge.normalizeLevel(xp, rank);
    }

    public void flush() {
        if (storageLevel == null) return;
        // SavedData's ordinary save logs IO failures and returns normally. Critical transfers need
        // a checked, atomic file replacement before removing their only authoritative source.
        java.nio.file.Path folder = storageLevel.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data");
        java.nio.file.Path temporary = null;
        try {
            java.nio.file.Files.createDirectories(folder);
            temporary = java.nio.file.Files.createTempFile(folder, ID + "-", ".tmp");
            CompoundTag root = new CompoundTag(); root.put("data", save(new CompoundTag()));
            root.putInt("DataVersion", net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion());
            net.minecraft.nbt.NbtIo.writeCompressed(root, temporary.toFile());
            try { java.nio.file.Files.move(temporary, folder.resolve(ID + ".dat"),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                java.nio.file.Files.move(temporary, folder.resolve(ID + ".dat"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            setDirty(false);
        } catch (java.io.IOException failure) { throw new IllegalStateException("Cannot durably save the dragon recall ledger", failure); }
        finally { if (temporary != null) try { java.nio.file.Files.deleteIfExists(temporary); } catch (java.io.IOException ignored) { } }
    }

    private static CompoundTag encode(Entry e) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Dragon", e.dragon()); tag.putUUID("Owner", e.owner()); tag.putString("Type", e.type());
        tag.putString("Name", e.name()); tag.putBoolean("Male", e.male()); tag.putInt("Age", e.ageTicks());
        tag.putInt("Knowledge", e.knowledge()); tag.putInt("KnowledgeLevel", e.knowledgeLevel());
        tag.putBoolean("Humanoid", e.humanoid()); tag.putBoolean("Injured", e.injured());
        tag.putString("State", e.state().name()); tag.putString("Dimension", e.dimension());
        tag.putLong("Pos", e.pos().asLong()); if (e.holder() != null) tag.putUUID("Holder", e.holder());
        tag.putLong("Generation", e.generation()); tag.putUUID("Token", e.token());
        if (!e.snapshot().isEmpty()) tag.put("Snapshot", e.snapshot().copy());
        return tag;
    }

    private static Entry decode(CompoundTag tag) {
        return new Entry(tag.getUUID("Dragon"), tag.getUUID("Owner"), tag.getString("Type"), tag.getString("Name"),
                tag.getBoolean("Male"), tag.getInt("Age"), tag.getInt("Knowledge"), tag.getInt("KnowledgeLevel"),
                tag.getBoolean("Humanoid"), tag.getBoolean("Injured"), State.valueOf(tag.getString("State")),
                tag.getString("Dimension"), BlockPos.of(tag.getLong("Pos")),
                tag.hasUUID("Holder") ? tag.getUUID("Holder") : tag.getUUID("Dragon"),
                tag.getLong("Generation"), tag.getUUID("Token"), tag.getCompound("Snapshot").copy());
    }

    public static RecallLedger load(CompoundTag root) {
        RecallLedger ledger = new RecallLedger();
        for (Tag value : root.getList("Dragons", Tag.TAG_COMPOUND)) {
            try { ledger.put(decode((CompoundTag) value)); } catch (IllegalArgumentException ignored) { }
        }
        for (Tag value : root.getList("Pending", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) value;
            try { Transfer transfer = new Transfer(tag.getUUID("ID"), decode(tag.getCompound("Before")),
                    decode(tag.getCompound("After"))); ledger.pending.put(transfer.after().dragon(), transfer); }
            catch (IllegalArgumentException ignored) { }
        }
        return ledger;
    }

    @Override public CompoundTag save(CompoundTag root) {
        ListTag dragons = new ListTag();
        for (Entry entry : entries.values()) dragons.add(encode(entry));
        root.put("Dragons", dragons);
        ListTag transfers = new ListTag();
        for (Transfer transfer : pending.values()) {
            CompoundTag tag = new CompoundTag(); tag.putUUID("ID", transfer.id());
            tag.put("Before", encode(transfer.before())); tag.put("After", encode(transfer.after())); transfers.add(tag);
        }
        root.put("Pending", transfers);
        return root;
    }
}
