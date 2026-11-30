package com.example.dragonmaid.brewing;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.item.ModItems;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.common.brewing.BrewingRecipe;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/** Keep the vanilla brewing stand and JEI recipe display, with a precise mundane-bottle input. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class RemedyBrewing extends BrewingRecipe {
    private RemedyBrewing() {
        super(Ingredient.of(mundaneBottle()), Ingredient.of(IafItemRegistry.GORGON_HEAD.get()),
                new ItemStack(ModItems.PETRIFICATION_REMEDY.get()));
    }

    @SubscribeEvent
    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> BrewingRecipeRegistry.addRecipe(new RemedyBrewing()));
    }

    public static ItemStack mundaneBottle() {
        return PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.MUNDANE);
    }

    @Override public boolean isInput(ItemStack stack) {
        // Ingredient matching alone ignores potion NBT. Do not turn water, effects or splash bottles into a remedy.
        return stack.is(Items.POTION) && PotionUtils.getPotion(stack) == Potions.MUNDANE
                && PotionUtils.getCustomEffects(stack).isEmpty();
    }
}
