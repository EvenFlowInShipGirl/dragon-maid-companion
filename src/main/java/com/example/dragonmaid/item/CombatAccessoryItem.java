package com.example.dragonmaid.item;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Combat abilities and their incompatibility keys remain distinct. */
public final class CombatAccessoryItem extends DragonAccessoryItem {
    public enum Kind {
        MAJESTY("majesty_eye_pendant"), THORNFEATHER("thornfeather_charm"),
        VENOMFANG("venomfang_pendant"), FROSTY_TAIL("frosty_tail_fin"),
        WILD("wild_pendant"), RENDING("rending_claw"), MINI("miniaturization_charm"),
        GUARDIAN_THORNFEATHER("guardian_thornfeather_emblem"), HUNTER_KING("hunter_king_pendant"),
        WING_GUARD("wing_guard_legend");
        private final String id;
        Kind(String id) { this.id = id; }
    }

    private final Kind kind;
    public CombatAccessoryItem(Kind kind) { this.kind = kind; }

    @Override public boolean canEquip(ItemStack stack, EntityDragonBase dragon) {
        return switch (kind) {
            case VENOMFANG -> dragon instanceof EntityFireDragon;
            case FROSTY_TAIL -> dragon instanceof EntityIceDragon;
            case WING_GUARD -> dragon instanceof EntityLightningDragon;
            default -> true;
        };
    }

    @Override public double armorBonus(ItemStack stack, EntityDragonBase dragon) {
        return kind == Kind.GUARDIAN_THORNFEATHER ? SustainingAccessoryItem.wardingArmorBonus(dragon) : 0;
    }

    @Override public double armorToughnessBonus(ItemStack stack, EntityDragonBase dragon) {
        return kind == Kind.GUARDIAN_THORNFEATHER ? SustainingAccessoryItem.wardingToughnessBonus(dragon) : 0;
    }

    @Override public Set<ResourceLocation> activeEffects(ItemStack stack, EntityDragonBase dragon) {
        if (!canEquip(stack, dragon)) return Set.of();
        return switch (kind) {
            case MAJESTY -> Set.of(ROAR_MAJESTY);
            case THORNFEATHER -> Set.of(THORNS);
            case VENOMFANG -> Set.of(FIRE_FANG);
            case FROSTY_TAIL -> Set.of(ICE_TAIL);
            case MINI -> Set.of(MINIATURE);
            case WILD -> Set.of(MELEE_DAMAGE, WILD_RHYTHM);
            case RENDING -> Set.of(MELEE_DAMAGE, CLAW_SWEEP);
            case GUARDIAN_THORNFEATHER -> Set.of(ARMOR, THORNS);
            case HUNTER_KING -> Set.of(MELEE_DAMAGE, WILD_RHYTHM, CLAW_SWEEP);
            case WING_GUARD -> Set.of(WING_GUARD);
        };
    }

    @Override public Set<ResourceLocation> exclusiveEffects(ItemStack stack, EntityDragonBase dragon) {
        Set<ResourceLocation> keys = new HashSet<>(activeEffects(stack, dragon));
        // Life steal conflicts with natural healing but does not grant natural regeneration.
        if (kind == Kind.VENOMFANG) keys.add(REGENERATION);
        return keys;
    }

    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        String key = "tooltip.dragonmaid." + kind.id;
        tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(key + ".2").withStyle(ChatFormatting.GRAY));
        if (kind == Kind.GUARDIAN_THORNFEATHER || kind == Kind.WILD || kind == Kind.HUNTER_KING || kind == Kind.WING_GUARD)
            tooltip.add(Component.translatable(key + ".3").withStyle(ChatFormatting.GRAY));
    }
}
