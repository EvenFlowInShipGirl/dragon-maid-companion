package com.example.dragonmaid.combat;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** Short obstruction grace and bounded retry memory, owned by one humanoid target goal. */
public final class GuardTargetProgress {
    public static final int CHECK_INTERVAL_TICKS = 10;
    public static final int STALLED_TICKS = 200;
    public static final int MAX_SEEK_TICKS = 600;
    public static final int RETRY_TICKS = 200;
    private static final int MAX_DEFERRED_TARGETS = 32;
    private static final double MOVEMENT_PROGRESS_SQR = 0.25 * 0.25;

    /** These timestamps belong to different actors; compare changes, never their absolute values. */
    public record ThreatState(int selfHit, int ownerHit, int ownerAttack, long companionHit) {
        public ThreatState(int selfHit, int ownerHit, int ownerAttack) {
            this(selfHit, ownerHit, ownerAttack, -1);
        }
        public static final ThreatState NONE = new ThreatState(-1, -1, -1);

        private boolean isNewerThan(ThreatState previous) {
            return selfHit >= 0 && selfHit != previous.selfHit
                    || ownerHit >= 0 && ownerHit != previous.ownerHit
                    || ownerAttack >= 0 && ownerAttack != previous.ownerAttack
                    || companionHit >= 0 && companionHit != previous.companionHit;
        }
    }

    private record Deferred(int since, ThreatState threats) {}
    private final Map<UUID, Deferred> deferred = new LinkedHashMap<>();
    private UUID observedTarget;
    private int startedSeeking;
    private int lastProgress;
    private int lastObservation;
    private Vec3 progressPosition;

    /** A usable attack position counts even while the actual ability is cooling down. */
    public boolean shouldAbandon(UUID target, int tick, Vec3 position, boolean attackOpportunity, boolean navigating) {
        if (!target.equals(observedTarget) || tick < lastObservation || attackOpportunity) {
            observedTarget = target;
            startedSeeking = lastProgress = tick;
            progressPosition = position;
        } else if (navigating && progressPosition.distanceToSqr(position) >= MOVEMENT_PROGRESS_SQR) {
            lastProgress = tick;
            progressPosition = position;
        }
        lastObservation = tick;
        // Movement permits a detour, but repeated walking around the same obstruction is not endless progress.
        return tick - lastProgress >= STALLED_TICKS || tick - startedSeeking >= MAX_SEEK_TICKS;
    }

    public void defer(UUID target, int tick, ThreatState threats) {
        prune(tick);
        deferred.remove(target);
        deferred.put(target, new Deferred(tick, threats));
        while (deferred.size() > MAX_DEFERRED_TARGETS) deferred.remove(deferred.keySet().iterator().next());
        forgetTarget();
    }

    public boolean isDeferred(UUID target, int tick) {
        prune(tick);
        return deferred.containsKey(target);
    }

    public boolean maySelect(UUID target, int tick, boolean attackOpportunity, ThreatState threats) {
        prune(tick);
        Deferred previous = deferred.get(target);
        if (previous == null) return true;
        if (attackOpportunity || threats.isNewerThan(previous.threats())) {
            deferred.remove(target);
            return true;
        }
        return false;
    }

    private void prune(int tick) {
        Iterator<Deferred> entries = deferred.values().iterator();
        while (entries.hasNext()) {
            int since = entries.next().since();
            if (tick < since || tick - since >= RETRY_TICKS) entries.remove();
        }
    }

    public void forgetTarget() {
        observedTarget = null;
        progressPosition = null;
    }

    public void reset() {
        forgetTarget();
        deferred.clear();
    }
}
