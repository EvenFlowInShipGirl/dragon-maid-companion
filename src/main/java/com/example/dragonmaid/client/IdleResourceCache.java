package com.example.dragonmaid.client;

import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Single-threaded LRU with monotonic idle expiry; disposal may be deferred by its owner. */
final class IdleResourceCache<K, V> {
    private static final class Entry<V> {
        final V value;
        long lastUsed;

        Entry(V value, long now) { this.value = value; lastUsed = now; }
    }

    private final int capacity;
    private final long idleTime;
    private final Consumer<V> retire;
    private final LinkedHashMap<K, Entry<V>> entries = new LinkedHashMap<>(16, .75F, true);

    IdleResourceCache(int capacity, long idleTime, Consumer<V> retire) {
        if (capacity < 1 || idleTime < 1) throw new IllegalArgumentException("Positive resource capacity and idle time required");
        this.capacity = capacity;
        this.idleTime = idleTime;
        this.retire = Objects.requireNonNull(retire);
    }

    V get(K key, long now, Supplier<V> create) {
        Entry<V> entry = entries.get(key);
        if (entry != null) {
            entry.lastUsed = now;
            return entry.value;
        }
        V value = Objects.requireNonNull(create.get());
        entries.put(key, new Entry<>(value, now));
        while (entries.size() > capacity) removeOldest();
        return value;
    }

    void evictIdle(long now) {
        var iterator = entries.entrySet().iterator();
        while (iterator.hasNext()) {
            Entry<V> entry = iterator.next().getValue();
            if (now - entry.lastUsed < idleTime) break;
            iterator.remove();
            retire.accept(entry.value);
        }
    }

    void clear() {
        for (Entry<V> entry : entries.values()) retire.accept(entry.value);
        entries.clear();
    }

    int size() { return entries.size(); }

    private void removeOldest() {
        var iterator = entries.entrySet().iterator();
        Entry<V> entry = iterator.next().getValue();
        iterator.remove();
        retire.accept(entry.value);
    }
}
