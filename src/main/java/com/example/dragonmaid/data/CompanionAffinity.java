package com.example.dragonmaid.data;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;

/** Server-wide relationship state. Entity snapshots only need to keep the dragon's existing UUID. */
public final class CompanionAffinity extends SavedData {
    public static final String ID = "dragonmaid_affinity";
    public static final int INITIAL = CompanionBond.INITIAL;
    public static final int MAX = CompanionBond.MAX;
    // Only mutate entries obtained through writableBond.
    private static final CompanionBond NEW_BOND = new CompanionBond();

    private final Map<UUID, Map<UUID, CompanionBond>> dragons = new HashMap<>();
    private final Set<UUID> archived = new HashSet<>();

    public static CompanionAffinity get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage()
                .computeIfAbsent(CompanionAffinity::load, CompanionAffinity::new, ID);
    }

    public static double value(EntityDragonBase dragon) {
        return current(dragon).points();
    }

    public double value(UUID dragon, UUID owner) {
        return bond(dragon, owner).points();
    }

    public static boolean delaysPatrolReturn(EntityDragonBase dragon) {
        return current(dragon).slowReturn();
    }

    public static boolean sleepsThroughOwnerDamage(EntityDragonBase dragon) {
        return dragon.isSleeping() && current(dragon).deepSleep();
    }

    private static CompanionBond current(EntityDragonBase dragon) {
        UUID owner = dragon.getOwnerUUID();
        return owner != null && dragon.isTame() && dragon.level() instanceof ServerLevel level
                ? get(level).bond(dragon.getUUID(), owner) : NEW_BOND;
    }

    private CompanionBond bond(UUID dragon, UUID owner) {
        Map<UUID, CompanionBond> owners = dragons.get(dragon);
        return owners == null ? NEW_BOND : owners.getOrDefault(owner, NEW_BOND);
    }

    private CompanionBond writableBond(UUID dragon, UUID owner) {
        return dragons.computeIfAbsent(dragon, ignored -> new HashMap<>())
                .computeIfAbsent(owner, ignored -> new CompanionBond());
    }

    // One server living tick together. Never infer time from the world clock or an unloaded entity.
    static void tickTogether(EntityDragonBase dragon, Player owner) {
        if (!owner.isAlive() || owner.isSpectator() || dragon.distanceToSqr(owner) > CompanionBond.TOGETHER_RANGE * CompanionBond.TOGETHER_RANGE)
            return;
        CompanionAffinity data = get((ServerLevel) dragon.level());
        UUID id = dragon.getUUID();
        if (data.archived.contains(id)) return;
        CompanionBond bond = data.writableBond(id, owner.getUUID());
        if (bond.tickHealing(dragon.getHealth() >= dragon.getMaxHealth())) dragon.heal(1F);
        if (bond.points() >= MAX) return;
        int gain = bond.tickTogether();
        if (gain > 0) data.gain(dragon, bond, gain);
        else data.setDirty();
    }

    /** Called only after the confirmed hit, using health before and after vanilla/Forge damage. */
    public static void ownerHit(EntityDragonBase dragon, UUID owner, float damage,
                                float maxHealth, boolean inCombat, boolean enteredInjury) {
        if (!CompanionBond.countsAsHit(damage)
                || !(dragon.level() instanceof ServerLevel level) || !dragon.isTame()
                || !owner.equals(dragon.getOwnerUUID())) return;
        CompanionAffinity data = get(level);
        UUID id = dragon.getUUID();
        if (data.archived.contains(id)) return;
        data.writableBond(id, owner).ownerHit(level.getGameTime(), damage, maxHealth, inCombat, enteredInjury);
        data.setDirty();
    }

    /** Snapshot one bite before recovery. Only a Dragon Meal can earn the separate growth bonus. */
    public record Meal(int growthBonus, int hunger, float health) {
        public static Meal meat(EntityDragonBase dragon) {
            return new Meal(0, dragon.getHunger(), dragon.getHealth());
        }

        public static Meal grow(EntityDragonBase dragon, int days) {
            int age = dragon.getAgeInDays();
            int hunger = dragon.getHunger();
            dragon.growDragon(days);
            return new Meal(dragon.getAgeInDays() > age ? CompanionBond.GROWTH_BONUS : 0, hunger, dragon.getHealth());
        }

        public void finish(EntityDragonBase dragon) {
            UUID owner = dragon.getOwnerUUID();
            if (owner == null || !dragon.isTame() || !(dragon.level() instanceof ServerLevel level)) return;
            int points = CompanionBond.mealPoints(dragon.getHunger() - hunger,
                    dragon.getHealth() - health, growthBonus);
            if (points == 0) return;
            CompanionAffinity data = get(level);
            UUID id = dragon.getUUID();
            if (!data.archived.contains(id)) data.gain(dragon, data.writableBond(id, owner), points);
        }
    }

    private void gain(EntityDragonBase dragon, CompanionBond bond, int amount) {
        if (bond.restoresWakeOnHit(amount) && dragon.isSleeping())
            DragonEvents.consumePendingOwnerDamage(dragon);
        bond.gain(amount);
        setDirty();
    }

    public static void archive(EntityDragonBase dragon) {
        if (!(dragon.level() instanceof ServerLevel level)) return;
        CompanionAffinity data = get(level);
        UUID id = dragon.getUUID();
        if (data.dragons.containsKey(id) && data.archived.add(id)) data.setDirty();
    }

    public static CompanionAffinity load(CompoundTag root) {
        CompanionAffinity data = new CompanionAffinity();
        for (Tag tag : root.getList("Bonds", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) tag;
            if (!entry.hasUUID("Dragon") || !entry.hasUUID("Owner")) continue;
            double points = entry.getDouble("Points");
            if (!Double.isFinite(points)) continue;
            UUID dragon = entry.getUUID("Dragon");
            CompanionBond bond = CompanionBond.restore(points,
                    entry.contains("LastHit") ? entry.getLong("LastHit") : Long.MIN_VALUE,
                    entry.getBoolean("SlowReturn"), entry.getBoolean("DeepSleep"), entry.getInt("TogetherTicks"));
            data.dragons.computeIfAbsent(dragon, ignored -> new HashMap<>()).put(entry.getUUID("Owner"), bond);
            if (entry.getBoolean("Archived")) data.archived.add(dragon);
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag root) {
        ListTag entries = new ListTag();
        dragons.forEach((dragon, owners) -> owners.forEach((owner, bond) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Dragon", dragon);
            entry.putUUID("Owner", owner);
            entry.putDouble("Points", bond.points());
            entry.putLong("LastHit", bond.lastHit());
            entry.putBoolean("SlowReturn", bond.slowReturn());
            entry.putBoolean("DeepSleep", bond.deepSleep());
            entry.putInt("TogetherTicks", bond.togetherTicks());
            if (archived.contains(dragon)) entry.putBoolean("Archived", true);
            entries.add(entry);
        }));
        root.put("Bonds", entries);
        return root;
    }
}
