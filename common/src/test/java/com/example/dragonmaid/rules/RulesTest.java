package com.example.dragonmaid.rules;

import com.example.dragonmaid.accessory.AccessoryRules;
import com.example.dragonmaid.appearance.WardrobeRules;
import com.example.dragonmaid.combat.KatanaCharge;
import com.example.dragonmaid.combat.RescueRules;
import com.example.dragonmaid.combat.WeaponRules;
import com.example.dragonmaid.data.CompanionBond;
import com.example.dragonmaid.data.GrowthRules;
import com.example.dragonmaid.learning.Knowledge;
import com.example.dragonmaid.movement.WaterMotion;
import java.util.HashSet;
import java.util.Set;

/** Run without a game installation or a testing framework. */
public final class RulesTest {
    public static void main(String[] args) {
        affinity();
        rescue();
        progression();
        equipment();
        wardrobe();
        water();
        System.out.println("Shared rules passed: affinity, rescue, progression, equipment, wardrobe, water.");
    }

    private static void check(boolean ok, String rule) {
        if (!ok) throw new AssertionError(rule);
    }

    private static void affinity() {
        CompanionBond bond = new CompanionBond();
        check(bond.points() == 100, "new relationship");
        check(CompanionBond.mealPoints(9, 9, 0) == 0, "separate recovery counters");
        check(CompanionBond.mealPoints(19, 20, CompanionBond.GROWTH_BONUS) == 6, "growth and food");
        bond.ownerHit(0, .49F, 100, false, false);
        bond.ownerHit(1, 5, 100, false, false);
        bond.ownerHit(201, 5, 100, false, false);
        check(bond.points() == 100, "minor isolated hits");
        bond.ownerHit(400, 5, 100, false, false);
        check(bond.points() == 99.5, "repeat hit within 200 ticks");
        bond.ownerHit(401, 20, 100, false, true);
        check(bond.points() == 89.5 && !bond.slowReturn(), "injury outside combat");
        bond.ownerHit(402, 45, 100, false, false);
        check(bond.points() == 85 && bond.slowReturn(), "slow return boundary");
        bond.ownerHit(403, 250, 500, true, true);
        check(bond.points() == 60 && bond.deepSleep(), "reduced response boundary");
        bond.gain(4);
        bond = CompanionBond.restore(bond.points(), bond.lastHit(), bond.slowReturn(), bond.deepSleep(), 23999);
        check(bond.lastHit() == 403 && bond.deepSleep() && bond.restoresWakeOnHit(1), "restore hysteresis");
        check(bond.tickTogether() == 2 && bond.togetherTicks() == 0, "saved daily progress");
        bond.gain(1);
        check(!bond.deepSleep() && bond.slowReturn(), "wake at 65");
        bond.gain(25);
        check(!bond.slowReturn(), "normal return at 90");
        bond.gain(30);
        for (int i = 1; i < 200; ++i) check(!bond.tickHealing(false), "early heal");
        check(bond.tickHealing(false), "heal at 120 affinity");
        bond.gain(100);
        check(bond.points() == 200 && bond.tickTogether() == 0 && bond.togetherTicks() == 0, "daily cap");
        check(!CompanionBond.missedFullDay(true, 1, 2) && CompanionBond.missedFullDay(true, 1, 3),
                "one full intervening day");
    }

    private static void rescue() {
        check(!RescueRules.crossesThreshold(2, 20, 0, 0, 1), "already critical");
        check(!RescueRules.crossesThreshold(2, 20, 4, 1, 0), "remaining absorption protects");
        check(RescueRules.crossesThreshold(2, 20, 4, 0, 0), "last golden heart spent");
        RescueRules.Share share = RescueRules.share(13, 10, 20, 0, 10);
        check(share.dragonHealth == 6.5F && share.ownerAbsorption == 4.5F && share.remainingDamage == 8,
                "exact fractional share");
        check(RescueRules.share(2, 10, 20, 0, 12).remainingDamage == 11, "limited gift");
        check(RescueRules.COOLDOWN_TICKS == 12000, "rescue cooldown");
    }

