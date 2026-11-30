package com.example.dragonmaid.movement;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.MiniatureForm;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Only real shoulder passengers supply lift. Player flight abilities are never granted or restored here. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class PerchFlight {
    private static final int JUMP = 1, DESCEND = 2;
    private static final double SLOW_FALL = -0.14, GLIDE = -0.02, POWERED_SPEED = 0.20;

    /** Input belongs to this player instance, not its UUID or save. */
    public interface Controls {
        int dragonmaid$perchKeys();
        void dragonmaid$perchKeys(int keys);
    }

    private PerchFlight() {}

    public static boolean isCarrierDragon(Player player, Entity passenger) {
        return passenger instanceof EntityDragonBase dragon && dragon.getVehicle() == player
                && player.getUUID().equals(dragon.getOwnerUUID()) && MiniatureForm.isShoulderMini(dragon);
    }

    public static int count(Player player) {
        if (!player.isVehicle() || !player.isAlive()) return 0;
        int count = 0;
        for (Entity passenger : player.getPassengers()) {
            if (isCarrierDragon(player, passenger) && ++count == 3) break;
        }
        return count;
    }

    public static boolean controlsDismount(Player player, EntityDragonBase dragon) {
        if (isCarrierDragon(player, dragon)) return true;
        return dragon.getVehicle() == player && player.getUUID().equals(dragon.getOwnerUUID())
                && (dragon.getDragonStage() == 1 || MiniatureForm.isSmall(dragon))
                && !DragonForms.isHumanoid(dragon) && count(player) > 0;
    }

    private static boolean canAssist(Player player) {
        return player.isAlive() && !player.isPassenger() && !player.isSleeping() && !player.isSpectator()
                && !player.getAbilities().flying && !player.isFallFlying()
                && !player.isSwimming() && !player.isInFluidType() && !player.onClimbable()
                && !player.hasEffect(MobEffects.LEVITATION) && !player.isAutoSpinAttack();
    }

    public static boolean supportsAirMovement(Player player) {
        return count(player) > 0 && !player.onGround() && canAssist(player);
    }

    public static void setLocalInput(Player player, boolean jump, boolean shift) {
        ((Controls)player).dragonmaid$perchKeys((jump ? JUMP : 0) | (shift ? DESCEND : 0));
    }

    public static void acceptInput(ServerPlayer player, boolean jump, boolean shift, boolean groundPress) {
        if (player == null) return;
        int count = count(player);
        int old = ((Controls)player).dragonmaid$perchKeys();
        setLocalInput(player, count > 0 && jump, count > 0 && shift);
        if (count == 0 || !groundPress || !shift || (old & DESCEND) != 0 || player.isPassenger()
                || player.isSpectator() || !hasFooting(player)) return;

        // Select before removing the adults: the mixed party's last hatchling must also come down.
        var dismount = player.getPassengers().stream().filter(passenger ->
                passenger instanceof EntityDragonBase dragon && controlsDismount(player, dragon)).toList();
        dismount.forEach(Entity::stopRiding);
        // The vanilla entity tracker broadcasts a vehicle's new riders to observers, excluding
        // the carrier's own connection. Send the final list, including any vetoed dismounts.
        player.connection.send(new ClientboundSetPassengersPacket(player));
    }

    /** Pre-travel vertical displacement is consumed by ordinary movement, collision and packet handling. */
    public static void beforeTravel(Player player) {
        if (player.level().isClientSide && !player.isLocalPlayer()) return;
        int count = count(player);
        if (count == 0) {
            ((Controls)player).dragonmaid$perchKeys(0);
            return;
        }
        if (!canAssist(player)) return;
        player.resetFallDistance();
        if (player.onGround()) return; // normal takeoff uses the player's jump
        int keys = ((Controls)player).dragonmaid$perchKeys();
        Vec3 velocity = player.getDeltaMovement();
        double y;
        if ((keys & DESCEND) != 0) y = -POWERED_SPEED;
        else if (count < 3) y = Math.max(velocity.y, count == 2 ? GLIDE : SLOW_FALL);
        else if ((keys & JUMP) != 0) y = POWERED_SPEED;
        else y = hasFooting(player) ? -0.001 : 0.0;
        if (y != velocity.y) player.setDeltaMovement(velocity.x, y, velocity.z);
    }

    public static boolean hasFooting(Player player) {
        // Vanilla's thin support footprint also works on slabs and when onGround lags a landing.
        AABB box = player.getBoundingBox();
        AABB feet = new AABB(box.minX, box.minY - 1.0E-6, box.minZ, box.maxX, box.minY, box.maxZ);
        return !player.level().noCollision(player, feet);
    }

    @SubscribeEvent public static void preventFall(LivingFallEvent event) {
        if (event.getEntity() instanceof Player player && count(player) > 0 && canAssist(player)) {
            player.resetFallDistance();
            event.setCanceled(true);
        }
    }

    /** Grant only the floating check exemption needed by this legitimate packet, not blanket flight. */
    public static boolean allowsFloating(ServerPlayer player, double deltaY) {
        if (!Double.isFinite(deltaY) || player.onGround() || !canAssist(player)) return false;
        int count = count(player);
        if (count == 0) return false;
        if (count < 3) return deltaY < -0.005;
        boolean ascending = (((Controls)player).dragonmaid$perchKeys() & (JUMP | DESCEND)) == JUMP;
        return deltaY <= (ascending ? POWERED_SPEED + 0.015 : 0.005);
    }
}
