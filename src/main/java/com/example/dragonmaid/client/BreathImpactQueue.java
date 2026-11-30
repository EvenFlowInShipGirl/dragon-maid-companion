package com.example.dragonmaid.client;

import java.util.ArrayDeque;

/** Short bounded backlog: entity hits precede wall/end effects and never compete with old smoke. */
final class BreathImpactQueue<T> {
    private record Entry<T>(T value, long at) {}
    private final ArrayDeque<Entry<T>> targets = new ArrayDeque<>(), surfaces = new ArrayDeque<>();
    void clear() { targets.clear(); surfaces.clear(); }
    int size() { return targets.size() + surfaces.size(); }
    void add(T value, boolean target, long now) {
        if (size() >= 64) {
            if (!surfaces.isEmpty()) surfaces.removeFirst();
            else if (target) targets.removeFirst();
            else return;
        }
        (target ? targets : surfaces).addLast(new Entry<>(value, now));
    }
    T poll(long now) {
        for (var queue : java.util.List.of(targets, surfaces)) {
            while (!queue.isEmpty()) {
                var e = queue.removeFirst();
                if (now >= e.at && now - e.at <= 3) return e.value;
            }
        }
        return null;
    }
}
