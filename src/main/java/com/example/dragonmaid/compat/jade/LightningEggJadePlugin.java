package com.example.dragonmaid.compat.jade;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.egg.LightningEggHatching;
import com.github.alexthe666.iceandfire.entity.DragonType;
import com.github.alexthe666.iceandfire.entity.EntityDragonEgg;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public final class LightningEggJadePlugin implements IWailaPlugin {
    @Override public void registerClient(IWailaClientRegistration registration) {
        registration.registerEntityComponent(Provider.INSTANCE,EntityDragonEgg.class);
    }

    public enum Provider implements IEntityComponentProvider {
        INSTANCE;
        private static final ResourceLocation ID=new ResourceLocation(DragonMaid.MODID,"lightning_egg_gender");
        @Override public ResourceLocation getUid() {return ID;}
        @Override public void appendTooltip(ITooltip tooltip,EntityAccessor accessor,IPluginConfig config) {
            if (!(accessor.getEntity() instanceof EntityDragonEgg egg)||egg.getEggType().dragonType!=DragonType.LIGHTNING) return;
            int signal=LightningEggHatching.signal(egg.level(),egg.blockPosition());
            String key=signal==0?"jade.dragonmaid.lightning_egg.random":signal<8?
                    "jade.dragonmaid.lightning_egg.male":"jade.dragonmaid.lightning_egg.female";
            tooltip.add(Component.translatable("jade.dragonmaid.lightning_egg.expected",Component.translatable(key)));
        }
    }
}
