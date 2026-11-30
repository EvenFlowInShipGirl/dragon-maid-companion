package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.combat.HumanoidCombat;
import com.example.dragonmaid.combat.HumanoidGoal;
import com.example.dragonmaid.combat.MovingBreaths;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.learning.Knowledge;
import com.example.dragonmaid.menu.KnowledgeMenu;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.entity.IafDragonLogic;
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
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class DragonMaidGameTests {
    @GameTest(template = "empty")
    public static void injuryRecoveryUsesOrdinarySeatedRetaliation(GameTestHelper h) {
        var player = owner(h);
        for (var type : java.util.List.of(IafEntityRegistry.FIRE_DRAGON.get(),
                IafEntityRegistry.ICE_DRAGON.get(), IafEntityRegistry.LIGHTNING_DRAGON.get())) {
            var dragon = type.create(h.getLevel());
            dragon.setAgeInDays(60);
            dragon.tame(player);
            dragon.setCustomName(Component.literal("Retaliation test"));
            human(dragon);
            dragon.setCommand(2);
            dragon.setModelDead(true);
            dragon.setHealth(dragon.getMaxHealth());
            dragon.setModelDead(false);
            var state = DragonForms.state(dragon);
            h.assertTrue(dragon.getCommand() == 1 && dragon.isOrderedToSit() && dragon.getTarget() == null,
                    "Recovery did not replace escort with ordinary rest");
            var enemy = EntityType.ZOMBIE.create(h.getLevel());
            enemy.setPos(dragon.position().add(0, 0, 4));
            var tag = dragon.saveWithoutId(new CompoundTag());
            tag.getCompound("DragonMaid").putBoolean("RecoveryRest", true); // Pre-fix saves carried a special combat lock.
            var loaded = type.create(h.getLevel());
            loaded.load(tag);
            h.assertTrue(loaded.getCommand() == 1 && loaded.isOrderedToSit(), "Reload lost recovery rest");
            var loadedState = DragonForms.state(loaded);
            loadedState.dragonmaid$wakeForOwnerDamage(1, enemy);
            h.assertTrue(loaded.getCommand() == 0 && loaded.getTarget() == enemy
                            && loadedState.dragonmaid$isCombatInterruptedRest(),
                    "Owner damage did not release ordinary rest on a recovered save");
            dragon.hurt(h.getLevel().damageSources().mobAttack(enemy), 1);
            h.assertTrue(dragon.getCommand() == 0 && dragon.getTarget() == enemy && state.dragonmaid$isCombatInterruptedRest(),
                    "A direct hit did not interrupt the recovered dragon's ordinary rest");
            dragon.setCommand(2);
            dragon.setModelDead(false);
            h.assertTrue(dragon.getCommand() == 2 && !dragon.isOrderedToSit(), "Recovery keeps overriding later commands");
            dragon.setModelDead(true);
            state.dragonmaid$setExecuted(true);
            dragon.setModelDead(false);
            h.assertTrue(dragon.getCommand() == 2 && !dragon.isOrderedToSit(), "Executed corpse counted as injury recovery");
            enemy.discard();
            loaded.discard();
            dragon.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void projectileRetaliationHasItsOwnFortyEightBlockRange(GameTestHelper h) {
        var owner = owner(h);
        var position = h.absoluteVec(new Vec3(3, 155, 3));
        owner.setPos(position);
        for (boolean humanoid : new boolean[]{false, true}) for (int command : new int[]{0, 2}) {
            for (double distance : new double[]{47.9, 48, 48.1}) {
                var dragon = dragon(h, owner);
                var attacker = EntityType.SKELETON.create(h.getLevel());
                try {
                    DragonForms.state(dragon).dragonmaid$setKnowledge(300);
                    if (humanoid) human(dragon);
                    DragonForms.state(dragon).dragonmaid$refreshForm();
                    dragon.setPos(position);
                    dragon.setCommand(command);
                    dragon.setHealth(dragon.getMaxHealth());
                    dragon.tickCount = 10;
                    attacker.setPos(position.add(distance, 0, 0));
                    h.getLevel().addFreshEntity(attacker);
                    var humanoidGoal = new com.example.dragonmaid.combat.HumanoidTargetGoal(dragon);
                    var nativeGoal = new com.example.dragonmaid.combat.NativeRetaliationGoal(dragon);
                    if (command == 0) {
                        if (humanoid) humanoidGoal.tick();
                        else h.assertTrue(!new com.example.dragonmaid.combat.NativeHostileTargetGoal(dragon).canUse(),
                                "Native proactive search reached the retaliation distance");
                        h.assertTrue(dragon.getTarget() == null, "Proactive search reached the retaliation distance");
                    }
                    var arrow = new Arrow(h.getLevel(), attacker);
                    h.assertTrue(dragon.hurt(h.getLevel().damageSources().arrow(arrow, attacker), 1),
                            "Fixture did not land a valid hit");
                    boolean accepted = distance <= 48;
                    h.assertTrue((dragon.getTarget() == attacker) == accepted,
                            "Wrong direct retaliation at " + distance + " blocks, humanoid=" + humanoid + ", command=" + command);
                    if (humanoid) {
                        dragon.tickCount++;
                        humanoidGoal.tick();
                        h.assertTrue((dragon.getTarget() == attacker) == accepted,
                                "Humanoid selector disagreed with the passive retaliation range");
                    } else {
                        h.assertTrue(nativeGoal.canUse() == accepted, "Native target goal disagreed with the passive range");
                    }
                } finally {
                    attacker.discard();
                    dragon.discard();
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void injurySaveKeepsRealAiAndRepairsKnownLegacyPollution(GameTestHelper h) {
        var player = owner(h);
        for (var type : java.util.List.of(IafEntityRegistry.FIRE_DRAGON.get(),
                IafEntityRegistry.ICE_DRAGON.get(), IafEntityRegistry.LIGHTNING_DRAGON.get())) {
            for (boolean humanoid : new boolean[]{false,true}) for (boolean disabled : new boolean[]{false,true}) {
                var dragon = type.create(h.getLevel()); dragon.tame(player); dragon.setAgeInDays(60); dragon.growDragon(0);
                if (humanoid) human(dragon);
                dragon.setNoAi(disabled); dragon.setHealth(0); dragon.setModelDead(true);
                h.assertTrue(dragon.isNoAi() && dragon.isAiDisabled() == disabled,"Injury changed the explicit native AI bit");
                var saved = dragon.saveWithoutId(new CompoundTag());
                h.assertTrue(saved.getCompound("DragonMaid").getInt("Version") == 6
                        && saved.getBoolean("NoAI") == disabled,"Injury persisted temporary NoAI instead of the native bit");
                var loaded = type.create(h.getLevel()); loaded.load(saved);
                h.assertTrue(loaded.isModelDead() && loaded.isAiDisabled() == disabled,"New format changed deliberate NoAI on load");
                loaded.heal(loaded.getMaxHealth());
                h.assertTrue(com.example.dragonmaid.data.InjuryRecovery.finish(loaded)
                        && !loaded.isModelDead() && loaded.isNoAi() == disabled
                        && loaded.isAiDisabled() == disabled && loaded.getCommand() == 1,
                        "Recovered loaded dragon kept derived NoAI or lost intended NoAI/rest");
                // Root NoAI stays authoritative for commands/integrations using standard entity NBT.
                var edited = saved.copy(); edited.putBoolean("NoAI", !disabled);
                var commanded = type.create(h.getLevel()); commanded.load(edited);
                h.assertTrue(commanded.isAiDisabled() == !disabled,"New format overrode a standard root NoAI edit");
                var legacy = saved.copy(); legacy.putBoolean("NoAI",true); legacy.getCompound("DragonMaid").putInt("Version",5);
                var legacyBefore = legacy.copy(); var repaired = type.create(h.getLevel()); repaired.load(legacy);
                h.assertTrue(!repaired.isAiDisabled() && repaired.isNoAi() && legacy.equals(legacyBefore),
                        "Known old tracked injury was not repaired or mutated its input snapshot");
                repaired.heal(repaired.getMaxHealth()); com.example.dragonmaid.data.InjuryRecovery.finish(repaired);
                repaired.setCommand(2);
                var oldRecovered = repaired.saveWithoutId(new CompoundTag());
                oldRecovered.putBoolean("NoAI",true); oldRecovered.getCompound("DragonMaid").putInt("Version",5);
                var reloaded = type.create(h.getLevel()); reloaded.load(oldRecovered);
                h.assertTrue(!reloaded.isNoAi() && !reloaded.isAiDisabled() && reloaded.getCommand() == 2,
                        "Legacy repair missed an already recovered dragon after a new owner command");
                dragon.discard(); loaded.discard(); commanded.discard(); repaired.discard(); reloaded.discard();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void injuryAiMigrationLeavesUnknownAndUntrackedSavesAlone(GameTestHelper h) {
        var entity = new CompoundTag(); var state = new CompoundTag(); entity.put("DragonMaid",state);
        entity.putBoolean("NoAI",true); state.putInt("Version",5);
        state.putBoolean("LifeTracked",true); state.putBoolean("Executed",false);
        h.assertTrue(com.example.dragonmaid.data.LifeStateMigration.restoreLegacyInjuryAi(entity,true,true,0),
                "Known old tracked recoverable dragon is not eligible for repair");
        for (int version : new int[]{-1,0,6,7,Integer.MAX_VALUE}) {
            var sample = entity.copy(); sample.getCompound("DragonMaid").putInt("Version",version);
            h.assertTrue(!com.example.dragonmaid.data.LifeStateMigration.restoreLegacyInjuryAi(sample,true,true,0),
                    "Unknown or already fixed save version was treated as polluted");
        }
        for (String key : new String[]{"Version","LifeTracked","Executed","NoAI"}) {
            var sample = entity.copy(); var target = key.equals("NoAI") ? sample : sample.getCompound("DragonMaid");
            target.remove(key);
            h.assertTrue(!com.example.dragonmaid.data.LifeStateMigration.restoreLegacyInjuryAi(sample,true,true,0),"Missing marker was guessed: "+key);
            target.putString(key,"true");
            h.assertTrue(!com.example.dragonmaid.data.LifeStateMigration.restoreLegacyInjuryAi(sample,true,true,0),"Malformed marker was guessed: "+key);
        }
        h.assertTrue(!com.example.dragonmaid.data.LifeStateMigration.restoreLegacyInjuryAi(entity,false,true,0)
                && !com.example.dragonmaid.data.LifeStateMigration.restoreLegacyInjuryAi(entity,true,false,0)
                && !com.example.dragonmaid.data.LifeStateMigration.restoreLegacyInjuryAi(entity,true,true,1),
                "Wild, ownerless or harvested dragon was migrated");
        for (String key : new String[]{"NoAI","LifeTracked","Executed"}) {
            var sample = entity.copy(); var target = key.equals("NoAI") ? sample : sample.getCompound("DragonMaid");
            target.putBoolean(key,key.equals("Executed"));
            h.assertTrue(!com.example.dragonmaid.data.LifeStateMigration.restoreLegacyInjuryAi(sample,true,true,0),
                    "Untracked, executed or active save changed AI: "+key);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void injuryHealingBothForms(GameTestHelper h) {
        var player = owner(h);
        for (var type : java.util.List.of(IafEntityRegistry.FIRE_DRAGON.get(),
                IafEntityRegistry.ICE_DRAGON.get(), IafEntityRegistry.LIGHTNING_DRAGON.get())) {
            for (boolean humanoid : new boolean[]{false, true}) {
                var dragon = type.create(h.getLevel());
                dragon.tame(player);
                dragon.setAgeInDays(60);
                dragon.growDragon(0);
                dragon.setPos(player.position());
                h.getLevel().addFreshEntity(dragon);
                if (humanoid) human(dragon);
                dragon.setHealth(0);
                dragon.setModelDead(true);
                var state = DragonForms.state(dragon);
                int age = dragon.getAgeInTicks();
                h.assertTrue(!dragon.canBeHitByProjectile() && dragon.isPickable(), "Zero health blocks shots or prevents inspection");
                dragon.heal(10);
                h.assertTrue(dragon.getHealth() == 10 && dragon.isModelDead() && dragon.canBeHitByProjectile(), "Healing from zero changes injury too soon");
                dragon.setModelDead(false);
                h.assertTrue(dragon.isModelDead(), "Partial health allows leaving injury");
                dragon.growDragon(1);
                dragon.setAgeInTicks(age+1);
                dragon.setAgeInDays(61);
                h.assertTrue(dragon.getAgeInTicks() == age, "Injured dragon ages");
                state.dragonmaid$setRecoveryTicks(23999);
                com.example.dragonmaid.data.InjuryRecovery.tick(dragon);
                h.assertTrue(dragon.getHealth() == 20 && state.dragonmaid$getRecoveryTicks() == 0, "Daily healing is not ten points");
                dragon.invulnerableTime = 0;
                h.assertTrue(dragon.hurt(dragon.damageSources().generic(), 3) && dragon.getHealth() < 20, "Positive injury health cannot take damage");
                dragon.invulnerableTime = 0;
                dragon.hurt(dragon.damageSources().generic(), 9999);
                h.assertTrue(dragon.getHealth() == 0 && !dragon.isRemoved()
                        && com.example.dragonmaid.data.HumanoidLife.isInjured(dragon), "Repeated lethal hit actually kills dragon");
                player.setShiftKeyDown(false);
                int hungerBefore = dragon.getHunger();
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(IafItemRegistry.SICKLY_DRAGON_MEAL.get(), 2));
                dragon.interactAt(player, Vec3.ZERO, InteractionHand.MAIN_HAND);
                h.assertTrue(dragon.getHealth() == 0 && !dragon.isAgingDisabled()
                        && dragon.getHunger() == hungerBefore && player.getMainHandItem().getCount() == 2,
                        "Injury accepts sickly meal or consumes it");
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(IafItemRegistry.SICKLY_DRAGON_MEAL.get(), 2));
                dragon.interactAt(player, Vec3.ZERO, InteractionHand.OFF_HAND);
                h.assertTrue(dragon.getHealth() == 0 && !dragon.isAgingDisabled()
                        && player.getOffhandItem().getCount() == 2, "Offhand bypasses sickly meal restriction");
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(IafItemRegistry.DRAGON_MEAL.get(), 3));
                dragon.mobInteract(player, InteractionHand.MAIN_HAND);
                h.assertTrue(dragon.getHealth() == 32 && dragon.isModelDead() && dragon.getAgeInTicks() == age
                        && player.getMainHandItem().getCount() == 2, "Meal does not heal zero health by 32 without growth");
                dragon.mobInteract(player, InteractionHand.MAIN_HAND);
                h.assertTrue(dragon.getHealth() == 64 && player.getMainHandItem().getCount() == 1,
                        "Meal floor replaced native healing or consumption");
                dragon.setHealth(dragon.getMaxHealth() - 1);
                dragon.mobInteract(player, InteractionHand.MAIN_HAND);
                h.assertTrue(dragon.getHealth() == dragon.getMaxHealth() && !dragon.isModelDead()
                        && dragon.isOrderedToSit(), "Meal does not cap at full health and recover");
                dragon.setHealth(0);
                dragon.setModelDead(true);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COOKED_BEEF, 2));
                dragon.mobInteract(player, InteractionHand.MAIN_HAND);
                h.assertTrue(dragon.getHealth() == 8 && player.getMainHandItem().getCount() == 1, "Native beef heal/consumption changed");
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(IafItemRegistry.DRAGON_HORN.get()));
                player.getMainHandItem().getItem().interactLivingEntity(player.getMainHandItem(), player, dragon, InteractionHand.MAIN_HAND);
                h.assertTrue(!dragon.isRemoved() && !player.getMainHandItem().hasTag(), "Horn captures an injured dragon");
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(dragon.getSummoningCrystal()));
                dragon.mobInteract(player, InteractionHand.MAIN_HAND);
                h.assertTrue(com.github.alexthe666.iceandfire.item.ItemSummoningCrystal.hasDragon(player.getMainHandItem()), "Cannot bind injured dragon to crystal");
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                player.setShiftKeyDown(true);
                dragon.interactAt(player, Vec3.ZERO, InteractionHand.MAIN_HAND);
                h.assertTrue(player.containerMenu instanceof com.github.alexthe666.iceandfire.inventory.ContainerDragon
                        && dragon.getDeathStage() == 0, "Inspection fails or harvests injury");
                player.closeContainer();
                player.setShiftKeyDown(false);
                state.dragonmaid$setRecoveryTicks(12345);
                var saved = new CompoundTag();
                dragon.addAdditionalSaveData(saved);
                var loaded = type.create(h.getLevel());
                loaded.readAdditionalSaveData(saved);
                h.assertTrue(DragonForms.state(loaded).dragonmaid$getRecoveryTicks() == 12345
                        && loaded.getAgeInTicks() == age && loaded.isModelDead(), "Reload loses healing progress or injury");
                dragon.heal(dragon.getMaxHealth());
                com.example.dragonmaid.data.InjuryRecovery.tick(dragon);
                h.assertTrue(!dragon.isModelDead() && dragon.getCommand() == 1 && dragon.isOrderedToSit(), "Full health does not enter persistent seated rest");
                h.assertTrue(dragon.getTarget() == null && !dragon.isBreathingFire() && !dragon.isSleeping(),
                        "Completing recovery did not clear the old combat and sleep state");
                dragon.setCommand(2);
                h.assertTrue(!dragon.isOrderedToSit(), "Owner command does not release seated rest");
                dragon.discard();
            }
        }
        h.succeed();
    }

    private static Player owner(GameTestHelper h) {
        var owner = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "DragonMaidTest"));
        owner.setPos(h.absoluteVec(new Vec3(15, 2, 15)));
        h.getLevel().addNewPlayer(owner);
        return owner;
    }
    private static EntityDragonBase dragon(GameTestHelper h, Player owner) {
        var dragon = IafEntityRegistry.FIRE_DRAGON.get().create(h.getLevel());
        dragon.setAgeInDays(60);
        dragon.growDragon(0);
        dragon.tame(owner);
        dragon.setCustomName(Component.literal("Test Dragon"));
        dragon.setPos(h.absoluteVec(new Vec3(16, 2, 16)));
        dragon.setCommand(1);
        dragon.setOnGround(true);
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }
    private static void human(EntityDragonBase dragon) {
        DragonForms.state(dragon).dragonmaid$setKnowledge(300);
        DragonForms.state(dragon).dragonmaid$setHumanoid(true);
    }

    @GameTest(template = "empty")
    public static void progressionBoundaries(GameTestHelper h) {
        int[] totals = {0, 299, 300, 999, 1000, 2499, 2500, 5499, 5500, 9999, 10000};
        int[] levels = {0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5};
        for (int i = 0; i < totals.length; i++) h.assertTrue(Knowledge.level(totals[i]) == levels[i], "Incorrect cumulative threshold " + totals[i]);
        h.assertTrue(Knowledge.itemsToConsume(290, 64, 5) == 2, "Overconsumed five-XP materials");
        h.assertTrue(Knowledge.itemsToConsume(295, 64, 10) == 1, "Incorrect bottle rounding");
        h.assertTrue(Knowledge.itemsToConsume(300, 64, 10) == 0, "Consumed after unlock");
        h.assertTrue(Knowledge.afterLearning(0, Integer.MAX_VALUE, Integer.MAX_VALUE) == 300, "XP overflow");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void humanoidSurvivesSaveLoad(GameTestHelper h) {
        var owner = owner(h);
        var original = dragon(h, owner);
        human(original);
        original.setHealth(77);
        original.setHunger(61);
        original.dragonInventory.setItem(1, new ItemStack(IafItemRegistry.DRAGONARMOR_IRON_0.get()));
        var tag = original.saveWithoutId(new CompoundTag());
        var restored = IafEntityRegistry.FIRE_DRAGON.get().create(h.getLevel());
        restored.load(tag);
        h.assertTrue(DragonForms.isHumanoid(restored), "Lost human form");
        h.assertTrue(DragonForms.state(restored).dragonmaid$getKnowledge() == 300, "Lost knowledge");
        h.assertTrue(restored.getUUID().equals(original.getUUID()), "Changed identity");
        h.assertTrue(restored.isOwnedBy(owner), "Lost owner");
        h.assertTrue(restored.getHealth() == 77 && restored.getHunger() == 61,
                "Lost vitals: health=" + restored.getHealth() + " hunger=" + restored.getHunger());
        h.assertTrue(restored.getAgeInDays() == 60 && !restored.dragonInventory.getItem(1).isEmpty(), "Lost age or armor");
        h.assertTrue(restored.getBbHeight() < 2 && restored.getBbWidth() < 1, "Giant human collision box");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dragonFlightSurvivesLoad(GameTestHelper h) {
        var original = dragon(h, owner(h));
        original.setFlying(true);
        var restored = IafEntityRegistry.FIRE_DRAGON.get().create(h.getLevel());
        restored.load(original.saveWithoutId(new CompoundTag()));
        h.assertTrue(restored.isFlying() && !DragonForms.isHumanoid(restored), "Changed original dragon flight during load");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void booksConsumeOnceAndReturn(GameTestHelper h) {
        var owner = owner(h);
        var dragon = dragon(h, owner);
        var menu = new KnowledgeMenu(1, owner.getInventory(), dragon); owner.containerMenu = menu;
        menu.getSlot(0).set(new ItemStack(Items.BOOK, 64));
        h.assertTrue(menu.clickMenuButton(owner, 0), "Learning failed");
        int perBook = DragonMaidConfig.BOOK_EXPERIENCE.get();
        int consumed = Math.min(64, (Knowledge.HUMAN_THRESHOLD + perBook - 1) / perBook);
        h.assertTrue(menu.getSlot(0).getItem().getCount() == 64 - consumed, "Incorrect book consumption");
        h.assertTrue(DragonForms.state(dragon).dragonmaid$getKnowledge() == consumed * perBook,
                "Learning truncated whole-book experience at an old rank threshold");
        menu.removed(owner);
        h.assertTrue(owner.getInventory().countItem(Items.BOOK) == 64 - consumed, "Closing lost remaining books");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void strangerCannotLearnOrTransform(GameTestHelper h) {
        var dragon = dragon(h, owner(h));
        var stranger = owner(h);
        var menu = new KnowledgeMenu(1, stranger.getInventory(), dragon); stranger.containerMenu = menu;
        menu.getSlot(0).set(new ItemStack(Items.BOOK, 10));
        h.assertTrue(!menu.stillValid(stranger) && !menu.clickMenuButton(stranger, 0), "Stranger learned for dragon");
        h.assertTrue(menu.getSlot(0).getItem().getCount() == 10, "Invalid request consumed books");
        human(dragon);
        h.assertTrue(!DragonForms.toggle(dragon, stranger) && DragonForms.isHumanoid(dragon), "Stranger changed form");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void knowledgeMaterialsTransferLearnAndReturn(GameTestHelper h) {
        var materials = new net.minecraft.world.item.Item[]{Items.BOOK, IafItemRegistry.MANUSCRIPT.get(), Items.EXPERIENCE_BOTTLE};
        var values = new int[]{DragonMaidConfig.BOOK_EXPERIENCE.get(), DragonMaidConfig.MANUSCRIPT_EXPERIENCE.get(),
                DragonMaidConfig.EXPERIENCE_BOTTLE_EXPERIENCE.get()};
        for (int i = 0; i < materials.length; i++) {
            var owner = owner(h);
            var dragon = dragon(h, owner);
            int age = dragon.getAgeInDays(), playerXp = owner.totalExperience;
            var menu = new KnowledgeMenu(1, owner.getInventory(), dragon); owner.containerMenu = menu;
            h.assertTrue(menu.getSlot(0).mayPlace(new ItemStack(materials[i])), "Supported learning material rejected");
            owner.getInventory().setItem(9, new ItemStack(materials[i], 64));
            h.assertTrue(!menu.quickMoveStack(owner, KnowledgeMenu.PLAYER_START).isEmpty(), "Shift transfer into learning failed");
            menu.broadcastChanges();
            h.assertTrue(menu.perItem() == values[i], "Displayed item XP differs from server value");
            int initial = Knowledge.LEARNING_MAX - 2 * values[i] - 1;
            DragonForms.state(dragon).dragonmaid$setKnowledge(initial);
            int consumed = 3;
            menu.broadcastChanges();
            h.assertTrue(menu.previewCount() == 3 && menu.previewExperience() == 3 * values[i], "Preview differs from cap batch");
            h.assertTrue(menu.clickMenuButton(owner, 0), "Learning material was not consumed");
            h.assertTrue(DragonForms.state(dragon).dragonmaid$getKnowledge() == Knowledge.LEARNING_MAX + values[i] - 1,
                    "Learning consumed a partial item or truncated whole-item experience");
            h.assertTrue(menu.getSlot(0).getItem().getCount() == 64 - consumed, "Too many learning items consumed");
            h.assertTrue(!menu.clickMenuButton(owner, 0), "Duplicate click consumed items after cap");
            h.assertTrue(dragon.getAgeInDays() == age && owner.totalExperience == playerXp, "Learning changed age or player XP");
            menu.removed(owner);
            h.assertTrue(owner.getInventory().countItem(materials[i]) == 64 - consumed, "Closing lost learning materials");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void learningRejectsInvalidMaterialsAndStrangers(GameTestHelper h) {
        var owner = owner(h);
        var dragon = dragon(h, owner);
        var menu = new KnowledgeMenu(1, owner.getInventory(), dragon); owner.containerMenu = menu;
        for (var item : new net.minecraft.world.item.Item[]{Items.PAPER, Items.ENCHANTED_BOOK, Items.GLASS_BOTTLE}) {
            var invalid = new ItemStack(item, 3);
            h.assertTrue(!menu.getSlot(0).mayPlace(invalid), "Invalid item accepted by learning slot");
            menu.getSlot(0).set(invalid);
            h.assertTrue(!menu.clickMenuButton(owner, 0) && invalid.getCount() == 3, "Forced invalid item consumed");
        }
        var stranger = owner(h);
        for (var item : new net.minecraft.world.item.Item[]{IafItemRegistry.MANUSCRIPT.get(), Items.EXPERIENCE_BOTTLE}) {
            var stack = new ItemStack(item, 3);
            menu.getSlot(0).set(stack);
            h.assertTrue(!menu.clickMenuButton(stranger, 0) && stack.getCount() == 3, "Stranger consumed learning materials");
        }
        h.assertTrue(DragonForms.state(dragon).dragonmaid$getKnowledge() == 0, "Rejected input awarded knowledge");
        menu.removed(owner);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void unsafeExpansionIsRejected(GameTestHelper h) {
        var owner = owner(h);
        var dragon = dragon(h, owner);
        human(dragon);
        float halfWidth = DragonForms.dragonDimensions(dragon).width / 2;
        BlockPos obstacle = BlockPos.containing(dragon.getX() + halfWidth - 0.1, dragon.getY() + 1, dragon.getZ());
        h.getLevel().setBlockAndUpdate(obstacle, Blocks.BEDROCK.defaultBlockState());
        h.assertTrue(!DragonForms.toggle(dragon, owner), "Expanded into unbreakable bedrock");
        h.assertTrue(DragonForms.isHumanoid(dragon), "Rejected transformation changed form");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void humanoidProtectsTerrainAndBlocksRiding(GameTestHelper h) {
        var owner = owner(h);
        var dragon = dragon(h, owner);
        human(dragon);
        var pos = dragon.blockPosition().above();
        h.getLevel().setBlockAndUpdate(pos, Blocks.OAK_PLANKS.defaultBlockState());
        dragon.breakBlocks(true);
        dragon.stimulateFire(pos.getX(), pos.getY(), pos.getZ(), 1);
        h.assertTrue(h.getLevel().getBlockState(pos).is(Blocks.OAK_PLANKS), "Human destroyed terrain");
        h.assertTrue(!owner.startRiding(dragon, true), "Forced player riding bypassed restriction");
        dragon.setFlying(true);
        dragon.setHovering(true);
        h.assertTrue(!dragon.isFlying() && !dragon.isHovering(), "Human started flying");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void clawDoesNotHurtPassiveEntities(GameTestHelper h) {
        var dragon = dragon(h, owner(h));
        human(dragon);
        var zombie = EntityType.ZOMBIE.create(h.getLevel());
        zombie.setPos(dragon.position().add(0, 0, 1.5));
        zombie.setNoAi(true);
        h.getLevel().addFreshEntity(zombie);
        var sheep = EntityType.SHEEP.create(h.getLevel());
        sheep.setPos(dragon.position().add(0.5, 0, 1.5));
        sheep.setNoAi(true);
        h.getLevel().addFreshEntity(sheep);
        dragon.setTarget(zombie);
        float enemyHealth = zombie.getHealth(), sheepHealth = sheep.getHealth();
        HumanoidCombat.claw(dragon, 3);
        h.assertTrue(zombie.getHealth() < enemyHealth, "Claw missed hostile target");
        h.assertTrue(sheep.getHealth() == sheepHealth, "Claw hurt passive entity");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void hornRoundTripPreservesIdentity(GameTestHelper h) {
        var owner = owner(h);
        var dragon = dragon(h, owner);
        human(dragon);
        dragon.setHealth(81);
        dragon.setHunger(53);
        var banner = new ItemStack(Items.WHITE_BANNER);
        var pattern = new CompoundTag();
        pattern.putString("Pattern", "cr");
        pattern.putInt("Color", 14);
        var patterns = new net.minecraft.nbt.ListTag();
        patterns.add(pattern);
        banner.getOrCreateTagElement("BlockEntityTag").put("Patterns", patterns);
        dragon.dragonInventory.setItem(0, banner.copy());
        h.assertTrue(ItemStack.matches(dragon.getOffhandItem(), banner), "Banner slot not exposed to renderer");
        UUID uuid = dragon.getUUID();
        var horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get());
        owner.setItemSlot(EquipmentSlot.MAINHAND, horn);
        var result = horn.getItem().interactLivingEntity(horn, owner, dragon, InteractionHand.MAIN_HAND);
        h.assertTrue(result.consumesAction() && dragon.isRemoved(), "Horn failed to capture humanoid");
        var floor = h.absolutePos(new BlockPos(16, 1, 16));
        h.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        horn.useOn(new UseOnContext(owner, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false)));
        var restored = h.getLevel().getEntity(uuid);
        h.assertTrue(restored instanceof EntityDragonBase && DragonForms.isHumanoid(restored), "Horn lost human form or identity");
        var restoredDragon = (EntityDragonBase) restored;
        h.assertTrue(restoredDragon.getHealth() == 81 && restoredDragon.getHunger() == 53
                && DragonForms.state(restoredDragon).dragonmaid$getKnowledge() == 300, "Horn lost dragon data");
        h.assertTrue(ItemStack.matches(restoredDragon.getOffhandItem(), banner), "Horn lost banner color or pattern");
        h.succeed();
    }

    private static EntityLightningDragon humanLightning(GameTestHelper h) {
        var dragon = IafEntityRegistry.LIGHTNING_DRAGON.get().create(h.getLevel());
        dragon.tame(owner(h));
        dragon.setAgeInDays(60);
        dragon.growDragon(0);
        dragon.setPos(h.absoluteVec(new Vec3(16, 2, 16)));
        dragon.setOnGround(true);
        h.getLevel().addFreshEntity(dragon);
        human(dragon);
        dragon.setCommand(2);
        return dragon;
    }

    @GameTest(template = "empty")
    public static void lightningBeamUsesOriginalTargetAndProtectsTerrain(GameTestHelper h) {
        var dragon = humanLightning(h);
        var enemy = EntityType.ZOMBIE.create(h.getLevel());
        enemy.setPos(dragon.position().add(0, 0, 5));
        enemy.setNoAi(true);
        h.getLevel().addFreshEntity(enemy);
        var sheep = EntityType.SHEEP.create(h.getLevel());
        sheep.setPos(dragon.position().add(0, 0, 2));
        sheep.setNoAi(true);
        h.getLevel().addFreshEntity(sheep);
        float health = enemy.getHealth(), sheepHealth = sheep.getHealth();
        HumanoidCombat.breath(dragon, enemy, true);
        h.assertTrue(dragon.hasLightningTarget(), "Original lightning renderer has no synced target");
        h.assertTrue(enemy.getHealth() < health && sheep.getHealth() == sheepHealth, "Wrong lightning damage targets");
        h.assertTrue(dragon.getHeadPosition().distanceTo(dragon.getEyePosition()) < 0.001, "Beam starts at giant dragon head");
        h.assertTrue(dragon.getLightningTargetZ() > enemy.getZ(), "Beam does not reach the enemy");
        for (int y = 0; y < 3; y++) {
            h.getLevel().setBlockAndUpdate(dragon.blockPosition().offset(0, y, 3), Blocks.OAK_PLANKS.defaultBlockState());
        }
        enemy.invulnerableTime = 0;
        health = enemy.getHealth();
        HumanoidCombat.breath(dragon, enemy, true);
        h.assertTrue(dragon.getLightningTargetZ() <= dragon.getZ() + 3.001, "Visible lightning passes through the wall");
        h.assertTrue(enemy.getHealth() == health, "Lightning hurts through wall");
        h.assertTrue(h.getLevel().getBlockState(dragon.blockPosition().offset(0, 1, 3)).is(Blocks.OAK_PLANKS), "Lightning destroyed wall");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void lightningBeamStopsWithCombatAndForm(GameTestHelper h) {
        var dragon = humanLightning(h);
        var enemy = EntityType.ZOMBIE.create(h.getLevel());
        enemy.setPos(dragon.position().add(0, 0, 5));
        enemy.setNoAi(true);
        h.getLevel().addFreshEntity(enemy);
        dragon.setTarget(enemy);
        var goal = new HumanoidGoal(dragon);
        goal.tick();
        h.assertTrue(dragon.hasLightningTarget(), "Goal did not start beam");
        dragon.setTarget(null);
        goal.tick();
        h.assertTrue(!dragon.hasLightningTarget(), "Beam remained after target loss");
        dragon.setTarget(enemy);
        goal.tick();
        dragon.setCommand(1);
        goal.tick();
        h.assertTrue(!dragon.hasLightningTarget(), "Beam remained while resting");
        dragon.setCommand(2);
        goal.tick();
        DragonForms.state(dragon).dragonmaid$setHumanoid(false);
        h.assertTrue(!dragon.hasLightningTarget(), "Beam leaked into dragon form");
        human(dragon);
        dragon.setTarget(enemy);
        HumanoidCombat.breath(dragon, enemy, false);
        dragon.setModelDead(true);
        h.runAfterDelay(2, () -> {
            h.assertTrue(!dragon.hasLightningTarget(), "Corpse retained a permanent lightning beam");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void humanoidSleepFollowsOriginalDragonProgress(GameTestHelper h) {
        for (var type : java.util.List.of(IafEntityRegistry.FIRE_DRAGON.get(),
                IafEntityRegistry.ICE_DRAGON.get(), IafEntityRegistry.LIGHTNING_DRAGON.get())) {
            EntityDragonBase original = type.create(h.getLevel()), humanoid = type.create(h.getLevel());
            human(humanoid);
            for (int command : new int[]{0, 1, 2}) {
                original.setCommand(command);
                humanoid.setCommand(command);
                h.assertTrue(original.isTimeToWake() == humanoid.isTimeToWake(), "Form changed species wake schedule");
            }
            var originalLogic = new IafDragonLogic(original);
            var humanoidLogic = new IafDragonLogic(humanoid);
            for (boolean sleeping : new boolean[]{true, false}) {
                original.setInSittingPose(sleeping);
                humanoid.setInSittingPose(sleeping);
                for (int tick = 0; tick < 40; tick++) {
                    originalLogic.updateDragonCommon();
                    humanoidLogic.updateDragonCommon();
                    h.assertTrue(original.sleepProgress == humanoid.sleepProgress, "Form changed sleep/wake transition timing");
                }
                h.assertTrue(humanoid.sleepProgress == (sleeping ? 20F : 0F), "Sleep transition did not finish");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void threeSpeciesKeepGrowingWithoutFlight(GameTestHelper h) {
        var player = owner(h);
        EntityDragonBase[] dragons = {IafEntityRegistry.FIRE_DRAGON.get().create(h.getLevel()),
                IafEntityRegistry.ICE_DRAGON.get().create(h.getLevel()),
                IafEntityRegistry.LIGHTNING_DRAGON.get().create(h.getLevel())};
        for (int i = 0; i < dragons.length; i++) {
            var dragon = dragons[i];
            dragon.tame(player);
            dragon.setAgeInDays(60);
            dragon.growDragon(0);
            dragon.setCommand(1);
            dragon.setPos(h.absoluteVec(new Vec3(8 + i * 8, 2, 16)));
            h.getLevel().addFreshEntity(dragon);
            human(dragon);
        }
        h.runAfterDelay(5, () -> {
            for (var dragon : dragons) {
                h.assertTrue(dragon.getAgeInTicks() > 60 * 24000, "Human stopped aging: " + dragon.getType());
                h.assertTrue(!dragon.isFlying() && !dragon.isHovering(), "Human took flight");
                h.assertTrue(dragon instanceof com.github.alexthe666.iceandfire.entity.EntityIceDragon
                                ? dragon.getNavigation() instanceof com.example.dragonmaid.movement.HumanoidAmphibiousNavigation
                                : dragon.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.GroundPathNavigation,
                        "Human did not retain species-appropriate navigation");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void breathCannotPassThroughWalls(GameTestHelper h) {
        var dragon = dragon(h, owner(h));
        human(dragon);
        var zombie = EntityType.ZOMBIE.create(h.getLevel());
        zombie.setPos(dragon.position().add(0, 0, 5));
        zombie.setNoAi(true);
        h.getLevel().addFreshEntity(zombie);
        for (int y = 0; y < 3; y++) h.getLevel().setBlockAndUpdate(dragon.blockPosition().offset(0, y, 3), Blocks.OAK_PLANKS.defaultBlockState());
        float health = zombie.getHealth();
        HumanoidCombat.breath(dragon, zombie, true);
        for (int tick = 0; tick < 20; tick++) MovingBreaths.advance(h.getLevel());
        h.assertTrue(zombie.getHealth() == health, "Breath passed through wall");
        h.assertTrue(h.getLevel().getBlockState(dragon.blockPosition().offset(0, 1, 3)).is(Blocks.OAK_PLANKS), "Breath altered wall");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void breathDamagesOnlyHostiles(GameTestHelper h) {
        var dragon = dragon(h, owner(h));
        human(dragon);
        var zombie = EntityType.ZOMBIE.create(h.getLevel());
        zombie.setPos(dragon.position().add(0, 0, 4));
        zombie.setNoAi(true);
        h.getLevel().addFreshEntity(zombie);
        var sheep = EntityType.SHEEP.create(h.getLevel());
        sheep.setPos(dragon.position().add(0, 0, 2));
        sheep.setNoAi(true);
        h.getLevel().addFreshEntity(sheep);
        float zombieHealth = zombie.getHealth(), sheepHealth = sheep.getHealth();
        HumanoidCombat.breath(dragon, zombie, true);
        h.assertTrue(zombie.getHealth() == zombieHealth, "Fire breath hit instantly instead of travelling");
        for (int tick = 0; tick < 20; tick++) MovingBreaths.advance(h.getLevel());
        h.assertTrue(zombie.getHealth() < zombieHealth && zombie.isOnFire(), "Fire breath missed hostile or lost elemental effect");
        h.assertTrue(sheep.getHealth() == sheepHealth && !sheep.isOnFire(), "Breath hurt a passive animal");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void matureScalesAreNotRepeated(GameTestHelper h) {
        var dragon = dragon(h, owner(h));
        dragon.setAgeInDays(125);
        com.example.dragonmaid.data.DragonEvents.updateMolting(dragon);
        dragon.setAgeInDays(126);
        com.example.dragonmaid.data.DragonEvents.updateMolting(dragon);
        human(dragon);
        com.example.dragonmaid.data.DragonEvents.updateMolting(dragon);
        int count = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                dragon.getBoundingBox().inflate(4)).stream()
                .filter(e -> e.getItem().is(dragon.getVariantScale(dragon.getVariant())))
                .mapToInt(e -> e.getItem().getCount()).sum();
        h.assertTrue(count == DragonMaidConfig.MATURE_SCALES.get(), "Duplicate molt or wrong scale amount: " + count);
        h.succeed();
    }
}
