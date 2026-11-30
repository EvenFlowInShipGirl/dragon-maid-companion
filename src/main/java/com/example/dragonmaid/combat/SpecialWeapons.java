package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.DragonAccessories;
import com.example.dragonmaid.accessory.DragonAccessoryBehavior;
import com.example.dragonmaid.accessory.DragonHands;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class SpecialWeapons {
    public static final float FIRE_AXE_ARMOR_IGNORED = 0.40F;
    private static final double LONGSWORD_REACH = 1.0;
    private static final UUID LONGSWORD_REACH_ID = UUID.fromString("16800d2a-f0cc-416f-bcda-0e9add020044");
    public static final TagKey<Item> TRIDENTS = tag("tridents");
    public static final TagKey<Item> LONGSWORDS = tag("longswords");
    public static final TagKey<Item> KATANAS = tag("katanas");

    private SpecialWeapons() {}

    public static boolean trained(EntityDragonBase dragon) {
        return dragon.isTame() && DragonForms.isHumanoid(dragon)
                && DragonHands.unlocked(DragonForms.state(dragon).dragonmaid$getKnowledgeLevel());
    }

    public static boolean isAxe(ItemStack stack) {
        return stack.getItem() instanceof AxeItem || stack.is(ItemTags.AXES);
    }

    public static boolean isTrident(ItemStack stack) {
        return stack.getItem() instanceof TridentItem || stack.is(TRIDENTS);
    }

    static boolean isIceTrident(EntityDragonBase dragon, ItemStack stack) {
        return dragon instanceof EntityIceDragon && isTrident(stack);
    }

    public static boolean isLongsword(ItemStack stack) {
        return ownWeapon(stack, LONGSWORDS);
    }

    public static boolean isKatana(ItemStack stack) {
        return ownWeapon(stack, KATANAS);
    }

    /** The equipment list is the input set. This skill has its own exclusions. */
    public static boolean eligibleForFirstThrust(ItemStack stack) {
        return DragonHands.accepts(DragonHands.MAIN, stack) && !isAxe(stack)
                && !isTrident(stack) && !isLongsword(stack) && !isKatana(stack);
    }

    static boolean wingGuard(EntityDragonBase dragon) {
        return dragon instanceof EntityLightningDragon && dragon.isTame()
                && DragonAccessories.hasEffect(dragon, DragonAccessoryBehavior.WING_GUARD);
    }

    public static boolean fireAxe(EntityDragonBase dragon, ItemStack stack) {
        return dragon instanceof EntityFireDragon && trained(dragon) && isAxe(stack);
    }

    static double fireAxeDamageMultiplier(float maxHealth) {
        if (maxHealth < 40F) return 1.0;
        double progress = (Math.min(maxHealth, 400F) - 40.0) / 360.0;
        return 1.10 + 0.30 * progress;
    }

    public static boolean throwableIceTrident(EntityDragonBase dragon, ItemStack stack) {
        return isIceTrident(dragon, stack) && trained(dragon)
                && EnchantmentHelper.getRiptide(stack) == 0;
    }

    public static boolean riptideIceTrident(EntityDragonBase dragon, ItemStack stack) {
        return isIceTrident(dragon, stack) && trained(dragon)
                && EnchantmentHelper.getRiptide(stack) > 0;
    }

    public static double longswordExtraReach(EntityDragonBase dragon) {
        return dragon instanceof EntityLightningDragon && trained(dragon)
                && isLongsword(DragonHands.availableMainHand(dragon)) ? LONGSWORD_REACH : 0.0;
    }

    /** The existing AI supplies whether its offhand shield is usable for this guard decision. */
    public static boolean canFallbackToLongsword(EntityDragonBase dragon, boolean shieldAvailable) {
        return !shieldAvailable && longswordExtraReach(dragon) > 0;
    }

    @SubscribeEvent public static void playerReach(ItemAttributeModifierEvent event) {
        if (event.getSlotType() == EquipmentSlot.MAINHAND && isLongsword(event.getItemStack())) {
            event.addModifier(ForgeMod.ENTITY_REACH.get(), new AttributeModifier(LONGSWORD_REACH_ID,
                    "Longsword reach", LONGSWORD_REACH, AttributeModifier.Operation.ADDITION));
        }
    }

    private static boolean ownWeapon(ItemStack stack, TagKey<Item> kind) {
        if (!stack.is(kind)) return false;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && DragonMaid.MODID.equals(id.getNamespace());
    }

    private static TagKey<Item> tag(String name) {
        return ItemTags.create(new ResourceLocation(DragonMaid.MODID, name));
    }
}
