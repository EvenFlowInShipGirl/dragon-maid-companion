package com.example.dragonmaid.movement;

import com.example.dragonmaid.combat.DragonShield;
import com.example.dragonmaid.data.HumanoidWater;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Land movement keeps vanilla stepping; water movement never requests a jump. */
public final class HumanoidMoveControl extends MoveControl {
    private static final double LONGSWORD_WALK_MULTIPLIER = .55;
    private final EntityDragonBase dragon;
    private boolean wasInWater;
    private Path shorePath;
    private Vec3 shore;
    private int shoreUntil;

    public HumanoidMoveControl(EntityDragonBase dragon) { super(dragon); this.dragon = dragon; }

    @Override public void setWantedPosition(double x, double y, double z, double speed) {
        if (DragonShield.of(dragon).autonomousLongswordGuard()) speed *= LONGSWORD_WALK_MULTIPLIER;
        super.setWantedPosition(x, y, z, speed);
    }

    public boolean steering() {
        return operation == Operation.MOVE_TO && !dragon.getNavigation().isDone()
                && dragon.canMove() && !dragon.isNoAi()
                && (HumanoidWater.active(dragon) || remainingShoreExit() != null);
    }

    public void rememberShoreExit(Vec3 destination) {
        shore = destination;
        shorePath = dragon.getNavigation().getPath();
        shoreUntil = dragon.tickCount + 12;
    }

    public Vec3 remainingShoreExit() {
        if (shore == null || dragon.tickCount >= shoreUntil || dragon.getNavigation().getPath() != shorePath
                || dragon.getNavigation().isDone() || !dragon.canMove() || dragon.isNoAi() || dragon.isPassenger()
                || dragon.position().distanceToSqr(shore) < 0.25) return null;
        return shore;
    }

    @Override public void tick() {
        if (!dragon.isInWater() && remainingShoreExit() == null) {
            if (wasInWater) dragon.setXRot(0);
            wasInWater = false;
            super.tick();
            return;
        }
        wasInWater = true;
        dragon.setXxa(0);
        dragon.setYya(0);
        if (!steering()) {
            dragon.setSpeed(0);
            dragon.setZza(0);
            dragon.setXRot(rotlerp(dragon.getXRot(), 0, 5));
            return;
        }
        double dx = wantedX - dragon.getX(), dz = wantedZ - dragon.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        if (horizontal > 0.05) {
            float yaw = (float)(Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
            dragon.setYRot(rotlerp(dragon.getYRot(), yaw, 30));
            dragon.yBodyRot = dragon.getYRot();
        }
        dragon.setSpeed((float)Math.min(0.35, speedModifier * dragon.getAttributeValue(Attributes.MOVEMENT_SPEED)));
        dragon.setZza(horizontal > 0.05 ? 1 : 0);
        float pitch = HumanoidWater.canDive(dragon) && HumanoidWater.submerged(dragon)
                ? (float)-Math.toDegrees(Math.atan2(wantedY - dragon.getY(), Math.max(horizontal, 0.1))) : 0;
        dragon.setXRot(rotlerp(dragon.getXRot(), Mth.clamp(pitch, -60, 60), 5));
    }
}
