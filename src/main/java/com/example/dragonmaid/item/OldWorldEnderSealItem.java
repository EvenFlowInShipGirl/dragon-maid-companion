package com.example.dragonmaid.item;

import com.example.dragonmaid.accessory.BoneSealBonuses;
import com.example.dragonmaid.accessory.BoneSealBonuses.Stat;
import com.example.dragonmaid.combat.OldWorldEnderCombat;
import com.example.dragonmaid.compat.OldWorldEnderCompat;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.math.BigDecimal;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public final class OldWorldEnderSealItem extends AncestralBoneSealItem {
    private static final String TOOLTIP = "tooltip.dragonmaid.old_world_ender_seal.";

    public OldWorldEnderSealItem() {
        super(new Properties().rarity(Rarity.EPIC));
    }

    @Override
    public boolean canEquip(ItemStack stack, EntityDragonBase dragon) {
        return dragon.isTame() && OldWorldEnderCompat.available();
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(TOOLTIP + "curse").withStyle(ChatFormatting.GRAY));
        if (!LivingMemorySealItem.appendImprints(stack, tooltip)) return;
        BoneSealBonuses bonuses = BoneSealBonuses.read(stack);
        if (bonuses == BoneSealBonuses.EMPTY) {
            tooltip.add(Component.translatable("tooltip.dragonmaid.ancestral_bone_seal.empty").withStyle(ChatFormatting.GRAY));
            return;
        }
        tooltip.add(Component.translatable(TOOLTIP + "player_bonuses").withStyle(ChatFormatting.GRAY));
        damageLine(tooltip, "attack", OldWorldEnderCombat.rangedDamagePercent(bonuses));
        damageLine(tooltip, "melee", bonuses.percent(Stat.MELEE));
        damageLine(tooltip, "against_fire", OldWorldEnderCombat.dragonMatchupPercent(bonuses, Stat.AGAINST_FIRE));
        damageLine(tooltip, "against_ice", OldWorldEnderCombat.dragonMatchupPercent(bonuses, Stat.AGAINST_ICE));
        damageLine(tooltip, "attack_speed", bonuses.percent(Stat.BREATH_RECOVERY));
        damageLine(tooltip, "damage_reduction", bonuses.percent(Stat.DAMAGE_REDUCTION));
        damageLine(tooltip, "fire_resistance", OldWorldEnderCombat.dragonMatchupPercent(bonuses, Stat.FIRE_RESISTANCE));
        damageLine(tooltip, "ice_resistance", OldWorldEnderCombat.dragonMatchupPercent(bonuses, Stat.ICE_RESISTANCE));
        damageLine(tooltip, "lightning_resistance", OldWorldEnderCombat.dragonMatchupPercent(bonuses, Stat.LIGHTNING_RESISTANCE));
    }

    private static void damageLine(List<Component> tooltip, String key, double percent) {
        if (percent > 0) tooltip.add(Component.translatable(TOOLTIP + key,
                BigDecimal.valueOf(percent).stripTrailingZeros().toPlainString()).withStyle(ChatFormatting.AQUA));
    }
}
