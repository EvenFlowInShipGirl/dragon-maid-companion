package com.example.dragonmaid.petrification;

import com.example.dragonmaid.BuildFeatures;
import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.recall.RecallDragonPetrification;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityStoneStatue;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Stable stone/remedy API. Release compilation removes the deferred recall branch. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class DragonPetrification {
    public static final String MARKER = "DragonMaidPetrification";
    private DragonPetrification() {}

    public static boolean isRestoring(EntityDragonBase dragon) {
        if (BuildFeatures.RECALL) { return RecallDragonPetrification.isRestoring(dragon); }
        else { return BasicDragonPetrification.isRestoring(dragon); }
    }
    public static boolean protects(Entity entity) {
        if (BuildFeatures.RECALL) { return RecallDragonPetrification.protects(entity); }
        else { return BasicDragonPetrification.protects(entity); }
    }
    public static boolean isEligibleDragon(EntityDragonBase dragon) {
        if (BuildFeatures.RECALL) { return RecallDragonPetrification.isEligibleDragon(dragon); }
        else { return BasicDragonPetrification.isEligibleDragon(dragon); }
    }
    public static EntityStoneStatue buildStatue(LivingEntity target) {
        if (BuildFeatures.RECALL) { return RecallDragonPetrification.buildStatue(target); }
        else { return BasicDragonPetrification.buildStatue(target); }
    }
    public static boolean addStatue(Level world, Entity entity) {
        if (BuildFeatures.RECALL) { return RecallDragonPetrification.addStatue(world, entity); }
        else { return BasicDragonPetrification.addStatue(world, entity); }
    }
    public static InteractionResult restore(Player player, InteractionHand hand, EntityStoneStatue statue) {
        if (BuildFeatures.RECALL) { return RecallDragonPetrification.restore(player, hand, statue); }
        else { return BasicDragonPetrification.restore(player, hand, statue); }
    }
    public static InteractionResult placeStatue(UseOnContext context) {
        if (BuildFeatures.RECALL) { return RecallDragonPetrification.placeStatue(context); }
        else { return BasicDragonPetrification.placeStatue(context); }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void preventDuplicateDragon(EntityJoinLevelEvent event) {
        if (BuildFeatures.RECALL) { RecallDragonPetrification.preventDuplicateDragon(event); }
        else { BasicDragonPetrification.preventDuplicateDragon(event); }
    }
    @SubscribeEvent
    public static void statueMoved(EntityEvent.EnteringSection event) {
        if (BuildFeatures.RECALL) { RecallDragonPetrification.statueMoved(event); }
    }
    @SubscribeEvent
    public static void finishStatueJoin(TickEvent.ServerTickEvent event) {
        if (BuildFeatures.RECALL) { RecallDragonPetrification.finishStatueJoin(event); }
    }
    @SubscribeEvent
    public static void serverStopped(ServerStoppedEvent event) {
        if (BuildFeatures.RECALL) { RecallDragonPetrification.serverStopped(event); }
        else { BasicDragonPetrification.serverStopped(event); }
    }
}
