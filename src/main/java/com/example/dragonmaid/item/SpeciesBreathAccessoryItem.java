package com.example.dragonmaid.item;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** Dragon accessories styled as drinks remain equipment, rather than consumable food. */
public final class SpeciesBreathAccessoryItem extends DragonAccessoryItem {
    public enum Species { FIRE, ICE, LIGHTNING }

    private final Species species;
    private final String id;

    public SpeciesBreathAccessoryItem(Species species, String id) {
        this.species = species;
        this.id = id;
    }

    @Override public boolean canEquip(ItemStack stack, EntityDragonBase dragon) {
        return switch (species) {
            case FIRE -> dragon instanceof EntityFireDragon;
            case ICE -> dragon instanceof EntityIceDragon;
            case LIGHTNING -> dragon instanceof EntityLightningDragon;
        };
    }

    @Override public double breathDamageBonus(ItemStack stack, EntityDragonBase dragon) {
        return canEquip(stack, dragon) ? speciesDamageBonus(dragon) : 0;
    }

    static double speciesDamageBonus(EntityDragonBase dragon) {
        if (dragon instanceof EntityLightningDragon) return 0.30;
        if (dragon instanceof EntityFireDragon || dragon instanceof EntityIceDragon) return 0.50;
        return 0;
    }

    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.dragonmaid." + id + ".damage").withStyle(ChatFormatting.GRAY));
    }
}
