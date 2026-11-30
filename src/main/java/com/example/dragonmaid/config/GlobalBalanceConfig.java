package com.example.dragonmaid.config;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.example.dragonmaid.BuildFeatures;
import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.DragonMaidConfig;
import com.example.dragonmaid.recall.RecallConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;

import java.util.ArrayList;
import java.util.List;

/** Global defaults and optional local world overrides feed the existing synchronized session specs. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class GlobalBalanceConfig {
    private record Binding(ForgeConfigSpec.ConfigValue<?> global, ForgeConfigSpec.ConfigValue<?> world,
                           ForgeConfigSpec.ConfigValue<?> session) {}
    private record Scope(ForgeConfigSpec global, ForgeConfigSpec world, ForgeConfigSpec.BooleanValue enabled,
                         ForgeConfigSpec.BooleanValue initialized, List<Binding> bindings) {}
    private static final Scope GAMEPLAY_SCOPE = mirror(DragonMaidConfig.SPEC);
    private static final Scope RECALL_SCOPE = BuildFeatures.RECALL ? mirror(RecallConfig.SPEC) : null;
    public static final ForgeConfigSpec GAMEPLAY = GAMEPLAY_SCOPE.global();
    public static final ForgeConfigSpec RECALL = RECALL_SCOPE == null ? null : RECALL_SCOPE.global();
    public static final ForgeConfigSpec WORLD_GAMEPLAY = GAMEPLAY_SCOPE.world();
    public static final ForgeConfigSpec WORLD_RECALL = RECALL_SCOPE == null ? null : RECALL_SCOPE.world();

    private GlobalBalanceConfig() {}

    public static void register() {
        var context = ModLoadingContext.get();
        context.registerConfig(ModConfig.Type.COMMON, GAMEPLAY, "dragonmaid-common.toml");
        context.registerConfig(ModConfig.Type.SERVER, WORLD_GAMEPLAY, "dragonmaid-world-server.toml");
        if (RECALL_SCOPE != null) {
            context.registerConfig(ModConfig.Type.COMMON, RECALL, "dragonmaid-recall-common.toml");
            context.registerConfig(ModConfig.Type.SERVER, WORLD_RECALL, "dragonmaid-recall-world-server.toml");
        }
    }

    public static boolean transport(ModConfig config) {
        return DragonMaid.MODID.equals(config.getModId()) && config.getType() == ModConfig.Type.SERVER
                && !worldOverride(config);
    }

    public static boolean worldOverride(ModConfig config) {
        return worldScope(config) != null;
    }

    public static boolean internalEntry(Object key) {
        return key == GAMEPLAY_SCOPE.initialized() || RECALL_SCOPE != null && key == RECALL_SCOPE.initialized();
    }

    private static Scope worldScope(ModConfig config) {
        if (config.getSpec() == WORLD_GAMEPLAY) return GAMEPLAY_SCOPE;
        return RECALL_SCOPE != null && config.getSpec() == WORLD_RECALL ? RECALL_SCOPE : null;
    }

    private static Scope mirror(ForgeConfigSpec session) {
        var global = new ForgeConfigSpec.Builder();
        var world = new ForgeConfigSpec.Builder();
        var enabled = world.comment("Use the settings in this file for this local world, including when sharing it over LAN.")
                .translation("config.dragonmaid.useWorldSettings").worldRestart().define("useWorldSettings", false);
        var initialized = world.comment("Tracks the initial copy of global values. Managed by Dragon Maid.")
                .define("initialized", false);
        var bindings = new ArrayList<Binding>();
        copyDefinitions(global, world, session, session.getValues(), List.of(), bindings);
        return new Scope(global.build(), world.build(), enabled, initialized, List.copyOf(bindings));
    }

    private static void copyDefinitions(ForgeConfigSpec.Builder global, ForgeConfigSpec.Builder world,
                                        ForgeConfigSpec session, UnmodifiableConfig values, List<String> parent,
                                        List<Binding> bindings) {
        values.valueMap().forEach((key, value) -> {
            var path = new ArrayList<>(parent);
            path.add(key);
            if (value instanceof UnmodifiableConfig children) {
                copyDefinitions(global, world, session, children, path, bindings);
            } else if (value instanceof ForgeConfigSpec.ConfigValue<?> field) {
                ForgeConfigSpec.ValueSpec definition = session.getSpec().get(path);
                // New-world selection uses the instance's limits before the save has a configuration.
                var worldField = path.get(0).equals("starterCompanion") ? null : define(world, path, definition);
                bindings.add(new Binding(define(global, path, definition), worldField, field));
            }
        });
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static ForgeConfigSpec.ConfigValue<?> define(ForgeConfigSpec.Builder builder, List<String> path,
                                                        ForgeConfigSpec.ValueSpec definition) {
        if (definition.getDefault() instanceof Enum choice) {
            // EnumValue decodes TOML strings for both the editor and the session copy.
            return builder.comment(definition.getComment()).translation(definition.getTranslationKey()).worldRestart()
                    .defineEnum(path, choice);
        }
        return builder.define(path, definition, definition::getDefault);
    }

    @Mod.EventBusSubscriber(modid = DragonMaid.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class WorldConfigLoading {
        @SubscribeEvent public static void loading(ModConfigEvent.Loading event) {
            initializeWorld(event.getConfig());
        }
    }

    /** Also used when Forge Config Screens loads a world file without starting its server. */
    public static void initializeWorld(ModConfig config) {
        Scope scope = worldScope(config);
        if (scope == null || !(config.getConfigData() instanceof CommentedFileConfig)
                || !scope.global().isLoaded() || scope.initialized().get()) return;
        if (!scope.enabled().get()) {
            for (Binding binding : scope.bindings()) {
                if (binding.world() != null) copy(binding.global(), binding.world());
            }
        }
        scope.initialized().set(true);
    }

    /** Called once before player login/config synchronization, on the actual server only. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void starting(ServerAboutToStartEvent event) {
        applyForNextSession(!event.getServer().isDedicatedServer());
    }

    public static void applyForNextSession() {
        applyForNextSession(false);
    }

    private static void applyForNextSession(boolean local) {
        apply(GAMEPLAY_SCOPE, local);
        if (RECALL_SCOPE != null) apply(RECALL_SCOPE, local);
        CompanionBalanceConfig.capture();
    }

    private static void apply(Scope scope, boolean local) {
        boolean override = local && scope.enabled().get();
        for (Binding binding : scope.bindings()) {
            copy(override && binding.world() != null ? binding.world() : binding.global(), binding.session());
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void copy(ForgeConfigSpec.ConfigValue<?> source, ForgeConfigSpec.ConfigValue target) {
        target.set(source.get());
    }
}
