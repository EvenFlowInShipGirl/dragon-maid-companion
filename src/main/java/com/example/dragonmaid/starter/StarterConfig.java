package com.example.dragonmaid.starter;

import com.example.dragonmaid.config.GlobalBalanceConfig;
import java.util.List;
import net.minecraftforge.common.ForgeConfigSpec;

public final class StarterConfig {
    private static ForgeConfigSpec.BooleanValue SHOW_ENTRY;
    public static ForgeConfigSpec.IntValue MIN_DAYS, MAX_DAYS, MIN_KNOWLEDGE, MAX_KNOWLEDGE;
    private StarterConfig() {}
    public static void define(ForgeConfigSpec.Builder b) {
        b.translation("config.dragonmaid.starterCompanion").push("starterCompanion");
        SHOW_ENTRY=b.comment("Show the starting companion option when creating a world in this instance.")
                .translation("config.dragonmaid.starterShowEntry").worldRestart().define("showEntry",true);
        MIN_DAYS=b.comment("Minimum selectable starting companion age in days.").translation("config.dragonmaid.starterMinimumDays").worldRestart().defineInRange("minimumDays",1,0,10000);
        MAX_DAYS=b.comment("Maximum selectable starting companion age in days.").translation("config.dragonmaid.starterMaximumDays").worldRestart().defineInRange("maximumDays",125,0,10000);
        MIN_KNOWLEDGE=b.comment("Minimum selectable starting knowledge rank.").translation("config.dragonmaid.starterMinimumKnowledge").worldRestart().defineInRange("minimumKnowledge",0,0,3);
        MAX_KNOWLEDGE=b.comment("Maximum selectable starting knowledge rank.").translation("config.dragonmaid.starterMaximumKnowledge").worldRestart().defineInRange("maximumKnowledge",3,0,3);
        b.pop();
    }
    public static boolean showEntry() {
        ForgeConfigSpec.ConfigValue<Boolean> global = GlobalBalanceConfig.GAMEPLAY.getValues().get(SHOW_ENTRY.getPath());
        return global.get();
    }
    private static int value(ForgeConfigSpec.IntValue session,boolean global) {
        if(!global)return session.get();
        ForgeConfigSpec.ConfigValue<?> field=GlobalBalanceConfig.GAMEPLAY.getValues().get(session.getPath());
        return ((Number)field.get()).intValue();
    }
    public record Limits(int minDays,int maxDays,int minKnowledge,int maxKnowledge) {
        public int days(int v){return Math.max(minDays,Math.min(maxDays,v));}
        public int knowledge(int v){return Math.max(minKnowledge,Math.min(maxKnowledge,v));}
    }
    public static Limits limits(boolean global) {
        int a=value(MIN_DAYS,global),b=value(MAX_DAYS,global),c=value(MIN_KNOWLEDGE,global),d=value(MAX_KNOWLEDGE,global);
        return new Limits(Math.min(a,b),Math.max(a,b),Math.min(c,d),Math.max(c,d));
    }
}
