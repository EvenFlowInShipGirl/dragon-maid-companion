package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonCharge;
import net.minecraft.nbt.Tag;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class NativeBreathAccessories {
    private static final String CHARGE_MULTIPLIER = "DragonMaidNativeChargeBreathMultiplier";
    private record Blast(EntityDragonBase dragon, float multiplier) {}
    private static final ThreadLocal<Blast> ACTIVE_BLAST = new ThreadLocal<>();

    private NativeBreathAccessories() {}

    @SubscribeEvent
    public static void snapshotCharge(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || event.loadedFromDisk()
                || !(event.getEntity() instanceof EntityDragonCharge charge)
                || charge instanceof MiniatureLightningCharge || SafeDragonCharges.isSafe(charge)
                || !(charge.getOwner() instanceof EntityDragonBase dragon) || !dragon.isTame()) return;
        charge.getPersistentData().putFloat(CHARGE_MULTIPLIER, DragonAccessories.breathDamageMultiplier(dragon));
    }

    public static float chargeMultiplier(EntityDragonCharge charge) {
        var data = charge.getPersistentData();
        if (data.contains(CHARGE_MULTIPLIER, Tag.TAG_FLOAT)) return data.getFloat(CHARGE_MULTIPLIER);
        return charge.getOwner() instanceof EntityDragonBase dragon ? DragonAccessories.breathDamageMultiplier(dragon) : 1F;
    }

    /** IAF's blast damage source points to the dragon, so pass the shot's bonus to the area hit. */
    public static void withBlast(EntityDragonCharge charge, EntityDragonBase dragon, Runnable impact) {
        Blast previous = ACTIVE_BLAST.get();
        ACTIVE_BLAST.set(new Blast(dragon, chargeMultiplier(charge)));
        try {
            impact.run();
        } finally {
            if (previous == null) ACTIVE_BLAST.remove();
            else ACTIVE_BLAST.set(previous);
        }
    }

    public static float blastMultiplier(EntityDragonBase dragon) {
        Blast blast = ACTIVE_BLAST.get();
        return blast != null && blast.dragon() == dragon
                ? blast.multiplier() : DragonAccessories.breathDamageMultiplier(dragon);
    }
}
