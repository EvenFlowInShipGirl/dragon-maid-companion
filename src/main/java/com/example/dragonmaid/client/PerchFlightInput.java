package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.movement.PerchFlight;
import com.example.dragonmaid.network.DragonNetwork;
import com.example.dragonmaid.network.PerchFlightInputMessage;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class PerchFlightInput {
    private static WeakReference<LocalPlayer> previousPlayer = new WeakReference<>(null);
    private static boolean previousShift;
    private static int sent = -1;
    private PerchFlightInput() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void read(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) return;
        var input = event.getInput();
        boolean available = Minecraft.getInstance().screen == null;
        boolean jump = available && input.jumping;
        boolean shift = available && input.shiftKeyDown;
        if (previousPlayer.get() != player) {
            previousPlayer = new WeakReference<>(player);
            sent = -1;
            previousShift = shift;
        }
        boolean pressed = shift && !previousShift;
        previousShift = input.shiftKeyDown;
        // The passenger relationship can arrive before its accessory/size state. Let the server
        // decide whether this input applies; a newly mounted adult must still see the first press.
        if (!player.isVehicle() || player.getPassengers().stream().noneMatch(EntityDragonBase.class::isInstance)) {
            sent = -1;
            return;
        }
        int keys = (jump ? 1 : 0) | (shift ? 2 : 0);
        PerchFlight.setLocalInput(player, jump, shift);
        if (sent != keys || pressed) {
            sent = keys;
            DragonNetwork.CHANNEL.sendToServer(new PerchFlightInputMessage(jump, shift, pressed && PerchFlight.hasFooting(player)));
        }
    }
}
