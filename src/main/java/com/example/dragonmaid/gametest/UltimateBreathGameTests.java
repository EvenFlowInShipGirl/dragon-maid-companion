package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.combat.HumanoidGoal;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.combat.BreathProfile;
import com.example.dragonmaid.combat.HumanoidCombat;
import com.example.dragonmaid.combat.MovingBreaths;
import com.example.dragonmaid.combat.SafeDragonCharges;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.menu.AccessoryMenu;
import com.example.dragonmaid.recipe.ModRecipes;
import com.example.dragonmaid.recipe.UltimateDragonBreathRecipe;
import com.google.gson.JsonParser;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.network.NetworkHooks;

/** Fixed crafting, combined effects, live damage paths and native equipment persistence. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class UltimateBreathGameTests {
    private static final ResourceLocation RECIPE = id("ultimate_dragon_breath_device");
    private static final ResourceLocation BOOK = id("book/ultimate_dragon_breath_device");
    private static final int[] PERIMETER = {0,1,2,3,5,6,7,8};

    @GameTest(template = "empty", batch = "ultimate_breath")
    public static void onlyExactTopLightningLeftFireRightIceCraftsAndAllOtherLayoutsReject(GameTestHelper h) {
        var recipe = recipe(h);
        h.assertTrue(recipe instanceof UltimateDragonBreathRecipe
                && recipe.getSerializer() == ModRecipes.ULTIMATE_DRAGON_BREATH.get(),"Ultimate recipe serializer missing");
        int accepted = 0, combinations = 0;
        for (int lightning : PERIMETER) for (int fire : PERIMETER) for (int ice : PERIMETER) {
            if (lightning == fire || lightning == ice || fire == ice) continue;
            var grid = arrangement(lightning,fire,ice); combinations++;
            boolean expected = lightning == 1 && fire == 3 && ice == 5;
            boolean matches = recipe.matches(grid,h.getLevel());
            h.assertTrue(matches == expected,"Ultimate accepted/rejected wrong exact arrangement: "+lightning+","+fire+","+ice);
            if (matches) accepted++;
        }
        h.assertTrue(combinations == 336 && accepted == 1,"Did not cover all 336 distinct peripheral arrangements");
        var valid = canonical();
        var found = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING,valid,h.getLevel());
        h.assertTrue(found.isPresent() && found.get().getId().equals(RECIPE),"Recipe manager rejected the fixed recipe");
        var result = recipe.assemble(valid,h.getLevel().registryAccess());
        h.assertTrue(result.is(ultimate()) && result.getCount() == 1 && result.getMaxStackSize() == 1,"Wrong ultimate result");
        for (int slot : new int[]{1,3,4,5}) {
            var missing = canonical(); missing.setItem(slot,ItemStack.EMPTY); reject(h,missing,"missing component");
        }
        for (int slot : new int[]{0,2,6,7,8}) {
            var extra = canonical(); extra.setItem(slot,new ItemStack(Items.STONE)); reject(h,extra,"extra material");
        }
        var duplicate = canonical(); duplicate.setItem(5,new ItemStack(ModItems.STEAMING_DRINK.get())); reject(h,duplicate,"duplicate fire");
        var swappedCenter = canonical(); swappedCenter.setItem(4,swappedCenter.getItem(1));
        swappedCenter.setItem(1,new ItemStack(ModItems.DRAGON_BREATH_EMBLEM.get())); reject(h,swappedCenter,"swapped center");
        var shifted = grid(3,3);
        for (int i = 0; i < 6; i++) shifted.setItem(i+3,valid.getItem(i).copy()); reject(h,shifted,"shifted down");
        for (int[] size : new int[][]{{2,2},{3,2},{2,3},{4,4},{4,3},{3,4}})
            h.assertTrue(!recipe.canCraftInDimensions(size[0],size[1]) && !recipe.matches(grid(size[0],size[1]),h.getLevel()),
                    "Ultimate recipe accepted non-3x3 grid");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "ultimate_breath")
    public static void nativeJsonAndWireKeepFixedLocationsAndCanonicalTwoRowIngredients(GameTestHelper h) {
        var serializer = ModRecipes.ULTIMATE_DRAGON_BREATH.get();
        var parsed = serializer.fromJson(RECIPE,JsonParser.parseString("""
                {"type":"dragonmaid:ultimate_dragon_breath","category":"misc","pattern":[" L ","FBI"],
                 "key":{"L":{"item":"dragonmaid:lightning_discharge_device"},"F":{"item":"dragonmaid:steaming_drink"},
                        "B":{"item":"dragonmaid:dragon_breath_emblem"},"I":{"item":"dragonmaid:icy_drink"}},
                 "result":{"item":"dragonmaid:ultimate_dragon_breath_device","count":1}}
                """).getAsJsonObject());
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            serializer.toNetwork(buffer,(UltimateDragonBreathRecipe)recipe(h)); var received = serializer.fromNetwork(RECIPE,buffer);
            h.assertTrue(buffer.readableBytes() == 0,"Ultimate recipe packet left unread data");
            for (var candidate : List.of(parsed,received)) {
                h.assertTrue(candidate.getWidth() == 3 && candidate.getHeight() == 2 && candidate.getIngredients().size() == 6,
                        "Native display/autofill dimensions were lost");
                for (int slot = 0; slot < 6; slot++) {
                    var input = canonical().getItem(slot); var ingredient = candidate.getIngredients().get(slot);
                    h.assertTrue(input.isEmpty() ? ingredient.isEmpty() : ingredient.test(input),"Canonical ingredient slot changed");
                }
                h.assertTrue(candidate.matches(canonical(),h.getLevel()) && !candidate.matches(arrangement(1,5,3),h.getLevel())
                        && !candidate.matches(arrangement(7,3,5),h.getLevel()),"Round trip permitted mirrors or arbitrary surrounding cells");
            }
        } finally { buffer.release(); }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "ultimate_breath")
    public static void actualNativeAutofillAndCraftConsumeOneOfEachWithoutRemainders(GameTestHelper h) {
        try (var f = new PlayerFixture(h)) {
            var recipe = recipe(h); f.player.awardRecipes(List.of(recipe));
            for (boolean all : new boolean[]{false,true}) {
                f.player.getInventory().clearContent();
                for (int copy = 0; copy < 3; copy++) for (int material = 0; material < 4; material++)
                    f.player.getInventory().setItem(copy*4+material,new ItemStack(components().get(material)));
                var menu = crafting(h,f.player); menu.handlePlacement(all,recipe,f.player);
                h.assertTrue(menu.recipeMatches(recipe) && menu.getSlot(0).getItem().is(ultimate()),"Native placement failed fixed two-row pattern");
                for (int slot = 0; slot < 9; slot++) {
                    var expected = canonical().getItem(slot); var actual = menu.getSlot(slot+1).getItem();
                    h.assertTrue(expected.isEmpty() ? actual.isEmpty() : actual.is(expected.getItem()) && actual.getCount() == 1,
                            "Native recipe book moved a component or overstacked a single accessory");
                }
                for (var material : components()) h.assertTrue(f.player.getInventory().countItem(material) == 2,"Autofill lost or duplicated material");
                var output = menu.getSlot(0).remove(1);
                h.assertTrue(output.is(ultimate()) && output.getCount() == 1,"Actual craft produced wrong result");
                menu.getSlot(0).onTake(f.player,output);
                for (int slot = 1; slot <= 9; slot++) h.assertTrue(menu.getSlot(slot).getItem().isEmpty(),"Accessory component invented a remainder");
                for (var material : components()) h.assertTrue(f.player.getInventory().countItem(material) == 2,"Craft consumed extra materials");
            }
            for (int missing = 0; missing < 4; missing++) {
                f.player.getInventory().clearContent();
                for (int material = 0; material < 4; material++) if (material != missing)
                    f.player.getInventory().setItem(material,new ItemStack(components().get(material)));
                var incomplete = crafting(h,f.player); incomplete.handlePlacement(false,recipe,f.player);
                for (int slot = 0; slot < 10; slot++) h.assertTrue(incomplete.getSlot(slot).getItem().isEmpty(),"Missing component allowed autofill");
                for (int material = 0; material < 4; material++) h.assertTrue(f.player.getInventory().countItem(components().get(material))
                        == (material == missing ? 0 : 1),"Rejected placement consumed a material");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "ultimate_breath")
    public static void eachDirectComponentPermanentlyDiscoversSilentBookAndRecipe(GameTestHelper h) {
        try (var f = new PlayerFixture(h)) {
            var gate = f.player.server.getAdvancements().getAdvancement(BOOK);
            h.assertTrue(gate != null && gate.getDisplay() == null && gate.getParent() == null,"Ultimate chapter created visible milestone");
            for (var material : components()) {
                resetDiscovery(f.player); f.player.getInventory().setItem(0,new ItemStack(material)); f.player.inventoryMenu.broadcastChanges();
                h.assertTrue(done(f.player) && f.player.getRecipeBook().contains(RECIPE),"Sole direct component did not unlock chapter/recipe");
                f.player.getInventory().clearContent(); f.player.inventoryMenu.broadcastChanges();
                h.assertTrue(done(f.player),"Removing component relocked chapter");
            }
            resetDiscovery(f.player); f.player.getInventory().setItem(0,new ItemStack(ultimate())); f.player.inventoryMenu.broadcastChanges();
            h.assertTrue(!done(f.player),"Finished ultimate bypassed component discovery"); f.player.awardRecipes(List.of(recipe(h)));
            h.assertTrue(!done(f.player),"Recipe command bypassed component discovery");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "ultimate_breath")
    public static void allThreeSpeciesBothFormsAcceptUltimateAndFutureDuplicateEffectsUseHighestOnly(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (int kind = 0; kind < 3; kind++) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(types().get(kind),human,3); var menu = new AccessoryMenu(81,f.owner.getInventory(),dragon); f.owner.containerMenu = menu;
                h.assertTrue(DragonAccessories.accepts(new ItemStack(ultimate()),dragon) && menu.getSlot(5).mayPlace(new ItemStack(ultimate())),
                        "Universal ultimate was rejected by one dragon species/form");
                menu.setCarried(new ItemStack(ultimate())); menu.clicked(5,0,ClickType.PICKUP,f.owner);
                h.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(5).getItem().is(ultimate()),"Actual menu did not equip ultimate");
                near(h,DragonAccessories.breathDamageMultiplier(dragon),multiplier(kind),"Ultimate species/form damage mismatch");
                h.assertTrue(DragonAccessories.enhancesBreath(dragon),"Ultimate speed effect was missing");
                equip(dragon,0,null); equip(dragon,3,ultimate());
                near(h,DragonAccessories.breathDamageMultiplier(dragon),1,"Locked ultimate was active");
                h.assertTrue(!DragonAccessories.enhancesBreath(dragon),"Locked ultimate reduced resource use");
                DragonForms.state(dragon).dragonmaid$setKnowledgeLevel(3);
                equip(dragon,0,ultimate()); equip(dragon,2,speciesItems().get(kind));
                near(h,DragonAccessories.breathDamageMultiplier(dragon),multiplier(kind),"Ultimate stacked with duplicate or species accessory");
                int base = DragonMaidConfig.BREATH_RECOVERY.get();
                h.assertTrue(DragonAccessories.breathRecoveryTicks(dragon,base) == (kind != 0 ? (base*85+99)/100 : base),
                        "Duplicate ultimates stacked cooldown reduction");
                equip(dragon,1,ModItems.DRAGON_BREATH_EMBLEM.get());
                near(h,DragonAccessories.breathDamageMultiplier(dragon),multiplier(kind),"Base emblem changed ultimate damage");
                h.assertTrue(DragonAccessories.enhancesBreath(dragon),"Base emblem disabled ultimate speed effect");
                equip(dragon,0,null); equip(dragon,1,null); equip(dragon,2,null); equip(dragon,3,null); menu.removed(f.owner);
                near(h,DragonAccessories.breathDamageMultiplier(dragon),1,"Removing all accessories left ultimate damage");
                h.assertTrue(!DragonAccessories.enhancesBreath(dragon),"Removing all accessories left ultimate resource benefit");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "ultimate_breath")
    public static void actualNativeHornPersistsUltimateForEverySpeciesAndForm(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            for (int kind = 0; kind < 3; kind++) for (boolean human : new boolean[]{false,true}) {
                var dragon = f.dragon(types().get(kind),human,3); equip(dragon,0,ultimate());
                var uuid = dragon.getUUID(); var horn = new ItemStack(IafItemRegistry.DRAGON_HORN.get());
                f.owner.setItemInHand(InteractionHand.MAIN_HAND,horn);
                var result = horn.getItem().interactLivingEntity(horn,f.owner,dragon,InteractionHand.MAIN_HAND);
                h.assertTrue(result.consumesAction() && dragon.isRemoved(),"Actual horn could not capture ultimate-equipped dragon");
                horn = ItemStack.of(horn.save(new CompoundTag())); f.owner.setItemInHand(InteractionHand.MAIN_HAND,horn);
                var floor = BlockPos.containing(f.owner.position().add(4,-2,0)); h.getLevel().setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
                horn.useOn(new UseOnContext(f.owner,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(floor),Direction.UP,floor,false)));
                var entity = h.getLevel().getEntity(uuid); h.assertTrue(entity instanceof EntityDragonBase,"Actual horn lost dragon identity");
                var restored = (EntityDragonBase)entity; f.dragons.add(restored);
                h.assertTrue(DragonForms.isHumanoid(restored) == human && DragonForms.state(restored).dragonmaid$getAccessories().getItem(0).is(ultimate()),
                        "Actual horn lost ultimate or form");
                near(h,DragonAccessories.breathDamageMultiplier(restored),multiplier(kind),"Restored ultimate damage did not match species");
                h.assertTrue(DragonAccessories.enhancesBreath(restored),"Restored ultimate speed effect was missing");
                h.getLevel().setBlockAndUpdate(floor,Blocks.AIR.defaultBlockState()); restored.discard();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "ultimate_breath")
    public static void realFireIceGoalsCombineBoostedWaveAndReducedRecoveryThenUnequipRestoresBoth(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            int base = DragonMaidConfig.BREATH_RECOVERY.get(), reduced = (base*85+99)/100;
            for (int kind = 1; kind < 3; kind++) {
                var dragon = f.dragon(types().get(kind),true,3); var target = f.target(dragon); equip(dragon,0,ultimate());
                var goal = new HumanoidGoal(dragon);
                int ticks = DragonMaidConfig.BREATH_WINDUP.get()+BreathProfile.forDragon(dragon).duration();
                for (int i = 0; i < ticks; i++) goal.tick();
                h.assertTrue(goal.saveCombatState().getInt("BreathCooldown") == reduced,"Ultimate goal did not assign reduced per-burst recovery");
                h.assertTrue(MovingBreaths.activeCount(h.getLevel(),dragon.getUUID()) == 1,"Actual goal did not launch a fire/ice wave");
                equip(dragon,0,null); float before = target.getHealth(); advanceWave(h,dragon);
                near(h,before-target.getHealth(),9F*1.5F,"Ultimate goal wave lost enhanced launch snapshot on unequip");
                h.assertTrue(goal.saveCombatState().getInt("BreathCooldown") == reduced,"Unequip retroactively changed assigned recovery");
                resetTarget(target); var unenhanced = new HumanoidGoal(dragon);
                for (int i = 0; i < ticks; i++) unenhanced.tick();
                h.assertTrue(unenhanced.saveCombatState().getInt("BreathCooldown") == base,"Next burst retained removed ultimate recovery");
                before = target.getHealth(); advanceWave(h,dragon);
                near(h,before-target.getHealth(),9,"Next burst retained removed ultimate damage"); target.discard();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "ultimate_breath")
    public static void realLightningGoalCombinesBeamDamageAndExactTenthsThenUnequipRestoresBoth(GameTestHelper h) {
        try (var f = new DragonFixture(h)) {
            var dragon = f.dragon(types().get(0),true,3); var target = f.target(dragon); equip(dragon,0,ultimate());
            var goal = new HumanoidGoal(dragon); float before = target.getHealth();
            for (int i = 0; i < 10; i++) goal.tick();
            near(h,before-target.getHealth(),4.5F*1.3F,"Ultimate live lightning goal did not boost its real damage frame");
            h.assertTrue(units(goal.saveCombatState()) == 510,"Ultimate ten lightning ticks did not spend exactly nine reserve");
            resetTarget(target); before = target.getHealth(); equip(dragon,0,null); goal.tick();
            near(h,before-target.getHealth(),4.5,"Removing ultimate did not restore next live beam damage");
            h.assertTrue(units(goal.saveCombatState()) == 500,"Removing ultimate did not restore whole-unit resource consumption");
            equip(dragon,0,ultimate()); goal.tick();
            h.assertTrue(units(goal.saveCombatState()) == 491,"Re-equipping ultimate lost exact fractional consumption");
            dragon.setTarget(null); goal.tick();
            h.assertTrue(units(goal.saveCombatState()) == 501,"Ultimate changed ordinary recharge speed");
        }
        h.succeed();
    }

    private static ResourceLocation id(String path) { return new ResourceLocation(DragonMaid.MODID,path); }
    private static Item ultimate() { return ModItems.ULTIMATE_DRAGON_BREATH_DEVICE.get(); }
    private static List<Item> components() { return List.of(ModItems.DRAGON_BREATH_EMBLEM.get(),ModItems.LIGHTNING_DISCHARGE_DEVICE.get(),ModItems.STEAMING_DRINK.get(),ModItems.ICY_DRINK.get()); }
    private static List<Item> speciesItems() { return List.of(ModItems.LIGHTNING_DISCHARGE_DEVICE.get(),ModItems.STEAMING_DRINK.get(),ModItems.ICY_DRINK.get()); }
    private static List<EntityType<? extends EntityDragonBase>> types() { return List.of(IafEntityRegistry.LIGHTNING_DRAGON.get(),IafEntityRegistry.FIRE_DRAGON.get(),IafEntityRegistry.ICE_DRAGON.get()); }
    private static float multiplier(int kind) { return kind == 0 ? 1.3F : 1.5F; }
    private static CraftingRecipe recipe(GameTestHelper h) { return (CraftingRecipe)h.getLevel().getRecipeManager().byKey(RECIPE).orElseThrow(); }
    private static CraftingMenu crafting(GameTestHelper h,ServerPlayer player) { return new CraftingMenu(1,player.getInventory(),ContainerLevelAccess.create(h.getLevel(),h.absolutePos(BlockPos.ZERO))); }
    private static TransientCraftingContainer canonical() { return arrangement(1,3,5); }
    private static TransientCraftingContainer arrangement(int lightning,int fire,int ice) {
        var grid = grid(3,3); grid.setItem(4,new ItemStack(ModItems.DRAGON_BREATH_EMBLEM.get()));
        grid.setItem(lightning,new ItemStack(ModItems.LIGHTNING_DISCHARGE_DEVICE.get())); grid.setItem(fire,new ItemStack(ModItems.STEAMING_DRINK.get()));
        grid.setItem(ice,new ItemStack(ModItems.ICY_DRINK.get())); return grid;
    }
    private static TransientCraftingContainer grid(int width,int height) {
        return new TransientCraftingContainer(new AbstractContainerMenu(null,-1) {
            @Override public ItemStack quickMoveStack(Player player,int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        },width,height);
    }
    private static void reject(GameTestHelper h,TransientCraftingContainer grid,String reason) { h.assertTrue(!recipe(h).matches(grid,h.getLevel()),"Ultimate accepted "+reason); }
    private static void near(GameTestHelper h,double actual,double expected,String message) { h.assertTrue(Math.abs(actual-expected) < 0.005,message+": actual="+actual+", expected="+expected); }
    private static void equip(EntityDragonBase dragon,int slot,Item item) { DragonForms.state(dragon).dragonmaid$getAccessories().setItem(slot,item == null ? ItemStack.EMPTY : new ItemStack(item)); }
    private static void resetTarget(Zombie target) { target.invulnerableTime = 0; target.clearFire(); target.removeAllEffects(); target.setHealth(target.getMaxHealth()); }
    private static void advanceWave(GameTestHelper h,EntityDragonBase dragon) {
        var profile = BreathProfile.forDragon(dragon); int steps = (int)Math.ceil(profile.range()/profile.speed())+2;
        for (int i = 0; i < steps; i++) MovingBreaths.advance(h.getLevel());
        h.assertTrue(MovingBreaths.activeCount(h.getLevel(),dragon.getUUID()) == 0,"Wave outlived profile");
    }
    private static int units(CompoundTag state) { return state.getInt("LightningReserve")*10-state.getInt("LightningUseRemainder"); }
    private static void resetDiscovery(ServerPlayer player) {
        player.getInventory().clearContent(); player.inventoryMenu.broadcastChanges(); player.resetRecipes(List.of(player.server.getRecipeManager().byKey(RECIPE).orElseThrow()));
        for (var path : List.of(BOOK,id("recipes/misc/ultimate_dragon_breath_device"))) {
            var advancement = player.server.getAdvancements().getAdvancement(path);
            if (advancement == null) throw new AssertionError("Missing ultimate discovery: "+path);
            for (String criterion : advancement.getCriteria().keySet()) player.getAdvancements().revoke(advancement,criterion);
        }
    }
    private static boolean done(ServerPlayer player) {
        var advancement = player.server.getAdvancements().getAdvancement(BOOK);
        if (advancement == null) throw new AssertionError("Missing ultimate chapter"); return player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static final class DragonFixture implements AutoCloseable {
        private final GameTestHelper h;
        private final ServerPlayer owner;
        private final List<EntityDragonBase> dragons = new ArrayList<>();
        private final List<Zombie> targets = new ArrayList<>();
        private DragonFixture(GameTestHelper h) {
            this.h = h; owner = FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"SpeciesOwner"));
            owner.setGameMode(GameType.SURVIVAL); var horizontal = h.absoluteVec(new Vec3(4.5,0,4.5));
            owner.setPos(horizontal.x,h.getLevel().getMaxBuildHeight()-24,horizontal.z); h.getLevel().addNewPlayer(owner);
        }
        private EntityDragonBase dragon(EntityType<? extends EntityDragonBase> type,boolean human,int stage) {
            var dragon = type.create(h.getLevel()); dragons.add(dragon);
            dragon.setAgeInDays((stage-1)*25+1); dragon.growDragon(0); dragon.tame(owner);
            dragon.setNoAi(true); dragon.setNoGravity(true); dragon.setCommand(0);
            dragon.setPos(owner.position().add(1,0,0)); dragon.setOnGround(true);
            DragonForms.state(dragon).dragonmaid$setKnowledge(300); DragonForms.state(dragon).dragonmaid$setHumanoid(human);
            h.getLevel().addFreshEntity(dragon); dragon.setHealth(dragon.getMaxHealth()); return dragon;
        }
        private Zombie target(EntityDragonBase dragon) {
            var target = EntityType.ZOMBIE.create(h.getLevel()); targets.add(target);
            target.setNoAi(true); target.setNoGravity(true); target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); target.setHealth(1000);
            var eye = dragon.getEyePosition(); target.setPos(eye.add(0,-target.getBbHeight()*0.5,5));
            h.getLevel().addFreshEntity(target); dragon.setTarget(target);
            h.assertTrue(BreathProfile.forDragon(dragon).canHit(dragon,target),"Fixture target is blocked or out of range"); return target;
        }
        @Override public void close() {
            targets.forEach(Entity::discard); dragons.forEach(Entity::discard);
            h.getLevel().removePlayerImmediately(owner,Entity.RemovalReason.DISCARDED);
        }
    }
    private static final class PlayerFixture implements AutoCloseable {
        private final ServerPlayer player;
        private final EmbeddedChannel channel;
        private PlayerFixture(GameTestHelper h) {
            var uuid = UUID.randomUUID();
            player = new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(uuid,"species-"+uuid.toString().substring(0,8)));
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(new ChannelInitializer<Channel>() {
                @Override protected void initChannel(Channel ch) { ch.pipeline().addLast("packet_handler",connection); }
            });
            try {
                NetworkHooks.registerServerLoginChannel(connection,new ClientIntentionPacket("gametest",0,ConnectionProtocol.LOGIN));
                connection.setProtocol(ConnectionProtocol.PLAY); player.server.getPlayerList().placeNewPlayer(connection,player);
            } catch (RuntimeException | Error failure) {
                try { if (player.server.getPlayerList().getPlayer(uuid) == player) player.server.getPlayerList().remove(player); }
                finally { channel.finishAndReleaseAll(); }
                throw failure;
            }
        }
        @Override public void close() {
            try { player.server.getPlayerList().remove(player); } finally { channel.finishAndReleaseAll(); }
        }
    }
}
