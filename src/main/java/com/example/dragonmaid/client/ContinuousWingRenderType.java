package com.example.dragonmaid.client;

import com.example.dragonmaid.mixin.client.WingRenderTypeAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;
import net.minecraft.client.renderer.RenderType;

/** Retain the selected shader/material/overlay; cull the reverse side so its distinct UV cannot overwrite it. */
final class ContinuousWingRenderType extends RenderType {
    private static final Map<RenderType,RenderType> CACHE=new LinkedHashMap<>(16,.75F,true);
    final RenderType original;
    private ContinuousWingRenderType(RenderType original) {
        super("dragonmaid_continuous_wing",original.format(),original.mode(),original.bufferSize(),original.affectsCrumbling(),
                ((WingRenderTypeAccessor)original).dragonmaid$wingSortOnUpload(),
                ()->{original.setupRenderState();RenderSystem.enableCull();},original::clearRenderState);
        this.original=original;
    }
    static RenderType of(RenderType type) {
        if(type instanceof ContinuousWingRenderType)return type;
        var found=CACHE.get(type);if(found!=null)return found;
        found=new ContinuousWingRenderType(type);CACHE.put(type,found);
        if(CACHE.size()>96){var oldest=CACHE.keySet().iterator();oldest.next();oldest.remove();}return found;
    }
    static void clear(){CACHE.clear();}
    @Override public Optional<RenderType> outline(){return original.outline().map(ContinuousWingRenderType::of);}
    @Override public boolean isOutline(){return original.isOutline();}
}
