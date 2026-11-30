package com.example.dragonmaid.compat;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;
import org.spongepowered.asm.util.Annotations;

/** Redirect only Miracle Road's reward recipient lookup inside its merged death-loot callback. */
public final class MiracleRoadSoulMixinPlugin implements IMixinConfigPlugin {
    private static final String MIRACLE_ROAD_MIXIN = "dev.lhkongyu.lhmiracleroad.mixin.LivingEntityMixin";
    private static final String DAMAGE_SOURCE = "net/minecraft/world/damagesource/DamageSource";
    private static final String ENTITY = "Lnet/minecraft/world/entity/Entity;";
    private static final String LOOT_CALLBACK = "(L" + DAMAGE_SOURCE
            + ";Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return true; }
    @Override public void acceptTargets(Set<String> ownTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixin) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixin) {
        if (!targetClassName.equals("net.minecraft.world.entity.LivingEntity")) return;

        // The callback is present only with the optional mod and starts with a generated Mixin prefix.
        for (var method : targetClass.methods) {
            if (!method.name.endsWith("$lh_miracle_road$injectAtDrop") || !method.desc.equals(LOOT_CALLBACK)) continue;
            var merged = Annotations.getVisible(method, MixinMerged.class);
            if (merged == null || !MIRACLE_ROAD_MIXIN.equals(Annotations.getValue(merged, "mixin"))) continue;

            MethodInsnNode lookup = null;
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                        && call.owner.equals(DAMAGE_SOURCE) && call.desc.equals("()" + ENTITY)
                        && (call.name.equals("getEntity") || call.name.equals("m_7639_"))) {
                    if (lookup != null) return;
                    lookup = call;
                }
            }
            if (lookup != null) {
                method.instructions.set(lookup, new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "com/example/dragonmaid/compat/MiracleRoadSouls", "recipient",
                        "(L" + DAMAGE_SOURCE + ";)" + ENTITY, false));
            }
            return;
        }
    }
}
