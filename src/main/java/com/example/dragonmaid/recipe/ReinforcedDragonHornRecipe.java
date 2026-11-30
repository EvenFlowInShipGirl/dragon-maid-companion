package com.example.dragonmaid.recipe;

import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraftforge.registries.ForgeRegistries;

/** Vanilla shaped matching and display, with lossless transfer from the one original horn. */
public final class ReinforcedDragonHornRecipe extends ShapedRecipe {
    private ReinforcedDragonHornRecipe(ShapedRecipe source) {
        super(source.getId(), source.getGroup(), source.category(),
                source.getWidth(), source.getHeight(), source.getIngredients(),
                source.getResultItem(RegistryAccess.EMPTY).copy(), source.showNotification());
    }

    @Override public ItemStack assemble(CraftingContainer grid, RegistryAccess registries) {
        ItemStack original = ItemStack.EMPTY;
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            if (grid.getItem(slot).is(IafItemRegistry.DRAGON_HORN.get())) {
                if (!original.isEmpty()) return ItemStack.EMPTY;
                original = grid.getItem(slot);
            }
        }
        if (original.isEmpty()) return ItemStack.EMPTY;
        // Include Forge item capabilities as well as the complete tag, never mutate the input.
        CompoundTag data = original.save(new CompoundTag());
        data.putString("id", ForgeRegistries.ITEMS.getKey(getResultItem(registries).getItem()).toString());
        data.putByte("Count", (byte) 1);
        return ItemStack.of(data);
    }

    @Override public RecipeSerializer<?> getSerializer() { return ModRecipes.REINFORCED_DRAGON_HORN.get(); }

    public static final class Serializer implements RecipeSerializer<ReinforcedDragonHornRecipe> {
        @Override public ReinforcedDragonHornRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new ReinforcedDragonHornRecipe(RecipeSerializer.SHAPED_RECIPE.fromJson(id, json));
        }
        @Override public ReinforcedDragonHornRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new ReinforcedDragonHornRecipe(RecipeSerializer.SHAPED_RECIPE.fromNetwork(id, buffer));
        }
        @Override public void toNetwork(FriendlyByteBuf buffer, ReinforcedDragonHornRecipe recipe) {
            RecipeSerializer.SHAPED_RECIPE.toNetwork(buffer, recipe);
        }
    }
}
