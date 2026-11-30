package com.example.dragonmaid.entity;

import com.example.dragonmaid.combat.BuckthornLure;
import com.example.dragonmaid.item.BuckthornDragonMealItem;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class BuckthornBait extends PathfinderMob {
    public static final int RANGE = 64;
    private static final int PULSE_INTERVAL = 20;

    private UUID placer;
    private UUID eater;
    private boolean creative;

    public BuckthornBait(EntityType<? extends BuckthornBait> type, Level level) {
        super(type, level);
        setNoAi(true);
        setNoGravity(true);
    }

    public void place(BlockPos pos, Player player) {
        moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, player.getYRot(), 0);
        placer = player.getUUID();
        creative = player.getAbilities().instabuild;
    }

    @Override
    public void tick() {
        setDeltaMovement(Vec3.ZERO);
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        BlockPos support = blockPosition().below();
        if (!level.getBlockState(support).isFaceSturdy(level, support, Direction.UP)) {
            recover();
        } else if (tickCount % PULSE_INTERVAL == 1) {
            pulse(level);
        }
    }

    private void pulse(ServerLevel level) {
        if (!level.isPositionEntityTicking(blockPosition())) return;
        for (EntityDragonBase dragon : level.getEntitiesOfClass(EntityDragonBase.class,
                getBoundingBox().inflate(RANGE), d -> d.distanceToSqr(this) <= RANGE * RANGE
                        && level.isPositionEntityTicking(d.blockPosition()))) {
            BuckthornLure.offer(dragon, this);
        }
    }

    public boolean claim(EntityDragonBase dragon) {
        if (!isAlive() || eater != null) return false;
        eater = dragon.getUUID();
        return true;
    }

    public void release(EntityDragonBase dragon) {
        if (dragon.getUUID().equals(eater)) eater = null;
    }

    public boolean eat(EntityDragonBase dragon) {
        if (!(level() instanceof ServerLevel level) || !isAlive() || !dragon.getUUID().equals(eater)) return false;
        discard();
        BuckthornLure.releaseFollowers(this);
        level.playSound(null, blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.HOSTILE, 1.15F, .85F);
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(ModItems.BUCKTHORN_DRAGON_MEAL.get())),
                getX(), getY() + .2, getZ(), 24, .35, .22, .35, .15);
        if (dragon.getDragonStage() < 5) {
            BuckthornDragonMealItem.grow(dragon, placer == null ? null : level.getPlayerByUUID(placer));
            dragon.setHunger(Math.min(100, dragon.getHunger() + 20));
            dragon.heal(dragon.getMaxHealth() * .75F);
        }
        return true;
    }

    private void recover() {
        if (!creative) spawnAtLocation(ModItems.BUCKTHORN_DRAGON_MEAL.get());
        discard();
        BuckthornLure.releaseFollowers(this);
    }

    @Override public boolean hurt(DamageSource source, float amount) { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public void push(Entity entity) {}
    @Override public boolean startRiding(Entity entity, boolean force) { return false; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (placer != null) tag.putUUID("Placer", placer);
        tag.putBoolean("CreativePlacement", creative);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        placer = tag.hasUUID("Placer") ? tag.getUUID("Placer") : null;
        creative = tag.getBoolean("CreativePlacement");
    }
}
