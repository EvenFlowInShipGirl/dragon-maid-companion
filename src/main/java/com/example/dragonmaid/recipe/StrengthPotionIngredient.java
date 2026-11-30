package com.example.dragonmaid.recipe;

import com.example.dragonmaid.DragonMaid;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.common.crafting.AbstractIngredient;
import net.minecraftforge.common.crafting.CraftingHelper;
import net.minecraftforge.common.crafting.IIngredientSerializer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import org.jetbrains.annotations.Nullable;

import java.util.stream.Stream;

/** Matches potion bottles by effect, not by an incomplete fixed set of NBT values. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class StrengthPotionIngredient extends AbstractIngredient {
    public static final ResourceLocation ID = new ResourceLocation(DragonMaid.MODID, "strength_potion");
    private static final StrengthPotionIngredient INSTANCE = new StrengthPotionIngredient();
    private static final IIngredientSerializer<StrengthPotionIngredient> SERIALIZER = new Serializer();

    private StrengthPotionIngredient() {
        super(Stream.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION)
                .flatMap(item -> Stream.of(Potions.STRENGTH, Potions.LONG_STRENGTH, Potions.STRONG_STRENGTH)
                        .map(potion -> new Ingredient.ItemValue(PotionUtils.setPotion(new ItemStack(item), potion)))));
    }

    @SubscribeEvent
    public static void register(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> CraftingHelper.register(ID, SERIALIZER));
    }

    @Override
    public boolean test(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        if (item != Items.POTION && item != Items.SPLASH_POTION && item != Items.LINGERING_POTION) return false;
        return PotionUtils.getMobEffects(stack).stream().anyMatch(effect -> effect.getEffect() == MobEffects.DAMAGE_BOOST);
    }

    @Override public boolean isSimple() { return false; }
    @Override public IIngredientSerializer<? extends Ingredient> getSerializer() { return SERIALIZER; }
    @Override public JsonElement toJson() {
        JsonObject result = new JsonObject();
        result.addProperty("type", ID.toString());
        return result;
    }

    private static final class Serializer implements IIngredientSerializer<StrengthPotionIngredient> {
        @Override public StrengthPotionIngredient parse(FriendlyByteBuf buffer) { return INSTANCE; }
        @Override public StrengthPotionIngredient parse(JsonObject json) { return INSTANCE; }
        @Override public void write(FriendlyByteBuf buffer, StrengthPotionIngredient ingredient) { }
    }
}
