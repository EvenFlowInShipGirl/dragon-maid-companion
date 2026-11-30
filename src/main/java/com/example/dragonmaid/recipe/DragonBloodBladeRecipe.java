package com.example.dragonmaid.recipe;

import com.example.dragonmaid.item.CompanionBladeItem;
import com.example.dragonmaid.item.DragonBloodBladeItem;
import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraftforge.registries.ForgeRegistries;

/** A shapeless dragon blood upgrade carries the original weapon's data into its upgraded item. */
public final class DragonBloodBladeRecipe extends ShapelessRecipe {
    private DragonBloodBladeRecipe(ShapelessRecipe source) {
        super(source.getId(), source.getGroup(), source.category(), source.getResultItem(RegistryAccess.EMPTY),
                source.getIngredients());
    }

    @Override public ItemStack assemble(CraftingContainer grid, RegistryAccess registries) {
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            ItemStack original = grid.getItem(slot);
            if (!(original.getItem() instanceof CompanionBladeItem) || original.getItem() instanceof DragonBloodBladeItem)
                continue;
            CompoundTag data = original.save(new CompoundTag());
            data.putString("id", ForgeRegistries.ITEMS.getKey(getResultItem(registries).getItem()).toString());
            data.putByte("Count", (byte) 1);
            return ItemStack.of(data);
        }
        return ItemStack.EMPTY;
    }

    @Override public RecipeSerializer<?> getSerializer() { return ModRecipes.DRAGON_BLOOD_BLADE.get(); }

    public static final class Serializer implements RecipeSerializer<DragonBloodBladeRecipe> {
        @Override public DragonBloodBladeRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new DragonBloodBladeRecipe(RecipeSerializer.SHAPELESS_RECIPE.fromJson(id, json));
        }

        @Override public DragonBloodBladeRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new DragonBloodBladeRecipe(RecipeSerializer.SHAPELESS_RECIPE.fromNetwork(id, buffer));
        }

        @Override public void toNetwork(FriendlyByteBuf buffer, DragonBloodBladeRecipe recipe) {
            RecipeSerializer.SHAPELESS_RECIPE.toNetwork(buffer, recipe);
        }
    }
}
