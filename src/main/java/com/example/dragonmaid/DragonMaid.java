package com.example.dragonmaid;
import com.example.dragonmaid.item.ModItems;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.cauldron.CauldronInteraction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;

// The value here should match an entry in the META-INF/mods.toml file
@Mod(DragonMaid.MODID)
public class DragonMaid
{
    // Define mod id in a common place for everything to reference
    public static final String MODID = "dragonmaid";
    // Directly reference a slf4j logger
    private static final Logger LOGGER = LogUtils.getLogger();
    // Create a Deferred Register to hold Blocks which will all be registered under the "dragonmaid" namespace
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    // Create a Deferred Register to hold CreativeModeTabs which will all be registered under the "dragonmaid" namespace
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final RegistryObject<Block> DRAGON_RECALL_ALTAR = BuildFeatures.RECALL ? com.example.dragonmaid.recall.RecallContent.block() : null;
    public static final RegistryObject<CreativeModeTab> DRAGON_MAID_TAB =
            CREATIVE_MODE_TABS.register("dragon_maid_tab", () ->
                    CreativeModeTab.builder()
                            .icon(() -> ModItems.DRAGON_MAID_GUIDE.get().getDefaultInstance())
                            .title(Component.translatable("creativetab.dragonmaid.dragon_maid_tab"))
                            .displayItems((parameters, output) -> {
                                // Handbook and companion tools.
                                output.accept(ModItems.DRAGON_MAID_GUIDE.get());
                                output.accept(ModItems.TRINITY_DRAGON_GEM.get());
                                output.accept(ModItems.REINFORCED_DRAGON_HORN.get());
                                output.accept(ModItems.DRAGON_MIRROR.get());
                                if (BuildFeatures.RECALL) {
                                    output.accept(ModItems.DRAGON_RECALL_ALTAR.get());
                                }
                                output.accept(ModItems.PETRIFICATION_REMEDY.get());
                                output.accept(ModItems.KAISHAKU_BLADE.get());

                                // Companion, protection and recovery accessories.
                                output.accept(ModItems.MINIATURE_CHARM.get());
                                output.accept(ModItems.GUARDIAN_TAG.get());
                                output.accept(ModItems.WARDING_EMBLEM.get());
                                output.accept(ModItems.GUARDIAN_PENDANT.get());
                                output.accept(ModItems.THORNFEATHER_CHARM.get());
                                output.accept(ModItems.GUARDIAN_THORNFEATHER_EMBLEM.get());
                                output.accept(ModItems.NATURAL_DRAGON_HEART_NECKLACE.get());
                                output.accept(ModItems.DRAGON_HEART_EMBLEM_NECKLACE.get());

                                // Roar, melee and species-specific combat accessories.
                                output.accept(ModItems.MAJESTY_EYE_PENDANT.get());
                                output.accept(ModItems.WILD_PENDANT.get());
                                output.accept(ModItems.RENDING_CLAW.get());
                                output.accept(ModItems.HUNTER_KING_PENDANT.get());
                                output.accept(ModItems.VENOMFANG_PENDANT.get());
                                output.accept(ModItems.FROSTY_TAIL_FIN.get());
                                output.accept(ModItems.WING_GUARD_LEGEND.get());
                                output.accept(ModItems.ANCESTRAL_BONE_SEAL.get());
                                output.accept(ModItems.LIVING_MEMORY_SEAL.get());
                                if (com.example.dragonmaid.compat.OldWorldEnderCompat.available()) {
                                    output.accept(ModItems.OLD_WORLD_ENDER_SEAL.get());
                                }
                                output.accept(ModItems.BUCKTHORN_DRAGON_MEAL.get());

                                // Breath accessories, from the base emblem to the combined upgrade.
                                output.accept(ModItems.DRAGON_BREATH_EMBLEM.get());
                                output.accept(ModItems.STEAMING_DRINK.get());
                                output.accept(ModItems.ICY_DRINK.get());
                                output.accept(ModItems.LIGHTNING_DISCHARGE_DEVICE.get());
                                output.accept(ModItems.ULTIMATE_DRAGON_BREATH_DEVICE.get());

                                // Dragon armor by set, then longswords and katanas by material.
                                output.accept(ModItems.SERVICE_DRAGON_ARMOR_HEAD.get());
                                output.accept(ModItems.SERVICE_DRAGON_ARMOR_NECK.get());
                                output.accept(ModItems.SERVICE_DRAGON_ARMOR_BODY.get());
                                output.accept(ModItems.SERVICE_DRAGON_ARMOR_TAIL.get());
                                ModItems.addDragonAttireToTab(output);
                                ModItems.addBladesToTab(output);
                            })
                            .build());

    public DragonMaid()
    {
        FMLJavaModLoadingContext context = FMLJavaModLoadingContext.get();
        software.bernie.geckolib.GeckoLib.initialize();
        IEventBus modEventBus = context.getModEventBus();
        com.example.dragonmaid.compat.OldWorldEnderCompat.register(modEventBus);
        ModItems.register(modEventBus);// 把 ModItems 中的物品注册器接入 Forge
        com.example.dragonmaid.item.BladeEnchantments.register(modEventBus);
        com.example.dragonmaid.recipe.ModRecipes.register(modEventBus);
        com.example.dragonmaid.entity.ModEntities.register(modEventBus);
        com.example.dragonmaid.particle.ModParticles.TYPES.register(modEventBus);
        com.example.dragonmaid.menu.ModMenus.MENUS.register(modEventBus);
        com.example.dragonmaid.network.DragonNetwork.register();
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, DragonMaidConfig.SPEC, "dragonmaid-sync-server.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT,
                com.example.dragonmaid.config.DragonMaidClientConfig.SPEC, "dragonmaid-client.toml");
        if (BuildFeatures.RECALL) com.example.dragonmaid.recall.RecallContent.setup(modEventBus);
        com.example.dragonmaid.config.GlobalBalanceConfig.register();
        // Register the commonSetup method for modloading
        modEventBus.addListener(this::commonSetup);

        // Register the Deferred Register to the mod event bus so blocks get registered
        BLOCKS.register(modEventBus);
        // Register the Deferred Register to the mod event bus so tabs get registered
        CREATIVE_MODE_TABS.register(modEventBus);

        // Register ourselves for server and other game events we are interested in
        MinecraftForge.EVENT_BUS.register(this);

    }

    private void commonSetup(final FMLCommonSetupEvent event)
    {
        event.enqueueWork(() -> {
            com.example.dragonmaid.learning.KnowledgeUpgrades.registerDefaults();
            for (var armor : ModItems.dyeableServiceArmor())
                CauldronInteraction.WATER.put(armor, CauldronInteraction.DYED_ITEM);
        });
    }


    // You can use SubscribeEvent and let the Event Bus discover methods to call
    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event)
    {
        // Do something when the server starts
        LOGGER.info("HELLO from server starting");
    }

    // You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
    @Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ClientModEvents
    {
        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event)
        {
            // Some client setup code
            LOGGER.info("HELLO FROM CLIENT SETUP");
            LOGGER.info("MINECRAFT NAME >> {}", Minecraft.getInstance().getUser().getName());
        }
    }
}
