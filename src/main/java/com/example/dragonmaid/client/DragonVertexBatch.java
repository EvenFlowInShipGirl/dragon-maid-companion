package com.example.dragonmaid.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferVertexConsumer;
import com.mojang.blaze3d.vertex.DefaultedVertexConsumer;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

/** Reuses one staging buffer on the render thread for complete vanilla entity quads. */
final class DragonVertexBatch {
    private static final int STRIDE = 36;
    private record BufferFields(VarHandle format, VarHandle mode, VarHandle vertices, VarHandle defaultColorSet) {}
    // OptiFine patches BufferBuilder through ModLauncher without a Forge mod entry.
    // Let its individual vertex hooks supply the shader attributes on that stack.
    private static final BufferFields FIELDS = hasOptiFine() ? null : findBufferFields();
    private static final boolean EMBEDDIUM = ModList.get().isLoaded("embeddium");
    private static final boolean OCULUS = ModList.get().isLoaded("oculus");
    private static final boolean OTHER_SHADER_STACK = ModList.get().isLoaded("iris") || ModList.get().isLoaded("sodium");
    private static boolean optionalWriter = EMBEDDIUM && !OTHER_SHADER_STACK;
    private static final ByteBuffer DATA = ByteBuffer.allocateDirect(STRIDE * 1024).order(ByteOrder.nativeOrder());

    private DragonVertexBatch() {}

    private static boolean hasOptiFine() {
        try {
            Class.forName("net.optifine.Config", false, BufferBuilder.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        } catch (LinkageError incompatible) {
            return true;
        }
    }

    private static BufferFields findBufferFields() {
        // Adding accessor mixins to the vertex hierarchy can change how other renderers'
        // superclass calls are linked, even when we never use the batching path.
        try {
            var lookup = MethodHandles.lookup();
            var format = ObfuscationReflectionHelper.findField(BufferBuilder.class, "f_85658_");
            var mode = ObfuscationReflectionHelper.findField(BufferBuilder.class, "f_85657_");
            var vertices = ObfuscationReflectionHelper.findField(BufferBuilder.class, "f_85654_");
            var defaultColor = ObfuscationReflectionHelper.findField(DefaultedVertexConsumer.class, "f_85824_");
            var builderLookup = MethodHandles.privateLookupIn(BufferBuilder.class, lookup);
            var colorLookup = MethodHandles.privateLookupIn(DefaultedVertexConsumer.class, lookup);
            return new BufferFields(builderLookup.unreflectVarHandle(format), builderLookup.unreflectVarHandle(mode),
                    builderLookup.unreflectVarHandle(vertices), colorLookup.unreflectVarHandle(defaultColor));
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            LogUtils.getLogger().debug("Dragon vertex batching is unavailable", unavailable);
            return null;
        }
    }

    static BufferBuilder target(VertexConsumer consumer) {
        if (FIELDS == null || consumer.getClass() != BufferBuilder.class) return null;
        var builder = (BufferBuilder) consumer;
        if (!builder.building() || FIELDS.mode().get(builder) != VertexFormat.Mode.QUADS
                || !(FIELDS.format().get(builder) instanceof VertexFormat format)
                || ((int) FIELDS.vertices().get(builder) & 3) != 0
                || (boolean) FIELDS.defaultColorSet().get(builder)
                || builder.currentElement() != format.getElements().get(0)) return null;
        if (!EMBEDDIUM && !OCULUS && !OTHER_SHADER_STACK)
            return format == DefaultVertexFormat.NEW_ENTITY && format.getVertexSize() == STRIDE ? builder : null;
        if (optionalWriter) {
            try {
                if (EmbeddiumWriter.accepts(builder, format)) return builder;
            } catch (LinkageError | RuntimeException unavailable) {
                optionalWriter = false;
                LogUtils.getLogger().debug("Dragon vertex writer unavailable; using the vertex consumer", unavailable);
            }
        }
        return null;
    }

    static int color(float red, float green, float blue, float alpha) {
        return ((int)(red * 255) & 255) | (((int)(green * 255) & 255) << 8)
                | (((int)(blue * 255) & 255) << 16) | (((int)(alpha * 255) & 255) << 24);
    }

    static int normal(float x, float y, float z) {
        return (BufferVertexConsumer.normalIntValue(x) & 255)
                | ((BufferVertexConsumer.normalIntValue(y) & 255) << 8)
                | ((BufferVertexConsumer.normalIntValue(z) & 255) << 16);
    }

    static void vertex(BufferBuilder builder, float x, float y, float z, float u, float v,
            int color, int overlay, int light, int normal) {
        if (!DATA.hasRemaining()) flush(builder);
        DATA.putFloat(x).putFloat(y).putFloat(z).putInt(color).putFloat(u).putFloat(v)
                .putInt(overlay).putInt(light).putInt(normal);
    }

    static void flush(BufferBuilder builder) {
        if (DATA.position() == 0) return;
        if (EMBEDDIUM) EmbeddiumWriter.push(builder, DATA);
        else builder.putBulkData(DATA.flip());
        DATA.clear();
    }

    /** Load optional rendering APIs only when the corresponding mods are available. */
    private static final class EmbeddiumWriter {
        private static final net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatDescription SOURCE =
                net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatRegistry.instance().get(DefaultVertexFormat.NEW_ENTITY);

        private static boolean accepts(BufferBuilder builder, VertexFormat format) {
            var writer = net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter.tryOf(builder);
            return SOURCE.stride() == STRIDE && writer != null
                    && (format == DefaultVertexFormat.NEW_ENTITY || OCULUS && OculusFormat.accepts(builder, format));
        }

        private static void push(BufferBuilder builder, ByteBuffer data) {
            try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
                ((net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter) builder)
                        .push(stack, org.lwjgl.system.MemoryUtil.memAddress0(data), data.position() / STRIDE, SOURCE);
            }
        }
    }

    private static final class OculusFormat {
        private static final VertexFormat ENTITY = net.irisshaders.iris.vertices.IrisVertexFormats.ENTITY;

        private static boolean accepts(BufferBuilder builder, VertexFormat format) {
            if (format != ENTITY || !((Object) builder instanceof net.irisshaders.iris.vertices.IrisExtendedBufferBuilder extended)
                    || extended.iris$vertexCount() != 0) return false;
            var registry = net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatRegistry.instance();
            // The registered serializer supplies shader entity IDs, tangents and midpoint UVs for complete quads.
            return net.caffeinemc.mods.sodium.api.vertex.serializer.VertexSerializerRegistry.instance()
                    .get(EmbeddiumWriter.SOURCE, registry.get(ENTITY))
                    instanceof net.irisshaders.iris.compat.sodium.impl.vertex_format.ModelToEntityVertexSerializer;
        }
    }
}
