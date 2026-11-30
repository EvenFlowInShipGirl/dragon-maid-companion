package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.advancement.DragonAdvancements;
import com.example.dragonmaid.advancement.HumanoidCompanions;
import com.example.dragonmaid.combat.HumanoidCombat;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.mojang.authlib.GameProfile;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.network.NetworkHooks;

/** Uses real mock connections: Forge deliberately rejects advancements for FakePlayer. */
@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class AdvancementGameTests {
    private static boolean done(ServerPlayer player, ResourceLocation id) {
        var advancement = player.server.getAdvancements().getAdvancement(id);
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static void clear(ServerPlayer player, ResourceLocation id) {
        var advancement = player.server.getAdvancements().getAdvancement(id);
        if (advancement == null) throw new AssertionError("Missing advancement " + id);
        player.getAdvancements().revoke(advancement, "completed");
    }

    private static ServerPlayer player(GameTestHelper h) {
        var id = UUID.randomUUID();
        var player = new ServerPlayer(h.getLevel().getServer(), h.getLevel(),
                new GameProfile(id, "test-" + id.toString().substring(0, 8))) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return true; }
        };
        var connection = new Connection(PacketFlow.SERVERBOUND);
        // Vanilla's helper passes an inactive Connection to placeNewPlayer. Forge's
        // login hooks require its channel and pipeline before firing the login event.
        var channel = new EmbeddedChannel(new ChannelInitializer<Channel>() {
            @Override protected void initChannel(Channel ch) {
                ch.pipeline().addLast("packet_handler", connection);
            }
        });
        try {
            h.assertTrue(connection.channel() == channel && connection.isConnected(),
                    "Mock player channel was not activated");
            NetworkHooks.registerServerLoginChannel(connection,
                    new ClientIntentionPacket("gametest", 0, ConnectionProtocol.LOGIN));
            connection.setProtocol(ConnectionProtocol.PLAY);
            player.server.getPlayerList().placeNewPlayer(connection, player);
            return player;
        } catch (RuntimeException | Error failure) {
            try {
                if (player.server.getPlayerList().getPlayer(id) == player)
                    player.server.getPlayerList().remove(player);
            } finally { channel.finishAndReleaseAll(); }
            throw failure;
        }
    }

    private static void remove(ServerPlayer player) {
        var channel = (EmbeddedChannel) player.connection.connection.channel();
        try { player.server.getPlayerList().remove(player); }
        finally { channel.finishAndReleaseAll(); }
    }

    private static EntityDragonBase dragon(GameTestHelper h, ServerPlayer player,
            EntityType<? extends EntityDragonBase> type) {
        var dragon = type.create(h.getLevel());
        dragon.tame(player);
        dragon.setAgeInDays(60);
        dragon.growDragon(0);
        dragon.setCustomName(Component.literal("Milestone test"));
        DragonForms.state(dragon).dragonmaid$setKnowledge(300);
        dragon.setNoAi(true);
        dragon.setPos(h.absoluteVec(new Vec3(4.5, 2, 4.5)));
        h.getLevel().addFreshEntity(dragon);
        return dragon;
    }

    private static Zombie zombie(GameTestHelper h) {
        var zombie = EntityType.ZOMBIE.create(h.getLevel());
        zombie.setNoAi(true);
        zombie.setPos(h.absoluteVec(new Vec3(6.5, 2, 4.5)));
        h.getLevel().addFreshEntity(zombie);
        return zombie;
    }

    @GameTest(template = "empty")
    public static void trinityNeedsSimultaneousOwnedDifferentSpecies(GameTestHelper h) {
        var player = player(h);
        var stranger = player(h);
        var fire = dragon(h, player, IafEntityRegistry.FIRE_DRAGON.get());
        var secondFire = dragon(h, player, IafEntityRegistry.FIRE_DRAGON.get());
        var ice = dragon(h, player, IafEntityRegistry.ICE_DRAGON.get());
        var foreignLightning = dragon(h, stranger, IafEntityRegistry.LIGHTNING_DRAGON.get());
        var lightning = dragon(h, player, IafEntityRegistry.LIGHTNING_DRAGON.get());
        try {
            for (var companion : java.util.List.of(fire, secondFire, ice, foreignLightning))
                DragonForms.state(companion).dragonmaid$setHumanoid(true);
            HumanoidCompanions.check(player);
            h.assertTrue(!done(player, DragonAdvancements.TRINITY_OF_DRAGONS), "Duplicates or another owner's dragon counted");
            DragonForms.state(secondFire).dragonmaid$setHumanoid(false);
            DragonForms.state(fire).dragonmaid$setHumanoid(false);
            DragonForms.state(lightning).dragonmaid$setHumanoid(true);
            HumanoidCompanions.check(player);
            h.assertTrue(!done(player, DragonAdvancements.TRINITY_OF_DRAGONS), "Historical fire ownership counted after changing form");
            for (var companion : java.util.List.of(secondFire, ice, foreignLightning, lightning))
                companion.setPos(h.absoluteVec(new Vec3(12.5, 2, 4.5)));
            player.setPos(h.absoluteVec(new Vec3(2.5, 2, 4.5)));
            fire.setOnGround(true);
            h.assertTrue(DragonForms.toggle(fire, player), "Owner could not transform the final species");
            h.assertTrue(done(player, DragonAdvancements.TRINITY_OF_DRAGONS), "Three owned human species did not award automatically");
            h.assertTrue(!done(stranger, DragonAdvancements.TRINITY_OF_DRAGONS), "Trinity awarded a bystander");
            DragonForms.state(fire).dragonmaid$setHumanoid(false);
            h.assertTrue(done(player, DragonAdvancements.TRINITY_OF_DRAGONS), "Earned milestone was revoked by a later form change");
        } finally {
            for (var companion : java.util.List.of(fire, secondFire, ice, foreignLightning, lightning)) companion.discard();
            remove(player); remove(stranger);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void trinityLoginUsesCurrentOwnershipAndCountsInjuries(GameTestHelper h) {
        var player = player(h);
        var stranger = player(h);
        var fire = dragon(h, player, IafEntityRegistry.FIRE_DRAGON.get());
        var ice = dragon(h, player, IafEntityRegistry.ICE_DRAGON.get());
        var lightning = dragon(h, player, IafEntityRegistry.LIGHTNING_DRAGON.get());
        try {
            DragonForms.state(fire).dragonmaid$setHumanoid(true);
            DragonForms.state(ice).dragonmaid$setHumanoid(true);
            fire.setOwnerUUID(stranger.getUUID());
            DragonForms.state(lightning).dragonmaid$setHumanoid(true);
            HumanoidCompanions.check(player);
            h.assertTrue(!done(player, DragonAdvancements.TRINITY_OF_DRAGONS), "Transferred dragon counted for its old owner");
            fire.setOwnerUUID(player.getUUID());
            h.assertTrue(!done(player, DragonAdvancements.TRINITY_OF_DRAGONS), "Ownership setter unexpectedly triggered a scan");
            DragonAdvancements.login(new PlayerEvent.PlayerLoggedInEvent(player));
            h.assertTrue(done(player, DragonAdvancements.TRINITY_OF_DRAGONS), "Login failed to check current companions");
            clear(player, DragonAdvancements.TRINITY_OF_DRAGONS);
            fire.setModelDead(true);
            fire.setHealth(0);
            HumanoidCompanions.check(player);
            h.assertTrue(done(player, DragonAdvancements.TRINITY_OF_DRAGONS), "Zero-health recoverable injury did not count");
            clear(player, DragonAdvancements.TRINITY_OF_DRAGONS);
            DragonForms.state(fire).dragonmaid$setExecuted(true);
            HumanoidCompanions.check(player);
            h.assertTrue(!done(player, DragonAdvancements.TRINITY_OF_DRAGONS), "Permanently dead dragon counted");
        } finally {
            fire.discard(); ice.discard(); lightning.discard();
            remove(player); remove(stranger);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void trinityRechecksWhenSavedHumanJoinsWorld(GameTestHelper h) {
        var player = player(h);
        var fire = dragon(h, player, IafEntityRegistry.FIRE_DRAGON.get());
        var ice = dragon(h, player, IafEntityRegistry.ICE_DRAGON.get());
        var lightning = dragon(h, player, IafEntityRegistry.LIGHTNING_DRAGON.get());
        for (var companion : java.util.List.of(fire, ice, lightning))
            DragonForms.state(companion).dragonmaid$setHumanoid(true);
        var saved = lightning.saveWithoutId(new CompoundTag());
        lightning.discard();
        HumanoidCompanions.check(player);
        h.assertTrue(!done(player, DragonAdvancements.TRINITY_OF_DRAGONS), "Stored/removed humanoid counted");
        // Horn release and chunk loading both restore NBT before adding the entity.
        var released = IafEntityRegistry.LIGHTNING_DRAGON.get().create(h.getLevel());
        released.load(saved);
        h.getLevel().addFreshEntity(released);
        h.runAfterDelay(2, () -> {
            try {
                h.assertTrue(done(player, DragonAdvancements.TRINITY_OF_DRAGONS), "Restored humanoid failed to trigger automatically");
                h.succeed();
            } finally {
                fire.discard(); ice.discard(); released.discard(); remove(player);
            }
        });
    }

    @GameTest(template = "empty")
    public static void firstJoinGivesOneGuidePerPlayer(GameTestHelper h) {
        var first = player(h);
        var second = player(h);
        try {
            for (var player : java.util.List.of(first, second)) {
                h.assertTrue(done(player, DragonAdvancements.WELCOME), "Login did not award welcome");
                h.assertTrue(player.getInventory().countItem(ModItems.DRAGON_MAID_GUIDE.get()) == 1,
                        "Login did not give exactly one guide");
                DragonAdvancements.login(new PlayerEvent.PlayerLoggedInEvent(player));
                DragonAdvancements.login(new PlayerEvent.PlayerLoggedInEvent(player));
                h.assertTrue(player.getInventory().countItem(ModItems.DRAGON_MAID_GUIDE.get()) == 1,
                        "Repeated login duplicated the guide");
                player.getInventory().clearContent();
                DragonAdvancements.login(new PlayerEvent.PlayerLoggedInEvent(player));
                h.assertTrue(player.getInventory().countItem(ModItems.DRAGON_MAID_GUIDE.get()) == 0,
                        "Losing the guide granted another starter reward");
            }
        } finally { remove(first); remove(second); }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void onlySuccessfulOwnedTransformationAwards(GameTestHelper h) {
        var player = player(h);
        var stranger = player(h);
        var dragon = dragon(h, player, IafEntityRegistry.FIRE_DRAGON.get());
        try {
            player.setPos(h.absoluteVec(new Vec3(2.5, 2, 4.5)));
            stranger.setPos(player.position());
            dragon.setOnGround(false);
            h.assertTrue(!DragonForms.toggle(dragon, player), "Airborne transform succeeded");
            h.assertTrue(!done(player, DragonAdvancements.CLOSER_COMPANION), "Failed transform awarded milestone");
            dragon.setOnGround(true);
            h.assertTrue(!DragonForms.toggle(dragon, stranger), "Stranger transformed dragon");
            h.assertTrue(DragonForms.toggle(dragon, player), "Owner could not transform dragon");
            h.assertTrue(done(player, DragonAdvancements.CLOSER_COMPANION), "Successful transform missed milestone");
            h.assertTrue(!done(stranger, DragonAdvancements.CLOSER_COMPANION), "Stranger received owner's milestone");
        } finally { dragon.discard(); remove(player); remove(stranger); }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void monsterKillsBelongToHumanDragonsOwner(GameTestHelper h) {
        var player = player(h);
        var stranger = player(h);
        try {
            for (var type : java.util.List.of(IafEntityRegistry.FIRE_DRAGON.get(),
                    IafEntityRegistry.ICE_DRAGON.get(), IafEntityRegistry.LIGHTNING_DRAGON.get())) {
                var dragon = dragon(h, player, type);
                try {
                    clear(player, DragonAdvancements.MAID_FOR_HUNTING);
                    var victim = zombie(h);
                    victim.hurt(h.getLevel().damageSources().mobAttack(dragon), 1000);
                    h.assertTrue(!done(player, DragonAdvancements.MAID_FOR_HUNTING), "Dragon-form kill counted");
                    DragonForms.state(dragon).dragonmaid$setHumanoid(true);
                    var cow = EntityType.COW.create(h.getLevel());
                    cow.hurt(h.getLevel().damageSources().mobAttack(dragon), 1000);
                    h.assertTrue(!done(player, DragonAdvancements.MAID_FOR_HUNTING), "Passive animal counted");
                    var target = zombie(h);
                    HumanoidCombat.damage(dragon, target, 3, 1000);
                    h.assertTrue(done(player, DragonAdvancements.MAID_FOR_HUNTING), "Elemental human kill missed");
                    h.assertTrue(!done(stranger, DragonAdvancements.MAID_FOR_HUNTING), "Kill awarded a bystander");
                    clear(player, DragonAdvancements.MAID_FOR_HUNTING);
                    zombie(h).hurt(h.getLevel().damageSources().mobAttack(dragon), 1000);
                    h.assertTrue(done(player, DragonAdvancements.MAID_FOR_HUNTING), "Human melee kill missed");
                } finally { dragon.discard(); }
            }
        } finally { remove(player); remove(stranger); }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void burningKeepsCreditButAnotherKillerDoesNot(GameTestHelper h) {
        var player = player(h);
        var stranger = player(h);
        var dragon = dragon(h, player, IafEntityRegistry.FIRE_DRAGON.get());
        try {
            DragonForms.state(dragon).dragonmaid$setHumanoid(true);
            var victim = zombie(h);
            HumanoidCombat.damage(dragon, victim, 3, 1);
            DragonForms.state(dragon).dragonmaid$setHumanoid(false);
            victim.invulnerableTime = 0;
            victim.hurt(h.getLevel().damageSources().onFire(), 1000);
            h.assertTrue(done(player, DragonAdvancements.MAID_FOR_HUNTING), "Human breath's burning kill missed");
            clear(player, DragonAdvancements.MAID_FOR_HUNTING);
            DragonForms.state(dragon).dragonmaid$setHumanoid(true);
            var stolen = zombie(h);
            HumanoidCombat.damage(dragon, stolen, 3, 1);
            stolen.invulnerableTime = 0;
            stolen.hurt(h.getLevel().damageSources().playerAttack(stranger), 1000);
            h.assertTrue(!done(player, DragonAdvancements.MAID_FOR_HUNTING), "Another player's kill credited dragon");
            h.assertTrue(!done(stranger, DragonAdvancements.MAID_FOR_HUNTING), "Player kill counted as dragon kill");
        } finally { dragon.discard(); remove(player); remove(stranger); }
        h.succeed();
    }
}
