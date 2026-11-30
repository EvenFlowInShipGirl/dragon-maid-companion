package com.example.dragonmaid.combat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Remaining resources only: stored dragons do not tick, and attacks never resume from NBT. */
public record HumanoidCombatState(int meleeCooldown, int breathCooldown, int chargeCooldown,
        int lightningReserve, boolean lightningExhausted, int lightningUseRemainder, int tailSweepCooldown) {
    public static final String KEY = "Combat";
    public static final int MAX_MELEE_COOLDOWN = 24;
    // Upper bounds of the existing server configuration, rather than today's configured values.
    public static final int MAX_BREATH_COOLDOWN = 200;
    public static final int MAX_CHARGE_COOLDOWN = 1200;
    public static final int MAX_TAIL_SWEEP_COOLDOWN = 120;

    public static int lightningCapacity(int stage) { return Math.max(3, Math.min(5, stage)) * 20; }

    public HumanoidCombatState(int meleeCooldown, int breathCooldown, int chargeCooldown,
            int lightningReserve, boolean lightningExhausted) {
        this(meleeCooldown, breathCooldown, chargeCooldown, lightningReserve, lightningExhausted, 0, 0);
    }

    public HumanoidCombatState(int meleeCooldown, int breathCooldown, int chargeCooldown,
            int lightningReserve, boolean lightningExhausted, int lightningUseRemainder) {
        this(meleeCooldown, breathCooldown, chargeCooldown, lightningReserve, lightningExhausted, lightningUseRemainder, 0);
    }

    public static HumanoidCombatState read(CompoundTag dragonMaid, int stage) {
        int capacity = lightningCapacity(stage);
        // Before this field existed, a new goal started ready with a full lightning reserve.
        if (!dragonMaid.contains(KEY)) return new HumanoidCombatState(0, 0, 0, capacity, false);
        CompoundTag state = dragonMaid.getCompound(KEY);
        int reserve = bounded(state, "LightningReserve", capacity, 0);
        // Old saves used whole reserve ticks; the remainder is tenths already spent from the next tick.
        int remainder = reserve == 0 ? 0 : state.contains("LightningUseRemainder")
                ? bounded(state, "LightningUseRemainder", 9, 9) : 0;
        boolean exhausted = reserve == 0 || (reserve < capacity || remainder > 0)
                && (!state.contains("LightningExhausted", Tag.TAG_BYTE) || state.getBoolean("LightningExhausted"));
        return new HumanoidCombatState(
                bounded(state, "MeleeCooldown", MAX_MELEE_COOLDOWN, MAX_MELEE_COOLDOWN),
                bounded(state, "BreathCooldown", MAX_BREATH_COOLDOWN, MAX_BREATH_COOLDOWN),
                bounded(state, "ChargeCooldown", MAX_CHARGE_COOLDOWN, MAX_CHARGE_COOLDOWN),
                reserve, exhausted, remainder,
                state.contains("TailSweepCooldown")
                        ? bounded(state, "TailSweepCooldown", MAX_TAIL_SWEEP_COOLDOWN, MAX_TAIL_SWEEP_COOLDOWN) : 0);
    }

    private static int bounded(CompoundTag state, String key, int maximum, int malformed) {
        if (!state.contains(key, Tag.TAG_INT)) return malformed;
        return Math.max(0, Math.min(maximum, state.getInt(key)));
    }

    public CompoundTag save(int stage) {
        CompoundTag state = new CompoundTag();
        state.putInt("Version", 3);
        state.putInt("MeleeCooldown", Math.max(0, Math.min(MAX_MELEE_COOLDOWN, meleeCooldown)));
        state.putInt("BreathCooldown", Math.max(0, Math.min(MAX_BREATH_COOLDOWN, breathCooldown)));
        state.putInt("ChargeCooldown", Math.max(0, Math.min(MAX_CHARGE_COOLDOWN, chargeCooldown)));
        state.putInt("TailSweepCooldown", Math.max(0, Math.min(MAX_TAIL_SWEEP_COOLDOWN, tailSweepCooldown)));
        int capacity = lightningCapacity(stage);
        int reserve = Math.max(0, Math.min(capacity, lightningReserve));
        state.putInt("LightningReserve", reserve);
        int remainder = reserve == 0 ? 0 : Math.max(0, Math.min(9, lightningUseRemainder));
        state.putInt("LightningUseRemainder", remainder);
        state.putBoolean("LightningExhausted", reserve == 0 || (reserve < capacity || remainder > 0) && lightningExhausted);
        return state;
    }
}