    private static void progression() {
        for (int i = 1; i <= 5; ++i) {
            check(GrowthRules.stage(25 * (i - 1)) == i && GrowthRules.stage(25 * i - 1) == i, "age band");
        }
        check(!GrowthRules.canStartHumanoid(49, 1) && !GrowthRules.canStartHumanoid(50, 0)
                && GrowthRules.canStartHumanoid(50, 1), "starter form");
        check(GrowthRules.health(30, 20, 0, 125) == 20 && GrowthRules.attack(0, 25, 156, 125) == 25,
                "configured endpoints");
        check(GrowthRules.fraction(60 * 24000, 120) == .5, "fractional growth");
        check(GrowthRules.rescaleHealth(250, 500, 50) == 25, "transform health");
        check(GrowthRules.scales(100, 3, 1, () -> { throw new AssertionError(); }) == 64, "scale stack cap");
        check(GrowthRules.scales(5, 3, .5, () -> .5) == 6, "geometric skips");
        check(Knowledge.batchLimit(300) == 1000 && Knowledge.batchLimit(1000) == 2500, "learning limits");
        check(Knowledge.itemsToConsume(2495, 100, 12, 2500) == 1, "last item");
        check(Knowledge.afterLearning(2495, 1, 12, Knowledge.MAX_KNOWLEDGE) == 2507, "overflow XP");
        check(Knowledge.level(10000) == 5 && Knowledge.normalizeLevel(10000, 0) == 1, "legacy ranks");
    }

    private static void equipment() {
        check(AccessoryRules.unlockedSlots(1, 0) == 1 && AccessoryRules.unlockedSlots(3, 4) == 5, "slots");
        for (int stage = 1; stage <= 5; ++stage) {
            check(AccessoryRules.wardingArmor(stage) + AccessoryRules.wardingToughness(stage) == 4, "warding");
        }
        Integer[] caps = {0, 3, 6};
        check(AccessoryRules.sealStage(caps, c -> c, c -> c / 3) == 2, "first third");
        check(AccessoryRules.sealStage(caps, c -> c, c -> 2 * c / 3) == 3, "second third");
        check(AccessoryRules.sealStage(caps, c -> 0, c -> 99) == 1, "disabled caps");
        for (int level = 0; level <= 3; ++level) {
            int ticks = WeaponRules.chargeStageTicks(level);
            check(KatanaCharge.fullTicks(ticks) == 60 - 12 * level, "quick draw");
            check(KatanaCharge.stage(ticks, ticks) == 1 && KatanaCharge.stage(3 * ticks, ticks) == 2, "stages");
        }
        check(KatanaCharge.radius(0) == 3 && KatanaCharge.radius(1) == 4, "iai reach");
        check(WeaponRules.chargeMovement(3) == 1.2F && WeaponRules.parryBonusTicks(3) == 15, "blade levels");
        check(WeaponRules.counterChance(1) == .125F && WeaponRules.deflectionChance(4) == .5F, "probabilities");
        check(WeaponRules.fireAxeDamageMultiplier(39) == 1 && WeaponRules.fireAxeDamageMultiplier(40) == 1.1
                && Math.abs(WeaponRules.fireAxeDamageMultiplier(401) - 1.4) < 1e-9, "axe thresholds");
    }

    private static void wardrobe() {
        Set<String> keys = new HashSet<>();
        for (int type = 0; type < 3; type++) for (int stage = 3; stage <= 5; stage++)
            for (int color = 0; color < 4; color++) for (boolean male : new boolean[]{true, false})
                keys.add(WardrobeRules.key(type, male, stage, color));
        check(keys.size() == 72 && keys.contains("ice_female_5_siliver"), "stable asset identifiers");
        check(WardrobeRules.key(0, true, 1, 9).equals("fire_male_3_red"), "preview fallback");
        check(WardrobeRules.legacyLegs("dragonmaid:outfit_miya").equals("dragonmaid:legs_miya")
                && WardrobeRules.legacyLegs("other:outfit_miya").isEmpty(), "legacy sets");
    }

    private static void water() {
        check(WaterMotion.verticalSpeed(0, .1, true) == .16, "bank lip");
        check(WaterMotion.verticalSpeed(1, 1, false) == .09, "surface steering cap");
    }
}
