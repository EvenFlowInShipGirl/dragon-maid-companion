package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.DragonShield;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.example.dragonmaid.network.DragonNetwork;
import com.example.dragonmaid.network.HumanoidFlightInputMessage;
import com.github.alexthe666.iceandfire.client.IafKeybindRegistry;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class HumanoidFlightInput {
    private static EntityDragonBase previousMount;
    private static boolean wasDescending;
    private static boolean wasBreathing;
    private static boolean wasStriking;
    private static boolean wasGuarding;

    private HumanoidFlightInput() {}

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null || !(player.getVehicle() instanceof EntityDragonBase dragon)
                || !HumanoidFlight.validRider(dragon, player)) {
            previousMount = null;
            wasDescending = false;
            wasBreathing = false;
            wasStriking = false;
            wasGuarding = false;
            return;
        }
        // Minecraft releases KeyMapping state when focus is lost.
        boolean usable = minecraft.screen == null;
        boolean descend = usable && IafKeybindRegistry.dragon_down != null && IafKeybindRegistry.dragon_down.isDown();
        boolean breathe = usable && IafKeybindRegistry.dragon_fireAttack != null && IafKeybindRegistry.dragon_fireAttack.isDown();
        boolean strike = usable && IafKeybindRegistry.dragon_strike != null && IafKeybindRegistry.dragon_strike.isDown();
        boolean guard = usable && minecraft.options.keyUse.isDown() && HumanoidFlight.emptyHands(player)
                && DragonShield.hasGuardEquipment(dragon);
        HumanoidFlight.of(dragon).setDescend(descend);
        HumanoidFlight.of(dragon).setRiderAttacks(breathe, strike);
        if (dragon != previousMount || descend != wasDescending || breathe != wasBreathing
                || strike != wasStriking || guard != wasGuarding) {
            previousMount = dragon;
            wasDescending = descend;
            wasBreathing = breathe;
            wasStriking = strike;
            wasGuarding = guard;
            DragonNetwork.CHANNEL.sendToServer(new HumanoidFlightInputMessage(dragon.getId(), descend, breathe, strike, guard));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void reserveGuardUse(InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (event.isUseItem() && player != null && player.getVehicle() instanceof EntityDragonBase dragon
                && HumanoidFlight.validRider(dragon, player) && HumanoidFlight.emptyHands(player)
                && DragonShield.hasGuardEquipment(dragon)) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }
}
