package com.example.dragonmaid.movement;

import com.example.dragonmaid.accessory.MiniatureForm;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/** Body-relative mounts: two shoulders, then the upper back; no model or age changes. */
public final class MiniaturePerch {
    private MiniaturePerch() {}

    public static boolean isCarriedBy(Player owner, EntityDragonBase dragon) {
        return dragon.getVehicle() == owner && owner.getUUID().equals(dragon.getOwnerUUID())
                && !DragonForms.isHumanoid(dragon);
    }

    public static void position(Player owner, EntityDragonBase dragon) {
        if (!MiniatureForm.isSmall(dragon) || dragon.getVehicle() != owner) return;
        int index = 0;
        for (var passenger : owner.getPassengers()) {
            if (passenger == dragon) break;
            if (passenger instanceof EntityDragonBase) index++;
        }
        float yaw = owner.yBodyRot * Mth.DEG_TO_RAD;
        double side = index == 0 ? 0.48 : index == 1 ? -0.48 : 0;
        double back = index < 2 ? 0.05 : 0.36;
        double height = owner.isCrouching() ? 1.18 : 1.4;
        if (index == 2) height += 0.15;
        dragon.setPos(owner.getX() + Mth.cos(yaw) * side + Mth.sin(yaw) * back,
                owner.getY() + height, owner.getZ() + Mth.sin(yaw) * side - Mth.cos(yaw) * back);
        // Native positioning only resets entity/head yaw. A previous attack otherwise leaves
        // the model's body facing its old target while the passenger follows the owner.
        dragon.setYBodyRot(owner.getYHeadRot());
        dragon.setXRot(0);
    }
}
