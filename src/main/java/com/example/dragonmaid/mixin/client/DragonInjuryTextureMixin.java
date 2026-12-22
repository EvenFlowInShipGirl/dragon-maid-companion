package com.example.dragonmaid.mixin.client;

import com.example.dragonmaid.data.HumanoidLife;
import com.github.alexthe666.iceandfire.client.render.entity.RenderDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.enums.EnumDragonTextures;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(RenderDragonBase.class)
public abstract class DragonInjuryTextureMixin {
    @Unique
    private static boolean dragonmaid$injuredHatchling(EntityDragonBase dragon) {
        // The native skeletal threshold (days / 5 / 2) is zero for the first ten days.
        return dragon.getDeathStage() == 0 && dragon.getDragonStage() == 1 && HumanoidLife.isInjured(dragon);
    }

    // Both the layered texture cache key and the male overlay use this flag.
    @Redirect(method = "getTextureLocation(Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;)Lnet/minecraft/resources/ResourceLocation;",
            remap = false, at = @At(value = "INVOKE", target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;isSkeletal()Z"))
    private boolean dragonmaid$renderSkeleton(EntityDragonBase dragon) {
        return dragon.isSkeletal() && !dragonmaid$injuredHatchling(dragon);
    }

    // Ice and Fire repeats the threshold calculation directly when selecting the base skin.
    @Redirect(method = "getTextureLocation(Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;)Lnet/minecraft/resources/ResourceLocation;",
            remap = false, at = @At(value = "INVOKE", target = "Lcom/github/alexthe666/iceandfire/enums/EnumDragonTextures;getTextureFromDragon(Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;)Lnet/minecraft/resources/ResourceLocation;"))
    private ResourceLocation dragonmaid$injurySkin(EntityDragonBase dragon) {
        if (!dragon.isSkeletal() || !dragonmaid$injuredHatchling(dragon)) {
            return EnumDragonTextures.getTextureFromDragon(dragon);
        }
        EnumDragonTextures skin = EnumDragonTextures.getDragonEnum(dragon);
        if (dragon instanceof EntityIceDragon) return skin.ICESTAGE1SLEEPINGTEXTURE;
        if (dragon instanceof EntityLightningDragon) return skin.LIGHTNINGSTAGE1SLEEPINGTEXTURE;
        return skin.FIRESTAGE1SLEEPINGTEXTURE;
    }
}
