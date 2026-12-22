package com.example.dragonmaid.entity;

import com.example.dragonmaid.DragonMaid;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModEntities {
    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, DragonMaid.MODID);
    public static final RegistryObject<EntityType<com.example.dragonmaid.combat.MiniatureLightningCharge>> MINI_LIGHTNING =
            TYPES.register("mini_lightning_charge", () -> EntityType.Builder
                    .<com.example.dragonmaid.combat.MiniatureLightningCharge>of(
                            com.example.dragonmaid.combat.MiniatureLightningCharge::new, MobCategory.MISC)
                    .sized(0.28F, 0.28F).fireImmune().clientTrackingRange(8).updateInterval(1)
                    .build(DragonMaid.MODID + ":mini_lightning_charge"));
    public static final RegistryObject<EntityType<ReinforcedHornItemEntity>> REINFORCED_HORN =
            TYPES.register("reinforced_dragon_horn", () -> EntityType.Builder
                    .<ReinforcedHornItemEntity>of(ReinforcedHornItemEntity::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).fireImmune().clientTrackingRange(6).updateInterval(20)
                    .build(DragonMaid.MODID + ":reinforced_dragon_horn"));
    public static final RegistryObject<EntityType<DragonTridentFlight>> DRAGON_TRIDENT =
            TYPES.register("dragon_trident_flight", () -> EntityType.Builder
                    .<DragonTridentFlight>of(DragonTridentFlight::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F).noSave().clientTrackingRange(8).updateInterval(1)
                    .build(DragonMaid.MODID + ":dragon_trident_flight"));

    public static final RegistryObject<EntityType<BuckthornBait>> BUCKTHORN_BAIT =
            TYPES.register("buckthorn_bait", () -> EntityType.Builder.<BuckthornBait>of(BuckthornBait::new, MobCategory.MISC)
                    .sized(EntityType.SHEEP.getWidth() * BuckthornBait.SIZE_RELATIVE_TO_SHEEP,
                            EntityType.SHEEP.getHeight() * BuckthornBait.SIZE_RELATIVE_TO_SHEEP)
                    .fireImmune().clientTrackingRange(8)
                    .build(DragonMaid.MODID + ":buckthorn_bait"));

    private ModEntities() {}

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(ModEntities::registerAttributes);
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(BUCKTHORN_BAIT.get(), BuckthornBait.createMobAttributes().build());
    }
}
