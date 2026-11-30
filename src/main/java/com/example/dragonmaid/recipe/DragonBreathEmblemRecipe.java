package com.example.dragonmaid.recipe;

import com.google.gson.JsonObject;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

/** Vanilla-shaped display and wire format, with one blood from each dragon species. */
public final class DragonBreathEmblemRecipe extends ShapedRecipe {
    private final NonNullList<Ingredient> placementIngredients = NonNullList.create();

    private DragonBreathEmblemRecipe(ShapedRecipe recipe) {
        super(recipe.getId(), recipe.getGroup(), recipe.category(), recipe.getWidth(), recipe.getHeight(),
                recipe.getIngredients(), recipe.getResultItem(RegistryAccess.EMPTY).copy(), recipe.showNotification());
        placementIngredients.addAll(recipe.getIngredients());
        String[] bloods = {"fire_dragon_blood", "ice_dragon_blood", "lightning_dragon_blood"};
        for (int i = 0; i < bloods.length; i++) {
            placementIngredients.set(new int[]{3, 5, 7}[i], Ingredient.of(ForgeRegistries.ITEMS
                    .getValue(new ResourceLocation("iceandfire", bloods[i]))));
        }
    }

    /** The vanilla recipe book needs a concrete valid arrangement for automatic placement. */
    @Override
    public NonNullList<Ingredient> getIngredients() {
        return placementIngredients;
    }

    @Override
    public boolean matches(CraftingContainer grid, Level level) {
        if (!super.matches(grid, level)) return false;
        int bloods = 0;
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(grid.getItem(slot).getItem());
            if (id == null || !id.getNamespace().equals("iceandfire")) continue;
            int species = switch (id.getPath()) {
                case "fire_dragon_blood" -> 1;
                case "ice_dragon_blood" -> 2;
                case "lightning_dragon_blood" -> 4;
                default -> 0;
            };
            if ((bloods & species) != 0) return false;
            bloods |= species;
        }
        return bloods == 7;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.DRAGON_BREATH_EMBLEM.get();
    }

    public static final class Serializer implements RecipeSerializer<DragonBreathEmblemRecipe> {
        @Override
        public DragonBreathEmblemRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new DragonBreathEmblemRecipe(RecipeSerializer.SHAPED_RECIPE.fromJson(id, json));
        }

        @Override
        public DragonBreathEmblemRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new DragonBreathEmblemRecipe(RecipeSerializer.SHAPED_RECIPE.fromNetwork(id, buffer));
        }

        @Override
        public void toNetwork(FriendlyByteBuf buffer, DragonBreathEmblemRecipe recipe) {
            // Vanilla writes its original recipeItems field, retaining all six manual arrangements.
            RecipeSerializer.SHAPED_RECIPE.toNetwork(buffer, recipe);
        }
    }
}
