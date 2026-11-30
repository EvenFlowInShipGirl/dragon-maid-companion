package com.example.dragonmaid.petrification;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** One current petrification record per dragon, shared by all dimensions of this save. */
public final class PetrificationLedger extends SavedData {
    public static final String ID = "dragonmaid_petrification";
    private final Map<UUID, Entry> entries = new HashMap<>();
    private final Set<UUID> reserved = new HashSet<>();
    private ServerLevel storageLevel;

    public record Entry(UUID dragon, UUID token, String type, CompoundTag snapshot, boolean active) {}

    public static PetrificationLedger get(ServerLevel level) {
        PetrificationLedger ledger = level.getServer().overworld().getDataStorage()
                .computeIfAbsent(PetrificationLedger::load, PetrificationLedger::new, ID);
        ledger.storageLevel = level.getServer().overworld();
        return ledger;
    }

    public static PetrificationLedger load(CompoundTag root) {
        PetrificationLedger ledger = new PetrificationLedger();
        for (Tag value : root.getList("Dragons", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) value;
            if (!tag.hasUUID("Dragon") || !tag.hasUUID("Token")) continue;
            UUID dragon = tag.getUUID("Dragon");
            ledger.entries.put(dragon, new Entry(dragon, tag.getUUID("Token"), tag.getString("Type"),
                    tag.getCompound("Snapshot").copy(), tag.getBoolean("Active")));
        }
        return ledger;
    }

    @Override public CompoundTag save(CompoundTag root) {
        ListTag list = new ListTag();
        for (Entry entry : entries.values()) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Dragon", entry.dragon());
            tag.putUUID("Token", entry.token());
            tag.putString("Type", entry.type());
            tag.putBoolean("Active", entry.active());
            if (entry.active()) tag.put("Snapshot", entry.snapshot().copy());
            list.add(tag);
        }
        root.put("Dragons", list);
        return root;
    }

    public Entry entry(UUID dragon) { return entries.get(dragon); }

    public boolean active(UUID dragon) {
        Entry entry = entries.get(dragon);
        return entry != null && entry.active();
    }

    public boolean reserve(UUID dragon) { return reserved.add(dragon); }
    public void release(UUID dragon) { reserved.remove(dragon); }

    public void capture(Entry entry) {
        entries.put(entry.dragon(), entry);
        setDirty();
    }

    public void complete(Entry entry) {
        // Retain only the latest token after restoration. Old/cloned statues can never restore it again.
        entries.put(entry.dragon(), new Entry(entry.dragon(), entry.token(), entry.type(), new CompoundTag(), false));
        setDirty();
    }

    public void rollbackCapture(UUID dragon, Entry previous) {
        if (previous == null) entries.remove(dragon);
        else entries.put(dragon, previous);
        setDirty();
    }

    public void flush() {
        if (storageLevel == null) return;
        java.nio.file.Path folder = storageLevel.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data");
        java.nio.file.Path temporary = null;
        try {
            java.nio.file.Files.createDirectories(folder);
            temporary = java.nio.file.Files.createTempFile(folder, ID + "-", ".tmp");
            CompoundTag root = new CompoundTag(); root.put("data", save(new CompoundTag()));
            root.putInt("DataVersion", net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion());
            net.minecraft.nbt.NbtIo.writeCompressed(root, temporary.toFile());
            try { java.nio.file.Files.move(temporary, folder.resolve(ID + ".dat"), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                java.nio.file.Files.move(temporary, folder.resolve(ID + ".dat"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            setDirty(false);
        } catch (java.io.IOException failure) { throw new IllegalStateException("Cannot save petrification identity", failure); }
        finally { if (temporary != null) try { java.nio.file.Files.deleteIfExists(temporary); } catch (java.io.IOException ignored) {} }
    }
}
