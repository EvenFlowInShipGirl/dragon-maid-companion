package com.example.dragonmaid.data;

import com.example.dragonmaid.DragonMaid;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/** Injury/harvest states. Clearing an injury resumes seated rest; healing items are not defined here. */
public final class HumanoidLife {
    public static final TagKey<Item> EXECUTION_TOOLS = TagKey.create(Registries.ITEM,
            new ResourceLocation(DragonMaid.MODID, "mercy_killing_tools"));

    /** Stable animation integration points; missing authored clips use the procedural fallen pose. */
    public enum Phase {
        ACTIVE(null),
        INJURY_ENTER("animation.dragon_female.injury_enter"),
        INJURY_BREATH("animation.dragon_female.injury_breath"),
        DEAD("animation.dragon_female.dead");

        public final String animationId;
        Phase(String animationId) { this.animationId = animationId; }
    }

    private HumanoidLife() {}

    public static boolean isInjured(EntityDragonBase dragon) {
        return DragonForms.state(dragon).dragonmaid$isLifeTracked() && dragon.isModelDead()
                && !DragonForms.state(dragon).dragonmaid$isExecuted();
    }

    public static Phase phase(EntityDragonBase dragon) {
        if (!dragon.isModelDead()) return Phase.ACTIVE;
        if (!DragonForms.state(dragon).dragonmaid$isLifeTracked()) return Phase.DEAD;
        if (DragonForms.state(dragon).dragonmaid$isExecuted()) return Phase.DEAD;
        return dragon.modelDeadProgress < 20 ? Phase.INJURY_ENTER : Phase.INJURY_BREATH;
    }
}
