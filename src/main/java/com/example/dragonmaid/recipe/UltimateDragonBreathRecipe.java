package com.example.dragonmaid.recipe;

import com.example.dragonmaid.item.ModItems;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;

/** Fixed top lightning, left fire, central breath emblem and right ice in a full crafting table. */
public final class UltimateDragonBreathRecipe extends ShapedRecipe {
    private UltimateDragonBreathRecipe(ShapedRecipe recipe) {
        super(recipe.getId(), recipe.getGroup(), recipe.category(), recipe.getWidth(), recipe.getHeight(),
                recipe.getIngredients(), recipe.getResultItem(RegistryAccess.EMPTY).copy(), recipe.showNotification());
        if (recipe.getWidth() != 3 || recipe.getHeight() != 2) {
            throw new JsonSyntaxException("The ultimate dragon breath recipe requires its canonical two-row pattern");
        }
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) { return width == 3 && height == 3; }

    @Override
    public boolean matches(CraftingContainer grid, Level level) {
        if (!canCraftInDimensions(grid.getWidth(), grid.getHeight())
                || !grid.getItem(4).is(ModItems.DRAGON_BREATH_EMBLEM.get())) return false;
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            var stack = grid.getItem(slot);
            boolean expected = switch (slot) {
                case 1 -> stack.is(ModItems.LIGHTNING_DISCHARGE_DEVICE.get());
                case 3 -> stack.is(ModItems.STEAMING_DRINK.get());
                case 4 -> stack.is(ModItems.DRAGON_BREATH_EMBLEM.get());
                case 5 -> stack.is(ModItems.ICY_DRINK.get());
                default -> stack.isEmpty();
            };
            if (!expected) return false;
        }
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() { return ModRecipes.ULTIMATE_DRAGON_BREATH.get(); }

    public static final class Serializer implements RecipeSerializer<UltimateDragonBreathRecipe> {
        @Override
        public UltimateDragonBreathRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new UltimateDragonBreathRecipe(RecipeSerializer.SHAPED_RECIPE.fromJson(id, json));
        }

        @Override
        public UltimateDragonBreathRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new UltimateDragonBreathRecipe(RecipeSerializer.SHAPED_RECIPE.fromNetwork(id, buffer));
        }

        @Override
        public void toNetwork(FriendlyByteBuf buffer, UltimateDragonBreathRecipe recipe) {
            RecipeSerializer.SHAPED_RECIPE.toNetwork(buffer, recipe);
        }
    }
}
