package com.example.dragonmaid.accessory;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.network.DragonNetwork;
import com.example.dragonmaid.network.MiniatureSizeMessage;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import java.util.UUID;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/** Visual size is independent of age, stage and combat stats. An unequipped dragon
 * may temporarily retain its small footprint until it can safely expand. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class MiniatureForm {
    private static final UUID MOVEMENT_MODIFIER = UUID.fromString("949d0f31-a92f-4a21-ae1d-388f117ddf32");

    public static boolean hasDragonEffect(EntityDragonBase dragon) {
        return isSmall(dragon) && ((Holder)dragon).dragonmaid$miniWorn() && !DragonForms.isHumanoid(dragon);
    }

    public static double movementLimit(EntityDragonBase dragon) {
        var config = com.example.dragonmaid.config.CompanionBalanceConfig.values();
        return (dragon.minimumSpeed + (dragon.maximumSpeed - dragon.minimumSpeed)
                * config.movementAge() / 125.0) * config.movementMultiplier();
    }

    /** Keep native age attributes intact and update only when equipment, form or growth changes. */
    public static void refreshMovement(EntityDragonBase dragon) {
        if (dragon.level().isClientSide) return;
        var speed = dragon.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        double offset = hasDragonEffect(dragon) ? Math.min(0, movementLimit(dragon) - speed.getBaseValue()) : 0;
        var previous = speed.getModifier(MOVEMENT_MODIFIER);
        if (previous != null && previous.getAmount() == offset) return;
        speed.removeModifier(MOVEMENT_MODIFIER);
        if (offset != 0) speed.addTransientModifier(new AttributeModifier(MOVEMENT_MODIFIER,
                "Miniature dragon movement", offset, AttributeModifier.Operation.ADDITION));
    }

    public interface Holder {
        boolean dragonmaid$small();
        boolean dragonmaid$miniWorn();
        boolean dragonmaid$readingSize();
        void dragonmaid$sizeState(boolean small, boolean worn);
    }

    private MiniatureForm() {}

    public static boolean isSmall(EntityDragonBase dragon) {
        return ((Holder) dragon).dragonmaid$small();
    }

    /** Carrying depends on the worn charm, not on the dragon's real growth stage. */
    public static boolean isShoulderMini(EntityDragonBase dragon) {
        return isSmall(dragon) && ((Holder) dragon).dragonmaid$miniWorn()
                && !DragonForms.isHumanoid(dragon)
                && dragon.isTame() && dragon.getOwnerUUID() != null
                && dragon.isAlive() && !dragon.isModelDead();
    }

    public static boolean isMatureMini(EntityDragonBase dragon) {
        return isShoulderMini(dragon) && dragon.getDragonStage() >= 3;
    }

    /** IAF uses each species' own render-size curve, not vanilla baby scale. */
    public static float visualSize(EntityDragonBase dragon) {
        float real = dragon.getRenderSize();
        int visualDays = com.example.dragonmaid.config.CompanionBalanceConfig.values().visualAge();
        if (!isSmall(dragon) || dragon.getAgeInDays() <= visualDays) return real;
        float[] first = dragon.growth_stages[0];
        return Math.min(real, first[0] + (first[1] - first[0]) / 25F * visualDays);
    }

    public static int humanoidModelStage(EntityDragonBase dragon) {
        return isSmall(dragon) ? 3 : dragon.getDragonStage();
    }

    /** Called on an accessory cache change, never by a renderer. */
    public static void equipmentChanged(EntityDragonBase dragon, boolean effect) {
        Holder holder = (Holder) dragon;
        if (dragon.level().isClientSide || holder.dragonmaid$readingSize()) return;
        boolean worn = effect && dragon.isTame() && dragon.getOwnerUUID() != null;
        boolean previous = holder.dragonmaid$miniWorn();
        if (previous == worn && isSmall(dragon) == worn) {
            refreshMovement(dragon);
            return;
        }
        apply(dragon, worn);
        if (previous && !worn && isSmall(dragon) && dragon.getOwner() instanceof ServerPlayer owner)
            owner.displayClientMessage(Component.translatable("message.dragonmaid.miniature_waiting"), true);
    }

    public static void retry(EntityDragonBase dragon) {
        Holder holder = (Holder) dragon;
        if (holder.dragonmaid$small() != holder.dragonmaid$miniWorn()
                && (dragon.tickCount + dragon.getId()) % 20 == 0)
            apply(dragon, holder.dragonmaid$miniWorn());
    }

    private static void apply(EntityDragonBase dragon, boolean worn) {
        Holder holder = (Holder) dragon;
        boolean small = holder.dragonmaid$small();
        boolean requested = worn;
        // A player riding a large dragon should not suddenly be perched on a tiny one.
        if (worn && !small && dragon.getPassengers().stream().anyMatch(Player.class::isInstance)) requested = false;
        if (!worn && small && !canGrowHere(dragon)) requested = true;
        if (small == requested && holder.dragonmaid$miniWorn() == worn) return;
        setState(dragon, requested, worn);
        if (dragon.isAddedToWorld())
            DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon), MiniatureSizeMessage.of(dragon));
    }

    public static void setState(EntityDragonBase dragon, boolean small, boolean worn) {
        boolean changed = isSmall(dragon) != small;
        ((Holder) dragon).dragonmaid$sizeState(small, worn);
        refreshMovement(dragon);
        if (changed) dragon.refreshDimensions();
    }

    private static boolean canGrowHere(EntityDragonBase dragon) {
        // Horns and statues restore their position/vehicle after reading NBT.
        if (!dragon.isAddedToWorld()) return false;
        EntityDimensions full = DragonForms.isHumanoid(dragon)
                ? DragonForms.humanoidDimensions(dragon, dragon.getPose(), false)
                : dragon.getType().getDimensions().scale(Math.min(dragon.getRenderSize() * 0.35F, 7F));
        if (dragon.isPassenger()) {
            if (!(dragon.getVehicle() instanceof Player rider)) return false;
            if (dragon.getDragonStage() > 1) return landFromShoulder(dragon, rider, full);
        }
        if (full.width <= dragon.getBbWidth() && full.height <= dragon.getBbHeight()) return true;
        return clear(dragon, full.makeBoundingBox(dragon.position()));
    }

    private static boolean landFromShoulder(EntityDragonBase dragon, Player rider, EntityDimensions full) {
        if (!rider.onGround()) return false;
        double offset = (full.width + rider.getBbWidth()) * 0.5 + 0.25;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            Vec3 landing = rider.position().add(direction.getStepX() * offset, 0, direction.getStepZ() * offset);
            AABB bounds = full.makeBoundingBox(landing);
            AABB path = dragon.getBoundingBox().expandTowards(landing.subtract(dragon.position()));
            if (!clear(dragon, bounds) || !clear(dragon, path)) continue;
            BlockPos floor = BlockPos.containing(landing.x, landing.y - 0.01, landing.z);
            if (!dragon.level().getBlockState(floor).isFaceSturdy(dragon.level(), floor, Direction.UP)) continue;
            dragon.stopRiding();
            if (dragon.isPassenger()) return false; // A mount event may veto the dismount.
            dragon.moveTo(landing.x, landing.y, landing.z, dragon.getYRot(), dragon.getXRot());
            return true;
        }
        return false;
    }

    private static boolean clear(EntityDragonBase dragon, AABB box) {
        AABB bounds = box.deflate(1.0E-4);
        return DragonForms.containedInLoadedWorld(dragon, bounds)
                && !dragon.level().getBlockCollisions(dragon, bounds).iterator().hasNext()
                && dragon.level().getEntities(dragon, bounds,
                other -> !dragon.isPart(other) && dragon.canCollideWith(other)).isEmpty();
    }

    @SubscribeEvent public static void track(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof EntityDragonBase dragon
                && (isSmall(dragon) || ((Holder) dragon).dragonmaid$miniWorn()))
            DragonNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), MiniatureSizeMessage.of(dragon));
    }
}
