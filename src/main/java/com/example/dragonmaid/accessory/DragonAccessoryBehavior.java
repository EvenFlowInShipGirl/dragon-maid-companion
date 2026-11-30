package com.example.dragonmaid.accessory;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.Set;

/** Effects are queried on demand, without adding a per-tick inventory scan. */
public interface DragonAccessoryBehavior {
    ResourceLocation OWNER_PROTECTION = new ResourceLocation("dragonmaid", "owner_protection");
    ResourceLocation ARMOR = new ResourceLocation("dragonmaid", "armor");
    ResourceLocation REGENERATION = new ResourceLocation("dragonmaid", "regeneration");
    ResourceLocation BREATH_TIMING = new ResourceLocation("dragonmaid", "breath_timing");
    ResourceLocation BREATH_DAMAGE = new ResourceLocation("dragonmaid", "breath_damage");
    ResourceLocation STORAGE = new ResourceLocation("dragonmaid", "storage");
    ResourceLocation ROAR_MAJESTY = new ResourceLocation("dragonmaid", "roar_majesty");
    ResourceLocation THORNS = new ResourceLocation("dragonmaid", "thorns");
    ResourceLocation FIRE_FANG = new ResourceLocation("dragonmaid", "fire_fang");
    ResourceLocation ICE_TAIL = new ResourceLocation("dragonmaid", "ice_tail");
    ResourceLocation MELEE_DAMAGE = new ResourceLocation("dragonmaid", "melee_damage");
    ResourceLocation WILD_RHYTHM = new ResourceLocation("dragonmaid", "wild_rhythm");
    ResourceLocation CLAW_SWEEP = new ResourceLocation("dragonmaid", "claw_sweep");
    ResourceLocation MINIATURE = new ResourceLocation("dragonmaid", "miniature");
    ResourceLocation WING_GUARD = new ResourceLocation("dragonmaid", "wing_guard");

    default boolean canEquip(ItemStack stack, EntityDragonBase dragon) { return true; }

    default boolean preventsOwnerDamage(ItemStack stack, EntityDragonBase dragon) { return false; }

    /** Re-evaluated when equipment, unlocked slots or growth stage changes. */
    default double armorBonus(ItemStack stack, EntityDragonBase dragon) { return 0; }

    default double armorToughnessBonus(ItemStack stack, EntityDragonBase dragon) { return 0; }

    default boolean regeneratesHealth(ItemStack stack, EntityDragonBase dragon) { return false; }

    default boolean enhancesBreath(ItemStack stack, EntityDragonBase dragon) { return false; }

    default double breathDamageBonus(ItemStack stack, EntityDragonBase dragon) { return 0; }

    default int storageSlots(ItemStack stack, EntityDragonBase dragon) { return 0; }

    /** Shared non-armor effect keys also let future adapters declare mutually exclusive benefits. */
    default Set<ResourceLocation> exclusiveEffects(ItemStack stack, EntityDragonBase dragon) {
        Set<ResourceLocation> effects = new HashSet<>();
        if (preventsOwnerDamage(stack, dragon)) effects.add(OWNER_PROTECTION);
        if (regeneratesHealth(stack, dragon)) effects.add(REGENERATION);
        if (enhancesBreath(stack, dragon)) effects.add(BREATH_TIMING);
        double damage = breathDamageBonus(stack, dragon);
        if (Double.isFinite(damage) && damage > 0) effects.add(BREATH_DAMAGE);
        if (storageSlots(stack, dragon) > 0) effects.add(STORAGE);
        return effects;
    }

    /** Effects actually granted; an incompatibility key alone need not grant that effect. */
    default Set<ResourceLocation> activeEffects(ItemStack stack, EntityDragonBase dragon) {
        return exclusiveEffects(stack, dragon);
    }
}
