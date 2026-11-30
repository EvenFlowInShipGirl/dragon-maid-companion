package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.combat.HumanoidCombatState;
import com.example.dragonmaid.combat.HumanoidGoal;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class CombatStateGameTests {
    private static final HumanoidCombatState USED = new HumanoidCombatState(13, 47, 83, 17, true);

    private static List<EntityType<? extends EntityDragonBase>> types() {
        return List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get(),
                IafEntityRegistry.LIGHTNING_DRAGON.get());
    }

    private static CompoundTag parent(CompoundTag combat) {
        CompoundTag state = new CompoundTag();
        state.put(HumanoidCombatState.KEY, combat);
        return state;
    }

    private static EntityDragonBase dragon(GameTestHelper h, EntityType<? extends EntityDragonBase> type) {
        EntityDragonBase dragon = type.create(h.getLevel());
        dragon.setAgeInDays(60);
        dragon.growDragon(0);
        dragon.setCustomName(Component.literal("Combat save test"));
        dragon.setPos(h.absoluteVec(new Vec3(16, 2, 16)));
        dragon.setOnGround(true);
        dragon.setNoAi(true);
        DragonForms.state(dragon).dragonmaid$setKnowledge(300);
        DragonForms.state(dragon).dragonmaid$setHumanoid(true);
        return dragon;
    }

    private static CompoundTag combat(EntityDragonBase dragon) {
        return dragon.saveWithoutId(new CompoundTag()).getCompound("DragonMaid").getCompound(HumanoidCombatState.KEY);
    }

    private static CompoundTag withArmedCooldowns(HumanoidCombatState state, int stage) {
        var saved = state.save(stage);
        saved.putInt("ArmedTailCooldown", 37);
        saved.putInt("WaterfowlCooldown", 81);
        return saved;
    }

    private static void seed(EntityDragonBase dragon, HumanoidCombatState resources) {
        CompoundTag tag = dragon.saveWithoutId(new CompoundTag());
        tag.getCompound("DragonMaid").put(HumanoidCombatState.KEY, withArmedCooldowns(resources, dragon.getDragonStage()));
        dragon.load(tag);
    }

    @GameTest(template = "empty")
    public static void legacyCombatStartsWithOriginalResources(GameTestHelper h) {
        for (int stage = 1; stage <= 5; stage++) {
            HumanoidCombatState state = HumanoidCombatState.read(new CompoundTag(), stage);
            h.assertTrue(state.meleeCooldown() == 0 && state.breathCooldown() == 0 && state.chargeCooldown() == 0,
                    "Legacy save unexpectedly gained cooldowns");
            h.assertTrue(state.lightningReserve() == HumanoidCombatState.lightningCapacity(stage)
                    && !state.lightningExhausted(), "Legacy save lost the original full reserve");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void invalidCombatNbtIsBoundedWithoutFullRefill(GameTestHelper h) {
        CompoundTag invalid = new CompoundTag();
        invalid.putInt("MeleeCooldown", -1);
        invalid.putInt("BreathCooldown", Integer.MAX_VALUE);
        invalid.putInt("ChargeCooldown", Integer.MAX_VALUE);
        invalid.putInt("LightningReserve", -1);
        invalid.putBoolean("LightningExhausted", false);
        HumanoidCombatState state = HumanoidCombatState.read(parent(invalid), 3);
        h.assertTrue(state.meleeCooldown() == 0 && state.breathCooldown() == 200 && state.chargeCooldown() == 1200,
                "Invalid cooldowns escaped their existing bounds");
        h.assertTrue(state.lightningReserve() == 0 && state.lightningExhausted(), "Negative reserve became a free refill");
        invalid.putInt("LightningReserve", Integer.MAX_VALUE);
        state = HumanoidCombatState.read(parent(invalid), 3);
        h.assertTrue(state.lightningReserve() == 60 && !state.lightningExhausted(), "Reserve ignored stage capacity");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void malformedOrPartialCombatNbtUsesConservativeDefaults(GameTestHelper h) {
        CompoundTag malformed = new CompoundTag();
        malformed.putString(HumanoidCombatState.KEY, "not a compound");
        HumanoidCombatState state = HumanoidCombatState.read(malformed, 5);
        h.assertTrue(state.meleeCooldown() == 24 && state.breathCooldown() == 200 && state.chargeCooldown() == 1200
                && state.lightningReserve() == 0 && state.lightningExhausted(), "Malformed combat state reset to ready");
        CompoundTag partial = new CompoundTag();
        partial.putLong("MeleeCooldown", Long.MAX_VALUE);
        partial.putInt("LightningReserve", 15);
        state = HumanoidCombatState.read(parent(partial), 4);
        h.assertTrue(state.meleeCooldown() == 24 && state.lightningReserve() == 15 && state.lightningExhausted(),
                "Partial/wrongly typed state granted immediate attacks");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void skillResourcesSurviveEntityReloadAndBothForms(GameTestHelper h) {
        for (var type : types()) {
            for (boolean humanoid : List.of(false, true)) {
                EntityDragonBase original = dragon(h, type);
                DragonForms.state(original).dragonmaid$setHumanoid(humanoid);
                seed(original, USED);
                CompoundTag saved = original.saveWithoutId(new CompoundTag());
                EntityDragonBase restored = type.create(h.getLevel());
                restored.load(saved);
                h.assertTrue(combat(restored).equals(withArmedCooldowns(USED, 3)), "Entity reload lost remaining skill resources");
                DragonForms.state(restored).dragonmaid$setHumanoid(!humanoid);
                DragonForms.state(restored).dragonmaid$setHumanoid(humanoid);
                h.assertTrue(combat(restored).equals(withArmedCooldowns(USED, 3)), "Form change reset remaining skill resources");
                h.assertTrue(restored.getTarget() == null && DragonForms.state(restored).dragonmaid$getAction() == 0,
                        "Reload restored an attack target/action");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void hornStorageFreezesSkillResourcesAcrossWorldTicks(GameTestHelper h) {
        Player owner = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "CombatHornTest"));
        owner.setPos(h.absoluteVec(new Vec3(15, 2, 15)));
        h.getLevel().addNewPlayer((net.minecraft.server.level.ServerPlayer) owner);
        List<ItemStack> horns = new ArrayList<>();
        List<UUID> dragons = new ArrayList<>();
        for (var type : types()) {
            EntityDragonBase dragon = dragon(h, type);
            dragon.tame(owner);
            seed(dragon, USED);
            h.getLevel().addFreshEntity(dragon);
            ItemStack horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get());
            owner.setItemSlot(EquipmentSlot.MAINHAND, horn);
            var result = horn.getItem().interactLivingEntity(horn, owner, dragon, InteractionHand.MAIN_HAND);
            h.assertTrue(result.consumesAction() && dragon.isRemoved(), "Native horn did not capture the dragon");
            h.assertTrue(horn.getTag().getCompound("EntityTag").getCompound("DragonMaid")
                    .getCompound(HumanoidCombatState.KEY).equals(withArmedCooldowns(USED, 3)), "Horn omitted skill resources");
            horns.add(horn);
            dragons.add(dragon.getUUID());
        }
        h.runAfterDelay(8, () -> {
            for (int i = 0; i < horns.size(); i++) {
                ItemStack horn = horns.get(i);
                owner.setItemSlot(EquipmentSlot.MAINHAND, horn);
                BlockPos floor = h.absolutePos(new BlockPos(16 + i * 4, 1, 16));
                h.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                horn.useOn(new UseOnContext(owner, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false)));
                var restored = h.getLevel().getEntity(dragons.get(i));
                h.assertTrue(restored instanceof EntityDragonBase && DragonForms.isHumanoid(restored),
                        "Native horn lost dragon identity/form");
                h.assertTrue(combat((EntityDragonBase) restored).equals(withArmedCooldowns(USED, 3)),
                        "Stored time refilled reserve or advanced skill cooldowns");
            }
            h.succeed();
        });
    }

    private static net.minecraft.world.entity.monster.Zombie target(GameTestHelper h, EntityDragonBase dragon) {
        var target = EntityType.ZOMBIE.create(h.getLevel());
        target.setPos(dragon.position().add(0, 0, 5));
        target.setNoAi(true);
        target.setInvulnerable(true);
        h.getLevel().addFreshEntity(target);
        dragon.setTarget(target);
        return target;
    }

    @GameTest(template = "empty")
    public static void pendingFireIceBurstReloadsIntoRecoveryWithoutResuming(GameTestHelper h) {
        for (var type : List.of(IafEntityRegistry.FIRE_DRAGON.get(), IafEntityRegistry.ICE_DRAGON.get())) {
            EntityDragonBase dragon = dragon(h, type);
            var target = target(h, dragon);
            var goal = new HumanoidGoal(dragon);
            goal.tick();
            h.assertTrue(DragonForms.state(dragon).dragonmaid$getAction() == 3, "Test did not enter preparation");
            CompoundTag saved = goal.saveCombatState();
            int recovery = DragonMaidConfig.BREATH_RECOVERY.get();
            h.assertTrue(saved.getInt("BreathCooldown") == recovery, "Pending burst saved as immediately ready");
            h.assertTrue(DragonForms.state(dragon).dragonmaid$getAction() == 3, "Saving interrupted the live attack");
            goal.loadCombatState(parent(saved));
            h.assertTrue(dragon.getTarget() == null && DragonForms.state(dragon).dragonmaid$getAction() == 0,
                    "Loading resumed an old attack");
            dragon.setTarget(target);
            goal.tick();
            h.assertTrue(goal.saveCombatState().getInt("BreathCooldown") == recovery - 1
                    && DragonForms.state(dragon).dragonmaid$getAction() == 0, "Reload bypassed burst recovery");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void lightningSpentReserveAndExhaustionSurviveReload(GameTestHelper h) {
        EntityDragonBase dragon = dragon(h, IafEntityRegistry.LIGHTNING_DRAGON.get());
        var target = target(h, dragon);
        var goal = new HumanoidGoal(dragon);
        for (int i = 0; i < 10; i++) goal.tick();
        CompoundTag partial = goal.saveCombatState();
        h.assertTrue(partial.getInt("LightningReserve") == 50 && !partial.getBoolean("LightningExhausted"),
                "Test did not spend ten ticks of lightning");
        goal.loadCombatState(parent(partial));
        dragon.setTarget(target);
        for (int i = 0; i < 50; i++) goal.tick();
        CompoundTag depleted = goal.saveCombatState();
        h.assertTrue(depleted.getInt("LightningReserve") == 0 && depleted.getBoolean("LightningExhausted"),
                "Reload refilled a partially spent beam");
        goal.loadCombatState(parent(depleted));
        dragon.setTarget(target);
        goal.tick();
        CompoundTag recovering = goal.saveCombatState();
        h.assertTrue(recovering.getInt("LightningReserve") == 1 && recovering.getBoolean("LightningExhausted")
                && !((com.github.alexthe666.iceandfire.entity.EntityLightningDragon) dragon).hasLightningTarget(),
                "Exhausted reload fired before its normal full recovery");
        h.succeed();
    }
}
