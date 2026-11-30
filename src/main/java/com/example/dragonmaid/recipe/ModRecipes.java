package com.example.dragonmaid.recipe;

import com.example.dragonmaid.DragonMaid;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModRecipes {
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, DragonMaid.MODID);
    public static final RegistryObject<RecipeSerializer<KaishakuBladeRecipe>> KAISHAKU_BLADE =
            SERIALIZERS.register("kaishaku_blade", KaishakuBladeRecipe.Serializer::new);
    public static final RegistryObject<RecipeSerializer<DragonBreathEmblemRecipe>> DRAGON_BREATH_EMBLEM =
            SERIALIZERS.register("dragon_breath_emblem", DragonBreathEmblemRecipe.Serializer::new);
    public static final RegistryObject<RecipeSerializer<VerticalAccessoryRecipe>> VERTICAL_ACCESSORY =
            SERIALIZERS.register("vertical_accessory", VerticalAccessoryRecipe.Serializer::new);
    public static final RegistryObject<RecipeSerializer<UltimateDragonBreathRecipe>> ULTIMATE_DRAGON_BREATH =
            SERIALIZERS.register("ultimate_dragon_breath", UltimateDragonBreathRecipe.Serializer::new);
    public static final RegistryObject<RecipeSerializer<ReinforcedDragonHornRecipe>> REINFORCED_DRAGON_HORN =
            SERIALIZERS.register("reinforced_dragon_horn", ReinforcedDragonHornRecipe.Serializer::new);
    public static final RegistryObject<RecipeSerializer<DragonBloodBladeRecipe>> DRAGON_BLOOD_BLADE =
            SERIALIZERS.register("dragon_blood_blade", DragonBloodBladeRecipe.Serializer::new);
    public static final RegistryObject<RecipeSerializer<LivingMemorySealRecipe>> LIVING_MEMORY_SEAL =
            SERIALIZERS.register("living_bone_seal", LivingMemorySealRecipe.Serializer::new);

    private ModRecipes() {}

    public static void register(IEventBus bus) {
        SERIALIZERS.register(bus);
    }
}
