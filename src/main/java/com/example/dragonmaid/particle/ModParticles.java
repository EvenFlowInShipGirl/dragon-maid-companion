package com.example.dragonmaid.particle;

import com.example.dragonmaid.DragonMaid;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> TYPES = DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, DragonMaid.MODID);
    public static final RegistryObject<SimpleParticleType> FIRE_BREATH = TYPES.register("fire_breath", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> FIRE_CORE = TYPES.register("fire_core", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> FIRE_SPARK = TYPES.register("fire_spark", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> ICE_BREATH = TYPES.register("ice_breath", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> FIRE_EMBER = TYPES.register("fire_ember", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> FIRE_SMOKE = TYPES.register("fire_smoke", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> ICE_MIST = TYPES.register("ice_mist", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> ICE_SHARD = TYPES.register("ice_shard", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> FIRE_WISP = TYPES.register("fire_wisp", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> FIRE_IMPACT = TYPES.register("fire_impact", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> ICE_IMPACT = TYPES.register("ice_impact", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> BLADE_SWEEP = TYPES.register("blade_sweep", () -> new SimpleParticleType(false));
    private ModParticles() {}
}
