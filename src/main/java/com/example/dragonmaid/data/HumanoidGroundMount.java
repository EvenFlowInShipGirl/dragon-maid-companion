package com.example.dragonmaid.data;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityGorgon;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.phys.Vec3;

/** Ground vehicle rules shared by all three client-side appearances. */
public final class HumanoidGroundMount {
    private record RestoringRider(ServerPlayer player, EntityDragonBase dragon) {}
    private static final ThreadLocal<RestoringRider> RESTORING = new ThreadLocal<>();

    private HumanoidGroundMount() {}

    public static boolean restoreRider(ServerPlayer player, Entity vehicle, boolean force) {
        if (!(vehicle instanceof EntityDragonBase dragon) || !DragonForms.isHumanoid(dragon))
            return player.startRiding(vehicle, force);

        RestoringRider previous = RESTORING.get();
        RESTORING.set(new RestoringRider(player, dragon));
        try {
            return player.startRiding(dragon, force);
        } finally {
            if (previous == null) RESTORING.remove();
            else RESTORING.set(previous);
        }
    }

    public static boolean isRestoringRider(Player player, EntityDragonBase dragon) {
        RestoringRider restoring = RESTORING.get();
        return restoring != null && restoring.player() == player && restoring.dragon() == dragon;
    }

    public static boolean eligible(EntityDragonBase dragon, Entity passenger) {
        return passenger instanceof Player player && canRemainMounted(dragon, player)
                && DragonForms.withinManagementReach(dragon, player);
    }

    public static boolean canRemainMounted(EntityDragonBase dragon, Entity passenger) {
        // Vehicle packets can move the dragon before the passenger tick updates the seat.
        // The interaction radius applies to boarding, not the existing mount relationship.
        return passenger instanceof Player player && DragonForms.isHumanoid(dragon)
                && DragonForms.hasManagementPermission(dragon, player) && dragon.getDragonStage() >= 3
                && !dragon.isPassenger() && !dragon.isAiDisabled() && !EntityGorgon.isStoneMob(dragon);
    }

    public static boolean active(EntityDragonBase dragon) {
        return DragonForms.isHumanoid(dragon) && dragon.getControllingPassenger() instanceof Player;
    }

    public static boolean mount(EntityDragonBase dragon, Player player) {
        if (!eligible(dragon, player) || com.example.dragonmaid.movement.HumanoidFlight.airborne(dragon)
                || dragon.isVehicle() || player.isPassenger() || !player.startRiding(dragon))
            return false;
        dragon.setInSittingPose(false);
        dragon.setOrderedToSit(false);
        dragon.sleepProgress = 0;
        dragon.prevAnimationProgresses[1] = 0;
        dragon.setControlState((byte) 0);
        dragon.getNavigation().stop();
        dragon.setTarget(null);
        dragon.burningTarget = null;
        dragon.positionRider(player);
        return true;
    }

    public static double seatHeight(EntityDragonBase dragon) {
        return DragonForms.height(dragon) * .58;
    }

    public static Vec3 dismount(EntityDragonBase dragon, LivingEntity passenger) {
        double distance = (dragon.getBbWidth() + passenger.getBbWidth()) * .5 + .2;
        for (int quarterTurn : new int[]{1, -1, 2, 0}) {
            Vec3 offset = Vec3.directionFromRotation(0, dragon.getYRot() + quarterTurn * 90F).scale(distance);
            var position = BlockPos.containing(dragon.getX() + offset.x, dragon.getY(), dragon.getZ() + offset.z);
            Vec3 landing = DismountHelper.findSafeDismountLocation(passenger.getType(), dragon.level(), position, true);
            if (landing != null) return landing;
        }
        return dragon.position();
    }
}
