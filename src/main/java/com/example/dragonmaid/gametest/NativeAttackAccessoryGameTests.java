package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.NativeTailReach;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.citadel.animation.Animation;
import com.github.alexthe666.citadel.animation.AnimationHandler;
import com.github.alexthe666.iceandfire.IafConfig;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonCharge;
import com.github.alexthe666.iceandfire.entity.EntityDragonFireCharge;
import com.github.alexthe666.iceandfire.entity.IafDragonAttacks.Ground;
import com.github.alexthe666.iceandfire.entity.IafDragonDestructionManager;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.entity.ai.DragonAIAttackMelee;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class NativeAttackAccessoryGameTests {
    @GameTest(template = "empty", batch = "native_attack_accessories")
    public static void nativeBiteReachesFartherAndWildPendantFavorsMelee(GameTestHelper h) {
        var dragon = dragon(h, IafEntityRegistry.FIRE_DRAGON.get());
        var target = target(h, dragon.position().add(NativeTailReach.baseStrikeRadius(dragon) * 1.1, 0, 0));
        try {
            dragon.setTarget(target);
            dragon.setAnimation(EntityDragonBase.ANIMATION_BITE);
            dragon.setAnimationTick(16);
            dragon.logic.updateDragonAttack();
            near(h, target.getHealth(), 500, "Unmodified bite reached the added range");
            equip(dragon, ModItems.RENDING_CLAW.get());
            dragon.logic.updateDragonAttack();
            h.assertTrue(target.getHealth() < 500, "Rending Claw did not extend the native bite");

            target.setPos(dragon.position().add(.75, 0, 0));
            dragon.setAnimation(EntityDragonBase.NO_ANIMATION);
            dragon.setAnimationTick(0);
            dragon.setOnGround(true);
            dragon.groundAttack = Ground.FIRE;
            equip(dragon, null);
            new DragonAIAttackMelee(dragon, 1, false).tick();
            h.assertTrue(dragon.groundAttack == Ground.FIRE, "Unequipped melee goal replaced breath");

            equip(dragon, ModItems.WILD_PENDANT.get());
            new DragonAIAttackMelee(dragon, 1, false).tick();
            h.assertTrue(dragon.groundAttack == Ground.BITE && dragon.getAnimation() == EntityDragonBase.ANIMATION_BITE,
                    "Wild Pendant did not choose a bite at close range (attack " + dragon.groundAttack
                            + ", on ground " + dragon.onGround() + ", visibility " + dragon.hasLineOfSight(target) + ")");
            h.assertTrue(animationTicks(dragon, EntityDragonBase.ANIMATION_TAILWHACK) == 38,
                    "Wild Pendant did not shorten tail recovery after its hit window");
            equip(dragon, null);
            h.assertTrue(animationTicks(dragon, EntityDragonBase.ANIMATION_TAILWHACK) == 40,
                    "Tail recovery stayed shortened after removing the pendant");
        } finally {
            target.discard();
            dragon.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "native_attack_accessories")
    public static void nativeSustainedBreathAppliesEachSpeciesBonus(GameTestHelper h) {
        var types = java.util.List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get(),
                IafEntityRegistry.LIGHTNING_DRAGON.get());
        for (var type : types) {
            var dragon = dragon(h, type);
            var target = target(h, dragon.position().add(6, 0, 0));
            try {
                float base = breathHit(h, dragon, target);
                equip(dragon, ModItems.ULTIMATE_DRAGON_BREATH_DEVICE.get());
                near(h, breathHit(h, dragon, target), base * (type == types.get(2) ? 1.3F : 1.5F),
                        "Native sustained breath multiplier for " + type);
                equip(dragon, null);
                near(h, breathHit(h, dragon, target), base, "Unequipped native breath kept its bonus");
            } finally {
                target.discard();
                dragon.discard();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "native_attack_accessories")
    public static void nativeChargeDirectAndAreaUseLaunchEquipment(GameTestHelper h) throws Exception {
        var hit = EntityDragonCharge.class.getDeclaredMethod("onHit", HitResult.class);
        hit.setAccessible(true);
        boolean previousGriefing = IafConfig.tamedDragonGriefing;
        int previousMode = IafConfig.dragonGriefing;
        IafConfig.tamedDragonGriefing = true;
        IafConfig.dragonGriefing = 0;
        var dragon = dragon(h, IafEntityRegistry.FIRE_DRAGON.get());
        var direct = target(h, dragon.position().add(12, 0, 0));
        var area = target(h, dragon.position().add(0, 0, 8));
        try {
            var baseline = charge(h, dragon);
            baseline.setPos(area.position());
            hit.invoke(baseline, new EntityHitResult(direct));
            float baseDirect = 500 - direct.getHealth();
            float baseArea = 500 - area.getHealth();
            h.assertTrue(baseDirect > 0 && baseArea > 0, "Fixture missed the native direct or area damage path");
            near(h, baseDirect, baseline.getDamage() * dragon.getDragonStage(), "Native charge direct hit included area damage");
            reset(direct);
            reset(area);

            equip(dragon, ModItems.STEAMING_DRINK.get());
            var enhanced = charge(h, dragon);
            enhanced.setPos(area.position());
            equip(dragon, null);
            DragonForms.state(dragon).dragonmaid$setHumanoid(true);
            hit.invoke(enhanced, new EntityHitResult(direct));
            near(h, 500 - direct.getHealth(), baseDirect * 1.5F, "Native direct hit lost its snapshot");
            near(h, 500 - area.getHealth(), baseArea * 1.5F, "Native blast lost its snapshot");
            reset(area);

            var lateEquip = charge(h, dragon);
            lateEquip.setPos(area.position());
            equip(dragon, ModItems.STEAMING_DRINK.get());
            hit.invoke(lateEquip, new BlockHitResult(area.position(), Direction.UP, area.blockPosition(), false));
            near(h, 500 - area.getHealth(), baseArea, "A late equipment change strengthened a native block impact");
        } finally {
            IafConfig.tamedDragonGriefing = previousGriefing;
            IafConfig.dragonGriefing = previousMode;
            direct.discard();
            area.discard();
            dragon.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "native_attack_accessories")
    public static void chargeRecoveryAndSustainedLightningKeepSpeciesRules(GameTestHelper h) {
        var fire = dragon(h, IafEntityRegistry.FIRE_DRAGON.get());
        try {
            var animation = EntityDragonBase.ANIMATION_FIRECHARGE;
            equip(fire, ModItems.DRAGON_BREATH_EMBLEM.get());
            int equippedDuration = animationTicks(fire, animation);
            equip(fire, null);
            h.assertTrue(equippedDuration > 20 && equippedDuration < animationTicks(fire, animation),
                    "Fire breath emblem failed to shorten charge recovery after release");
        } finally {
            fire.discard();
        }
        var lightning = dragon(h, IafEntityRegistry.LIGHTNING_DRAGON.get());
        var target = target(h, lightning.position().add(6, 0, 0));
        try {
            lightning.setTarget(target);
            equip(lightning, ModItems.DRAGON_BREATH_EMBLEM.get());
            lightning.setBreathingFire(true);
            DragonForms.state(lightning).dragonmaid$setNativeBreathTicks(lightning.getDragonStage() * 25 + 1);
            lightning.logic.updateDragonServer();
            h.assertTrue(lightning.isBreathingFire(), "Lightning breath stopped at the unequipped limit");
            equip(lightning, null);
            lightning.logic.updateDragonServer();
            h.assertTrue(!lightning.isBreathingFire(), "Unequipped lightning breath kept the extended budget");
        } finally {
            target.discard();
            lightning.discard();
        }
        h.succeed();
    }

    private static EntityDragonBase dragon(GameTestHelper h, EntityType<? extends EntityDragonBase> type) {
        var dragon = type.create(h.getLevel());
        dragon.setAgeInDays(76);
        dragon.growDragon(0);
        dragon.setTame(true);
        dragon.setOwnerUUID(UUID.randomUUID());
        dragon.setNoGravity(true);
        var position = h.absoluteVec(new Vec3(4.5, 0, 4.5));
        dragon.setPos(position.x, h.getLevel().getMaxBuildHeight() - 32, position.z);
        dragon.setOnGround(true);
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }

    private static Cow target(GameTestHelper h, Vec3 position) {
        var cow = EntityType.COW.create(h.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        cow.setHealth(500);
        cow.setPos(position);
        h.getLevel().addFreshEntity(cow);
        return cow;
    }

    private static EntityDragonCharge charge(GameTestHelper h, EntityDragonBase dragon) {
        var charge = new EntityDragonFireCharge(IafEntityRegistry.FIRE_DRAGON_CHARGE.get(), h.getLevel(), dragon, 1, 0, 0);
        charge.setPos(dragon.getEyePosition());
        h.assertTrue(h.getLevel().addFreshEntity(charge), "Could not spawn native dragon charge");
        return charge;
    }

    private static int animationTicks(EntityDragonBase dragon, Animation animation) {
        dragon.setAnimation(animation);
        dragon.setAnimationTick(0);
        int elapsed = 0;
        while (dragon.getAnimation() == animation && elapsed <= animation.getDuration()) {
            elapsed++;
            AnimationHandler.INSTANCE.updateAnimations(dragon);
        }
        return elapsed;
    }

    private static void equip(EntityDragonBase dragon, Item item) {
        DragonForms.state(dragon).dragonmaid$getAccessories().setItem(0, item == null ? ItemStack.EMPTY : new ItemStack(item));
    }

    private static void reset(Cow target) {
        target.invulnerableTime = 0;
        target.clearFire();
        target.setHealth(500);
    }

    private static float breathHit(GameTestHelper h, EntityDragonBase dragon, Cow target) {
        reset(target);
        IafDragonDestructionManager.destroyAreaBreath(h.getLevel(), target.blockPosition(), dragon);
        var loss = 500 - target.getHealth();
        h.assertTrue(loss > 0, "Fixture missed native sustained breath");
        return loss;
    }

    private static void near(GameTestHelper h, float actual, float expected, String what) {
        h.assertTrue(Math.abs(actual - expected) < .01F, what + ", expected " + expected + ", got " + actual);
    }
}
