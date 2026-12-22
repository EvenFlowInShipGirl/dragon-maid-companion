package com.example.dragonmaid.learning;

/** Knowledge experience; the first rank follows learning, later ranks require KnowledgeUpgrades. */
public final class Knowledge {
    public static final int MAX_LEVEL = 5;
    public static final int CURRENT_MAX_LEVEL = 3;
    public static final int HUMAN_THRESHOLD = 300;
    public static final int SECOND_THRESHOLD = 1_000;
    public static final int MAX_KNOWLEDGE = 10_000;
    /** Stop new learning here without truncating historical save values. */
    public static final int LEARNING_MAX = 2_500;
    private static final int[] THRESHOLDS = {HUMAN_THRESHOLD, SECOND_THRESHOLD, LEARNING_MAX, 5_500, MAX_KNOWLEDGE};

    private Knowledge() {}

    public static int clamp(int total) { return Math.max(0, Math.min(MAX_KNOWLEDGE, total)); }

    /** A click pauses at the next experience milestone, even if advancement books are still owed. */
    public static int batchLimit(int total) {
        if (total >= LEARNING_MAX) return LEARNING_MAX;
        for (int threshold : THRESHOLDS) if (threshold > total) return Math.min(LEARNING_MAX, threshold);
        return LEARNING_MAX;
    }

    /** Historical experience-only ranks, retained for saves without a stored rank. */
    public static int level(int total) {
        int result = 0;
        for (int threshold : THRESHOLDS) if (total >= threshold) result++;
        return result;
    }

    /** Correct the former default rank one without granting later ranks from experience alone. */
    public static int normalizeLevel(int total, int rank) {
        int bounded = Math.max(0, Math.min(MAX_LEVEL, rank));
        if (bounded > 1) return bounded;
        return clamp(total) >= HUMAN_THRESHOLD ? 1 : 0;
    }

    public static int itemsToConsume(int total, int available, int perItem) {
        return itemsToConsume(total, available, perItem, HUMAN_THRESHOLD);
    }

    public static int itemsToConsume(int total, int available, int perItem, int limit) {
        limit = clamp(limit);
        if (available <= 0 || perItem <= 0 || total >= limit) return 0;
        long missing = limit - (long) clamp(total);
        return (int) Math.min(available, (missing + perItem - 1L) / perItem);
    }

    public static int afterLearning(int total, int consumed, int perItem) {
        return afterLearning(total, consumed, perItem, HUMAN_THRESHOLD);
    }

    public static int afterLearning(int total, int consumed, int perItem, int limit) {
        limit = clamp(limit);
        if (consumed <= 0 || perItem <= 0 || total >= limit) return clamp(total);
        return (int) Math.min(limit, clamp(total) + (long) consumed * perItem);
    }
}
