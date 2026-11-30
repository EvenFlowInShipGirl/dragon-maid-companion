package com.example.dragonmaid.compat.jade;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.egg.IceEggHatching;
import com.github.alexthe666.iceandfire.block.BlockEggInIce;
import com.github.alexthe666.iceandfire.entity.tile.TileEntityEggInIce;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;

/** Frozen eggs are block entities; Jade reads their current support locally. */
@WailaPlugin
public final class IceEggJadePlugin implements IWailaPlugin {
    @Override public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(Provider.INSTANCE, BlockEggInIce.class);
    }

    public enum Provider implements IBlockComponentProvider {
        INSTANCE;
        private static final ResourceLocation ID = new ResourceLocation(DragonMaid.MODID, "ice_egg_gender");
        @Override public ResourceLocation getUid() { return ID; }
        @Override public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(accessor.getBlockEntity() instanceof TileEntityEggInIce)) return;
            String key = switch (IceEggHatching.expected(accessor.getLevel(), accessor.getPosition())) {
                case MALE -> "jade.dragonmaid.ice_egg.male";
                case FEMALE -> "jade.dragonmaid.ice_egg.female";
                case RANDOM -> "jade.dragonmaid.ice_egg.random";
            };
            tooltip.add(Component.translatable("jade.dragonmaid.ice_egg.expected", Component.translatable(key)));
        }
    }
}
