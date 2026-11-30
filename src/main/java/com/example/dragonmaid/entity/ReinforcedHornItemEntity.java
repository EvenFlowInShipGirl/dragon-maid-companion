package com.example.dragonmaid.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

/** A dropped horn keeps its cargo and floats out of hazards without loading any other chunks. */
public final class ReinforcedHornItemEntity extends ItemEntity {
    private static final String RISING = "DragonMaidHornRising";
    private static final String HOVERING = "DragonMaidHornHovering";
    private boolean rising;
    private boolean hovering;

    public ReinforcedHornItemEntity(EntityType<? extends ItemEntity> type, Level level) {
        super(type, level);
        setUnlimitedLifetime();
        lifespan = Integer.MAX_VALUE;
    }

    /** Forge removes the original after this returns, before queuing the replacement for insertion. */
    public static ReinforcedHornItemEntity fromDrop(Level level, ItemEntity original, ItemStack stack) {
        ReinforcedHornItemEntity replacement = new ReinforcedHornItemEntity(ModEntities.REINFORCED_HORN.get(), level);
        // Besides cargo, preserve pickup delay, thrower/owner, UUID, motion, portal cooldown and mod data.
        replacement.load(original.saveWithoutId(new CompoundTag()));
        replacement.setItem(stack.copy());
        return replacement;
    }

    @Override
    public void tick() {
        if (!level().isClientSide && !getItem().isEmpty()) {
            boolean belowFloor = getY() < level().getMinBuildHeight() + 1.0D;
            boolean inLiquid = isInWater() || isInLava();
            if (belowFloor || inLiquid) {
                rising = true;
                hovering = false;
                setNoGravity(true);
                Vec3 previous = getDeltaMovement();
                // Reverse a fall immediately. This remains an ordinary moving item, not a teleport.
                double upward = belowFloor ? 0.16D : 0.08D;
                setDeltaMovement(previous.x * 0.85D, upward, previous.z * 0.85D);
                hasImpulse = true;
                fallDistance = 0;
            } else if (rising || hovering) {
                rising = false;
                hovering = true;
                setNoGravity(true);
                if (getDeltaMovement().lengthSqr() != 0) {
                    setDeltaMovement(Vec3.ZERO);
                    hasImpulse = true;
                }
                fallDistance = 0;
            }
        }
        super.tick();
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean ignoreExplosion() {
        return true;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    protected void onBelowWorld() {
        // ItemEntity's inherited implementation discards the item without calling hurt().
        // tick() instead raises this same entity, retaining all of its stored dragon data.
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean(RISING, rising);
        tag.putBoolean(HOVERING, hovering);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        rising = tag.getBoolean(RISING);
        hovering = tag.getBoolean(HOVERING);
        setUnlimitedLifetime();
        lifespan = Integer.MAX_VALUE;
        if (rising || hovering) setNoGravity(true);
    }

    @Override
    public int getAge() {
        // The native expiry counter is frozen; keep the normal dropped-item bob and spin moving.
        return tickCount;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
