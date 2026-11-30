package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class InteractionPermissionGameTests {
    @GameTest(template = "empty")
    public static void firstRankHumanCommandsAndPermissions(GameTestHelper h) {
        var owner = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "CommandOwner"));
        var stranger = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "CommandOther"));
        owner.setPos(h.absoluteVec(new Vec3(3, 2, 3)));
        stranger.setPos(owner.position());
        owner.setGameMode(GameType.SURVIVAL);
        stranger.setGameMode(GameType.SURVIVAL);
        h.getLevel().addNewPlayer(owner);
        h.getLevel().addNewPlayer(stranger);
        var dragon = IafEntityRegistry.ICE_DRAGON.get().create(h.getLevel());
        dragon.setAgeInDays(60); dragon.growDragon(0); dragon.tame(owner); dragon.setNoAi(true);
        dragon.setPos(owner.position().add(1, 0, 0)); dragon.setOnGround(true);
        var state = DragonForms.state(dragon);
        state.dragonmaid$setKnowledge(300); state.dragonmaid$setHumanoid(true);
        h.getLevel().addFreshEntity(dragon);
        try {
            owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
            owner.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, net.minecraft.world.item.ItemStack.EMPTY);
            dragon.setCommand(0);

            owner.interactOn(dragon, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(dragon.getCommand() == 1, "level one could not command");
            owner.interactOn(dragon, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(dragon.getCommand() == 2, "command did not advance");
            owner.interactOn(dragon, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(dragon.getCommand() == 0, "command did not wrap");
            stranger.interactOn(dragon, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(dragon.getCommand() == 0, "stranger changed command");
            owner.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD));
            h.assertTrue(owner.interactOn(dragon, net.minecraft.world.InteractionHand.MAIN_HAND) == net.minecraft.world.InteractionResult.PASS,
                    "empty main hand blocked offhand");
            h.assertTrue(dragon.getCommand() == 0, "offhand changed command");
            owner.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, net.minecraft.world.item.ItemStack.EMPTY);
            owner.setGameMode(GameType.SPECTATOR);
            owner.interactOn(dragon, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(dragon.getCommand() == 0, "spectator changed command");
        } finally {
            owner.setGameMode(GameType.SURVIVAL);
            dragon.discard();
            h.getLevel().removePlayerImmediately(owner, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            h.getLevel().removePlayerImmediately(stranger, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        }
        h.succeed();
    }
    @GameTest(template = "empty")
    public static void changingToSpectatorRevokesDragonManagement(GameTestHelper h) {
        var owner = FakePlayerFactory.get(h.getLevel(),
                new GameProfile(UUID.randomUUID(), "PermissionTest"));
        owner.setPos(h.absoluteVec(new Vec3(4.5, 2, 4.5)));
        h.getLevel().addNewPlayer(owner);
        var dragon = IafEntityRegistry.FIRE_DRAGON.get().create(h.getLevel());
        dragon.setAgeInDays(60);
        dragon.growDragon(0);
        dragon.tame(owner);
        dragon.setNoAi(true);
        dragon.setCustomName(Component.literal("Permission test"));
        dragon.setPos(owner.position().add(2, 0, 0));
        dragon.setOnGround(true);
        var state = DragonForms.state(dragon);
        state.dragonmaid$setKnowledge(300);
        h.getLevel().addFreshEntity(dragon);
        try {
            owner.setGameMode(GameType.SURVIVAL);
            h.assertTrue(dragon.getOwner() == owner && dragon.isOwnedBy(owner), "Test owner was not resolved");
            h.assertTrue(DragonForms.canManage(dragon, owner), "Normal owner lost management permission");
            // Ownership and proximity stay valid while the same owner changes game mode.
            owner.setGameMode(GameType.SPECTATOR);
            h.assertTrue(owner.isSpectator(), "Test did not switch the owner to spectator");
            for (boolean human : new boolean[]{false, true}) {
                state.dragonmaid$setHumanoid(human);
                h.assertTrue(!DragonForms.canManage(dragon, owner), "Spectator retained management permission");
                h.assertTrue(!DragonForms.toggle(dragon, owner)
                        && DragonForms.isHumanoid(dragon) == human, "Spectator changed dragon form");
                h.assertTrue(state.dragonmaid$getKnowledge() == 300, "Rejected operation changed knowledge");
            }
            owner.setGameMode(GameType.SURVIVAL);
            h.assertTrue(DragonForms.canManage(dragon, owner), "Returning owner did not regain permission");
        } finally {
            owner.setGameMode(GameType.SURVIVAL);
            dragon.discard();
            h.getLevel().removePlayerImmediately(owner, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        }
        h.succeed();
    }
}
