package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.accessory.BoneSealBonuses;
import com.example.dragonmaid.accessory.LivingSealImprint;
import com.example.dragonmaid.item.ModItems;
import com.example.dragonmaid.item.ServiceDragonArmorItem;
import com.example.dragonmaid.item.ServiceDragonArmorItem.Style;
import com.example.dragonmaid.menu.ModMenus;
import com.example.dragonmaid.particle.ModParticles;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.particle.LavaParticle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientRegistration {
    @SubscribeEvent public static void serviceArmorColors(RegisterColorHandlersEvent.Item event) {
        for (var armor : ModItems.dyeableServiceArmor())
            event.register((stack, layer) -> layer == 0 ? ServiceDragonArmorItem.dyeColor(stack) : -1, armor);
    }

    @SubscribeEvent public static void chestplateResources(net.minecraftforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(FemaleChestplateResources.INSTANCE);
        for (Style style : Style.values()) event.registerReloadListener(ServiceArmorResources.of(style));
        event.registerReloadListener(ContinuousWingResources.INSTANCE);
        event.registerReloadListener(WardrobeTextures.INSTANCE);
        event.registerReloadListener(PlayerBladeMotion.INSTANCE);
    }
    static final java.util.Map<FemaleDragonAssets, IceFemaleRenderer[]> dragonRenderers = new java.util.EnumMap<>(FemaleDragonAssets.class);

    static void clearWorldState() {
        HumanoidStatueRenderer.clear();
        boolean usedWorld = false;
        for (var stages : dragonRenderers.values())
            for (var renderer : stages) usedWorld |= renderer.clearWorldState();
        if (!usedWorld) return;
        // GeckoLib's standard model setup stores these temporary suppliers globally.
        // Controller speed captures AnimationState (including ENTITY); the two method
        // references capture the current ClientLevel. Preserve all unrelated queries.
        var parser = software.bernie.geckolib.core.molang.MolangParser.INSTANCE;
        parser.setValue(software.bernie.geckolib.core.molang.MolangQueries.CONTROLLER_SPEED, () -> 0);
        parser.setValue(software.bernie.geckolib.core.molang.MolangQueries.ACTOR_COUNT, () -> 0);
        parser.setValue(software.bernie.geckolib.core.molang.MolangQueries.MOON_PHASE, () -> 0);
    }

    @SubscribeEvent public static void particles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.BLADE_SWEEP.get(), sprites ->
                (type, level, x, y, z, yaw, radius, halfAngle) ->
                        new BladeSweepParticle(level, x, y, z, yaw, radius, halfAngle, sprites));
        event.registerSpriteSet(ModParticles.FIRE_WISP.get(), s -> (t,l,x,y,z,dx,dy,dz) -> new FadingBreathParticle(l,x,y,z,dx,dy,dz,s,BreathParticleStyle.WISP));
        event.registerSpriteSet(ModParticles.FIRE_IMPACT.get(), s -> (t,l,x,y,z,dx,dy,dz) -> new FadingBreathParticle(l,x,y,z,dx,dy,dz,s,BreathParticleStyle.FIRE_IMPACT));
        event.registerSpriteSet(ModParticles.ICE_IMPACT.get(), s -> (t,l,x,y,z,dx,dy,dz) -> new FadingBreathParticle(l,x,y,z,dx,dy,dz,s,BreathParticleStyle.ICE_IMPACT));
        event.registerSpriteSet(ModParticles.FIRE_EMBER.get(), s -> nativeFire(s, false));
        event.registerSpriteSet(ModParticles.FIRE_CORE.get(), s -> nativeFire(s, true));
        event.registerSpriteSet(ModParticles.FIRE_SPARK.get(), s -> (t,l,x,y,z,dx,dy,dz) -> new FadingBreathParticle(l,x,y,z,dx,dy,dz,s,BreathParticleStyle.SPARK));
        event.registerSpriteSet(ModParticles.FIRE_SMOKE.get(), s -> (t,l,x,y,z,dx,dy,dz) -> new FadingBreathParticle(l,x,y,z,dx,dy,dz,s,BreathParticleStyle.SMOKE));
        event.registerSpriteSet(ModParticles.ICE_MIST.get(), s -> (t,l,x,y,z,dx,dy,dz) -> new FadingBreathParticle(l,x,y,z,dx,dy,dz,s,BreathParticleStyle.MIST));
        event.registerSpriteSet(ModParticles.ICE_SHARD.get(), s -> (t,l,x,y,z,dx,dy,dz) -> new FadingBreathParticle(l,x,y,z,dx,dy,dz,s,BreathParticleStyle.SHARD));
        event.registerSpriteSet(ModParticles.FIRE_BREATH.get(), sprites -> (type, level, x, y, z, dx, dy, dz) ->
                new FadingBreathParticle(level, x, y, z, dx, dy, dz, sprites, BreathParticleStyle.FIRE));
        event.registerSpriteSet(ModParticles.ICE_BREATH.get(), sprites -> (type, level, x, y, z, dx, dy, dz) ->
                new FadingBreathParticle(level, x, y, z, dx, dy, dz, sprites, BreathParticleStyle.ICE));
    }
    private static ParticleProvider<SimpleParticleType> nativeFire(SpriteSet sprites, boolean stream) {
        var provider = new LavaParticle.Provider(sprites);
        return (type, level, x, y, z, dx, dy, dz) -> {
            var particle = provider.createParticle(type, level, x, y, z, dx, dy, dz);
            if (particle != null && stream) {
                // The actual vanilla class retains gravity, collision, shrinking and smoke.
                // A short directed launch makes it a breath stream rather than a stationary pop.
                particle.setParticleSpeed(dx, dy + .04, dz);
                particle.setLifetime(BreathFxTuning.fireCoreLifetime() + level.random.nextInt(3));
            }
            return particle;
        };
    }
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            MenuScreens.register(ModMenus.KNOWLEDGE.get(), KnowledgeScreen::new);
            MenuScreens.register(ModMenus.RELATIONSHIP.get(), RelationshipScreen::new);
            MenuScreens.register(ModMenus.ACCESSORIES.get(), AccessoryScreen::new);
            if (com.example.dragonmaid.BuildFeatures.RECALL) com.example.dragonmaid.recall.RecallClientContent.setup();
            net.minecraft.client.renderer.item.ItemProperties.register(
                    com.example.dragonmaid.item.ModItems.REINFORCED_DRAGON_HORN.get(),
                    new net.minecraft.resources.ResourceLocation("iceorfire"),
                    (stack, level, entity, seed) ->
                            com.github.alexthe666.iceandfire.item.ItemDragonHorn.getDragonType(stack) / 4F);
            net.minecraft.client.renderer.item.ItemProperties.register(
                    com.example.dragonmaid.item.ModItems.TRINITY_DRAGON_GEM.get(),
                    new net.minecraft.resources.ResourceLocation("has_dragon"),
                    (stack, level, entity, seed) ->
                            com.github.alexthe666.iceandfire.item.ItemSummoningCrystal.hasDragon(stack) ? 1F : 0F);
            net.minecraft.client.renderer.item.ItemProperties.register(
                    ModItems.ANCESTRAL_BONE_SEAL.get(),
                    new net.minecraft.resources.ResourceLocation(DragonMaid.MODID, "bone_seal_stage"),
                    (stack, level, entity, seed) -> (BoneSealBonuses.appearanceStage(stack) - 1) / 2F);
            net.minecraft.client.renderer.item.ItemProperties.register(ModItems.LIVING_MEMORY_SEAL.get(),
                    new net.minecraft.resources.ResourceLocation(DragonMaid.MODID, "seal_stage"),
                    (stack, level, entity, seed) -> (LivingSealImprint.appearanceStage(stack) - 1) / 2F);
            net.minecraft.client.renderer.item.ItemProperties.register(ModItems.OLD_WORLD_ENDER_SEAL.get(),
                    new net.minecraft.resources.ResourceLocation(DragonMaid.MODID, "seal_stage"),
                    (stack, level, entity, seed) -> (LivingSealImprint.appearanceStage(stack) - 1) / 2F);
        });
    }
    @SubscribeEvent public static void renderers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            net.minecraft.client.renderer.entity.player.PlayerRenderer player = event.getSkin(skin);
            if (player != null) player.addLayer(new KatanaSheathLayer(player));
        }
        clearWorldState();
        dragonRenderers.clear();
        for (var assets : FemaleDragonAssets.values()) dragonRenderers.put(assets, femaleStages(event.getContext(), assets));
    }
    private static IceFemaleRenderer[] femaleStages(net.minecraft.client.renderer.entity.EntityRendererProvider.Context context,
            FemaleDragonAssets assets) {
        // Keep each geometry's rig and animation caches separate when different ages share a frame.
        return new IceFemaleRenderer[]{new IceFemaleRenderer(context, assets, 3),
                new IceFemaleRenderer(context, assets, 4), new IceFemaleRenderer(context, assets, 5)};
    }
}
