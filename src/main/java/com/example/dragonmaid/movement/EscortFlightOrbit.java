package com.example.dragonmaid.movement;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Shared server-side reservations for companions escorting the same player in flight. */
final class EscortFlightOrbit {
    private static final int POSITIONS_PER_RING = 8;
    private static final int RESERVATION_TICKS = 80;
    private static final double SECTOR = Math.PI * 2 / POSITIONS_PER_RING;
    private static final Map<Player, Formation> FORMATIONS = new WeakHashMap<>();

    private EscortFlightOrbit() {}

    static Vec3 offset(Player owner, UUID dragon, Vec3 relative, long time, boolean hovering, RandomSource random) {
        Formation formation = FORMATIONS.computeIfAbsent(owner, ignored -> new Formation());
        Reservation reservation = formation.reserve(dragon, relative, time);
        if (!hovering) reservation.nextShift = 0;
        else if (reservation.nextShift == 0) reservation.schedule(time, random);
        else if (time >= reservation.nextShift) reservation.shift(time, random);
        int ring = reservation.slot / POSITIONS_PER_RING;
        double radius = 5 + ring * 4 + reservation.radiusShift;
        double angle = angleOf(reservation.slot) + reservation.angleShift;
        double height = .6 + ring * 1.4 + .35 * (reservation.slot % 2) + reservation.heightShift;
        return new Vec3(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
    }

    private static double angleOf(int slot) {
        return (slot % POSITIONS_PER_RING + .5 * (slot / POSITIONS_PER_RING % 2)) * SECTOR;
    }

    static void release(Player owner, UUID dragon) {
        Formation formation = FORMATIONS.get(owner);
        if (formation != null) {
            formation.reservations.remove(dragon);
            if (formation.reservations.isEmpty()) FORMATIONS.remove(owner);
        }
    }

    private static final class Formation {
        private final Map<UUID, Reservation> reservations = new HashMap<>();
        private long nextPrune;

        Reservation reserve(UUID dragon, Vec3 relative, long time) {
            // A dragon can unload without a release callback. Reclaim expired slots once
            // per second for the whole formation, during the existing flight planning pass.
            if (time >= nextPrune) {
                reservations.values().removeIf(reservation -> time >= reservation.expires);
                nextPrune = time + 20;
            }
            Reservation existing = reservations.get(dragon);
            if (existing != null) {
                existing.expires = time + RESERVATION_TICKS;
                return existing;
            }

            BitSet occupied = new BitSet();
            for (Reservation reservation : reservations.values()) occupied.set(reservation.slot);
            int first = occupied.nextClearBit(0);
            int ring = first / POSITIONS_PER_RING;
            int end = (ring + 1) * POSITIONS_PER_RING;
            double currentAngle = Math.atan2(relative.z, relative.x);
            int slot = first;
            double closest = Double.POSITIVE_INFINITY;
            for (int candidate = first; candidate < end; candidate = occupied.nextClearBit(candidate + 1)) {
                double difference = Math.abs(Mth.wrapDegrees(Math.toDegrees(
                        currentAngle - angleOf(candidate))));
                if (difference < closest) {
                    closest = difference;
                    slot = candidate;
                }
            }
            Reservation reservation = new Reservation(slot, time + RESERVATION_TICKS);
            reservations.put(dragon, reservation);
            return reservation;
        }
    }

    private static final class Reservation {
        private final int slot;
        private long expires;
        private long nextShift;
        private double angleShift, radiusShift, heightShift;

        Reservation(int slot, long expires) {
            this.slot = slot;
            this.expires = expires;
        }

        void schedule(long time, RandomSource random) {
            nextShift = time + 100 + random.nextInt(121);
        }

        void shift(long time, RandomSource random) {
            angleShift = (random.nextDouble() - .5) * .24;
            radiusShift = random.nextDouble() - .5;
            heightShift = (random.nextDouble() - .5) * .8;
            schedule(time, random);
        }
    }
}
