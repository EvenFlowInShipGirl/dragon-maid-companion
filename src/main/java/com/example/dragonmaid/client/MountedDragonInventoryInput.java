package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.util.ICustomMoveController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class MountedDragonInventoryInput {
    private enum Sneak { IDLE, HELD, HELD_IN_FLIGHT, USED_FOR_INVENTORY, RELEASED }

    private static EntityDragonBase mount;
    private static Sneak sneak = Sneak.IDLE;

    private MountedDragonInventoryInput() {}

    @SubscribeEvent
    public static void key(InputEvent.Key event) {
        var options = Minecraft.getInstance().options;
        handle(options.keyShift.matches(event.getKey(), event.getScanCode()),
                options.keyInventory.matches(event.getKey(), event.getScanCode()), event.getAction());
    }

    @SubscribeEvent
    public static void mouse(InputEvent.MouseButton.Post event) {
        var options = Minecraft.getInstance().options;
        handle(options.keyShift.matchesMouse(event.getButton()), options.keyInventory.matchesMouse(event.getButton()),
                event.getAction());
    }

    private static void handle(boolean sneakKey, boolean inventoryKey, int action) {
        if (!sneakKey && !inventoryKey) return;
        var minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (!trackMount(minecraft)) return;
        if (sneakKey) {
            if (action == GLFW.GLFW_PRESS) {
                // Keep the existing hold-to-dismount-on-contact behavior of humanoid flight.
                sneak = HumanoidFlight.dismountInAir(player) ? Sneak.HELD_IN_FLIGHT : Sneak.HELD;
            } else if (action == GLFW.GLFW_RELEASE) {
                sneak = sneak == Sneak.HELD ? Sneak.RELEASED : Sneak.IDLE;
            }
        }
        if (!inventoryKey || action == GLFW.GLFW_RELEASE || sneak == Sneak.IDLE || sneak == Sneak.RELEASED
                || !minecraft.options.keyInventory.consumeClick()) return;
        // Drain key repeats before vanilla can queue the rider's inventory.
        if (sneak == Sneak.USED_FOR_INVENTORY) return;
        sneak = Sneak.USED_FOR_INVENTORY;
        player.sendOpenInventory();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) trackMount(Minecraft.getInstance());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void movement(MovementInputUpdateEvent event) {
        var minecraft = Minecraft.getInstance();
        if (event.getEntity() != minecraft.player) return;
        trackMount(minecraft);
        if (mount == null) return;
        event.getInput().shiftKeyDown = dismountRequested();
        if (sneak == Sneak.RELEASED) sneak = Sneak.IDLE;
    }

    public static boolean nativeDismount(ICustomMoveController controller, boolean original) {
        trackMount(Minecraft.getInstance());
        return controller == mount ? dismountRequested() : original;
    }

    private static boolean dismountRequested() {
        return sneak == Sneak.RELEASED || sneak == Sneak.HELD_IN_FLIGHT;
    }

    private static boolean trackMount(Minecraft minecraft) {
        var current = DragonForms.managedMount(minecraft.player);
        boolean acceptsInput = current != null && minecraft.screen == null && minecraft.getOverlay() == null
                && minecraft.isWindowActive();
        if (current != mount || !acceptsInput) sneak = Sneak.IDLE;
        mount = current;
        return acceptsInput;
    }
}
