package com.example.dragonmaid.recipe;

import com.example.dragonmaid.item.ModItems;
import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;

public final class LivingMemorySealRecipe extends ShapedRecipe {
    private LivingMemorySealRecipe(ShapedRecipe source) {
        super(source.getId(), source.getGroup(), source.category(), source.getWidth(), source.getHeight(),
                source.getIngredients(), source.getResultItem(RegistryAccess.EMPTY).copy(), source.showNotification());
    }

    @Override
    public ItemStack assemble(CraftingContainer grid, RegistryAccess registries) {
        if (grid.getWidth() < 3 || grid.getHeight() < 3) return ItemStack.EMPTY;
        ItemStack seal = grid.getItem(grid.getWidth() + 1);
        if (!seal.is(ModItems.ANCESTRAL_BONE_SEAL.get())) return ItemStack.EMPTY;
        ItemStack output = super.assemble(grid, registries);
        if (seal.hasTag()) output.setTag(seal.getTag().copy());
        return output;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.LIVING_MEMORY_SEAL.get();
    }

    public static final class Serializer implements RecipeSerializer<LivingMemorySealRecipe> {
        @Override
        public LivingMemorySealRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new LivingMemorySealRecipe(RecipeSerializer.SHAPED_RECIPE.fromJson(id, json));
        }

        @Override
        public LivingMemorySealRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new LivingMemorySealRecipe(RecipeSerializer.SHAPED_RECIPE.fromNetwork(id, buffer));
        }

        @Override
        public void toNetwork(FriendlyByteBuf buffer, LivingMemorySealRecipe recipe) {
            RecipeSerializer.SHAPED_RECIPE.toNetwork(buffer, recipe);
        }
    }
}
