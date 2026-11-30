package com.example.dragonmaid.compat.jade;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.egg.FireEggHatching;
import com.github.alexthe666.iceandfire.entity.DragonType;
import com.github.alexthe666.iceandfire.entity.EntityDragonEgg;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;

/** Discovered only by Jade when present. No server-data request, persisted sex, or custom packet. */
@WailaPlugin
public final class FireEggJadePlugin implements IWailaPlugin {
    @Override public void registerClient(IWailaClientRegistration registration) {
        registration.registerEntityComponent(Provider.INSTANCE, EntityDragonEgg.class);
    }

    public enum Provider implements IEntityComponentProvider {
        INSTANCE;
        private static final ResourceLocation ID = new ResourceLocation(DragonMaid.MODID, "fire_egg_gender");
        @Override public ResourceLocation getUid() { return ID; }
        @Override public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
            if (!(accessor.getEntity() instanceof EntityDragonEgg egg) || egg.getEggType().dragonType != DragonType.FIRE) return;
            String key = switch (FireEggHatching.expected(egg)) {
                case MALE -> "jade.dragonmaid.fire_egg.male";
                case FEMALE -> "jade.dragonmaid.fire_egg.female";
                case RANDOM -> "jade.dragonmaid.fire_egg.random";
            };
            tooltip.add(Component.translatable("jade.dragonmaid.fire_egg.expected", Component.translatable(key)));
        }
    }
}
