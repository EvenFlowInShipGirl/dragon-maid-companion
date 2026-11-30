package com.example.dragonmaid.config;

import com.example.dragonmaid.accessory.MiniatureForm;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.Mth;
import net.minecraftforge.common.ForgeConfigSpec;

/** Presentation preferences for this client. */
public final class DragonMaidClientConfig {
    public enum Appearance {
        PLAYER_CARRIES_DRAGON, DRAGON_CARRIES_PLAYER, PIGGYBACK;

        public String translationKey() {
            return "config.dragonmaid.riding." + name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Voice {
        OFF, DRAGON_ROAR;

        public String translationKey() {
            return "config.dragonmaid.voice." + name().toLowerCase(Locale.ROOT);
        }
    }

    public static final ForgeConfigSpec SPEC;
    private static final List<ForgeConfigSpec.EnumValue<Appearance>> FEMALE;
    private static final List<ForgeConfigSpec.EnumValue<Appearance>> MALE;
    private static final ForgeConfigSpec.EnumValue<Voice> HUMANOID_VOICE;

    static {
        var builder = new ForgeConfigSpec.Builder();
        builder.push("humanoidRiding");
        FEMALE = List.of(define(builder, "femaleStage3", Appearance.PLAYER_CARRIES_DRAGON),
                define(builder, "femaleStage4", Appearance.DRAGON_CARRIES_PLAYER),
                define(builder, "femaleStage5", Appearance.DRAGON_CARRIES_PLAYER));
        MALE = List.of(define(builder, "maleStage3", Appearance.PIGGYBACK),
                define(builder, "maleStage4", Appearance.PIGGYBACK),
                define(builder, "maleStage5", Appearance.PIGGYBACK));
        builder.pop();
        builder.translation("config.dragonmaid.category.humanoidVoice").push("humanoidVoice");
        HUMANOID_VOICE = builder.comment("Choose how your humanoid dragon companions sound on this client.")
                .translation("config.dragonmaid.voice.mode").defineEnum("mode", Voice.OFF);
        builder.pop();
        SPEC = builder.build();
    }

    private DragonMaidClientConfig() {}

    private static ForgeConfigSpec.EnumValue<Appearance> define(ForgeConfigSpec.Builder builder, String key, Appearance initial) {
        return builder.comment("Changes the riding pose displayed on this client. Stage 3 also applies to miniature humanoids.")
                .translation("config.dragonmaid.riding." + key).defineEnum(key, initial);
    }

    public static Appearance appearance(EntityDragonBase dragon) {
        int index = MiniatureForm.isSmall(dragon) ? 0 : Mth.clamp(dragon.getDragonStage() - 3, 0, 2);
        return (dragon.isMale() ? MALE : FEMALE).get(index).get();
    }

    public static Voice voice() {
        return SPEC.isLoaded() ? HUMANOID_VOICE.get() : Voice.OFF;
    }
}
