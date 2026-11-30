package com.example.dragonmaid.accessory;

import com.example.dragonmaid.DragonMaid;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import net.minecraft.world.effect.MobEffects;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Poison protection applies only while the dragon's eligible accessory effect is active. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class DragonPoisonImmunity {
    private DragonPoisonImmunity() {}

    @SubscribeEvent
    public static void onApplicable(MobEffectEvent.Applicable event) {
        if (event.getEffectInstance().getEffect() == MobEffects.POISON
                && event.getEntity() instanceof EntityFireDragon dragon
                && DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.FIRE_FANG)) {
            event.setResult(Event.Result.DENY);
        }
    }
}
