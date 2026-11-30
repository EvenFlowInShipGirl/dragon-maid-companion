package com.example.dragonmaid.item;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.item.ItemDragonArmor;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;

/** Dragon attire uses Ice and Fire's silver armor type and slot rules. */
public class ServiceDragonArmorItem extends ItemDragonArmor {
    public enum Style { SERVICE, KIMONO, XIA, VIKING, FROSTSILVER }
    public static final int UNDYED_COLOR = 0xFFFFFF;

    private final Style style;

    public static final class Dyeable extends ServiceDragonArmorItem implements DyeableLeatherItem {
        public Dyeable(int dragonSlot) {
            super(Style.SERVICE, dragonSlot);
        }

        @Override public int getColor(ItemStack stack) {
            return hasCustomColor(stack) ? DyeableLeatherItem.super.getColor(stack) : UNDYED_COLOR;
        }
    }

    public static int dyeColor(ItemStack stack) {
        return stack.getItem() instanceof Dyeable armor ? armor.getColor(stack) & 0xFFFFFF : UNDYED_COLOR;
    }

    public ServiceDragonArmorItem(Style style, int dragonSlot) {
        super(DragonArmorType.SILVER, requireSlot(dragonSlot));
        this.style = style;
    }

    private static int requireSlot(int slot) {
        if (slot < 0 || slot > 3) {
            throw new IllegalArgumentException("Dragon armor slot must be between 0 and 3: " + slot);
        }
        return slot;
    }

    @Override public String getDescriptionId() {
        // Use Item's registry-derived key instead of IAF's hard-coded item.iceandfire prefix.
        return getOrCreateDescriptionId();
    }

    public static Style styleOf(ItemStack stack) {
        return stack.getItem() instanceof ServiceDragonArmorItem armor ? armor.style : null;
    }

    /** Selects the style when rendering a dragon form with species-specific artwork. */
    public static Style styleOf(ItemStack stack, EntityDragonBase dragon) {
        Style style = styleOf(stack);
        if (style == null) return null;
        return switch (style) {
            case VIKING -> dragon instanceof EntityFireDragon ? style : null;
            case FROSTSILVER -> dragon instanceof EntityIceDragon ? style : null;
            default -> style;
        };
    }

    public static boolean isSpecialtyArmor(ItemStack stack) {
        return stack.getItem() instanceof ServiceDragonArmorItem armor && armor.style != Style.SERVICE;
    }
}
