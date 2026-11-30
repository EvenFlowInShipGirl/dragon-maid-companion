package com.example.dragonmaid.compat;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.Event;

/** Internal animation bridge reserved for future adapters; currently not offered or dispatched. */
public final class HumanoidMeleeAnimationEvent extends Event {
    private final EntityDragonBase dragon;
    private final LivingEntity target;
    private final int cooldownTicks;

    public HumanoidMeleeAnimationEvent(EntityDragonBase dragon, LivingEntity target, int cooldownTicks) {
        this.dragon = dragon;
        this.target = target;
        this.cooldownTicks = cooldownTicks;
    }

    public EntityDragonBase getDragon() { return dragon; }
    public LivingEntity getTarget() { return target; }
    public int getCooldownTicks() { return cooldownTicks; }
}
