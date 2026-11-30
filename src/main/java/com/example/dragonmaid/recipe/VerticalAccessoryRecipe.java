package com.example.dragonmaid.recipe;

import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;

/** Three adjacent ingredients in one column, with a native canonical arrangement for the recipe book. */
public final class VerticalAccessoryRecipe extends ShapedRecipe {
    private VerticalAccessoryRecipe(ShapedRecipe recipe) {
        super(recipe.getId(), recipe.getGroup(), recipe.category(), recipe.getWidth(), recipe.getHeight(),
                recipe.getIngredients(), recipe.getResultItem(RegistryAccess.EMPTY).copy(), recipe.showNotification());
        if (recipe.getWidth() != 1 || recipe.getHeight() != 3
                || recipe.getIngredients().stream().anyMatch(ingredient -> ingredient.isEmpty())) {
            throw new JsonSyntaxException("A vertical accessory recipe requires three nonempty rows in one column");
        }
    }

    @Override
    public boolean matches(CraftingContainer grid, Level level) {
        if (!canCraftInDimensions(grid.getWidth(), grid.getHeight())) return false;
        int first = -1, count = 0;
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            if (grid.getItem(slot).isEmpty()) continue;
            if (first < 0) first = slot;
            if (slot != first + count * grid.getWidth() || ++count > 3) return false;
        }
        return count == 3 && matchesIngredients(grid, first, 0, 0);
    }

    private boolean matchesIngredients(CraftingContainer grid, int first, int row, int used) {
        if (row == 3) return true;
        var stack = grid.getItem(first + row * grid.getWidth());
        for (int ingredient = 0; ingredient < 3; ingredient++) {
            int bit = 1 << ingredient;
            if ((used & bit) == 0 && getIngredients().get(ingredient).test(stack)
                    && matchesIngredients(grid, first, row + 1, used | bit)) return true;
        }
        return false;
    }

    @Override
    public RecipeSerializer<?> getSerializer() { return ModRecipes.VERTICAL_ACCESSORY.get(); }

    public static final class Serializer implements RecipeSerializer<VerticalAccessoryRecipe> {
        @Override
        public VerticalAccessoryRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new VerticalAccessoryRecipe(RecipeSerializer.SHAPED_RECIPE.fromJson(id, json));
        }

        @Override
        public VerticalAccessoryRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new VerticalAccessoryRecipe(RecipeSerializer.SHAPED_RECIPE.fromNetwork(id, buffer));
        }

        @Override
        public void toNetwork(FriendlyByteBuf buffer, VerticalAccessoryRecipe recipe) {
            RecipeSerializer.SHAPED_RECIPE.toNetwork(buffer, recipe);
        }
    }
}
