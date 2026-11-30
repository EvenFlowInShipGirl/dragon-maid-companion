package com.example.dragonmaid.client;

import com.example.dragonmaid.mixin.client.StatueCompositeRenderTypeAccessor;
import com.example.dragonmaid.mixin.client.StatueCompositeStateAccessor;
import com.example.dragonmaid.mixin.client.StatueTextureStateInvoker;
import com.github.alexthe666.iceandfire.client.render.IafRenderType;
import com.google.common.hash.Hashing;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Runtime stone materials preserve the holes in the delivered skin and equipment textures. */
public final class HumanoidStatueMaterials {
    private static final int CAPACITY = 96;
    private record Key(ResourceLocation source, ResourceLocation material, long generation) {}
    private record Material(ResourceLocation runtimeTexture, RenderType renderType) {}
    private static final Map<Key, Material> CACHE = new LinkedHashMap<>(16, .75F, true);
    private static final Map<Key, Material> RETIRED = new LinkedHashMap<>();
    private static final Map<RenderType, Optional<ResourceLocation>> SOURCES = new LinkedHashMap<>(16, .75F, true);
    private static final Map<ResourceLocation, RenderType> PLAIN = new LinkedHashMap<>(16, .75F, true);
    private static long generation;
    private static boolean renderingFrame;

    private HumanoidStatueMaterials() {}

    /** Every body or equipment request retains its own source alpha while sharing the selected material. */
    public static MultiBufferSource wrap(MultiBufferSource buffers, ResourceLocation material) {
        return requested -> buffers.getBuffer(requested instanceof ContinuousWingRenderType wing
                ? ContinuousWingRenderType.of(resolve(wing.original, material)) : resolve(requested, material));
    }

    public static void beginFrame() { renderingFrame = true; }

    public static void endFrame() {
        renderingFrame = false;
        releaseRetired();
    }

    /** Called by the existing world/reload lifecycle; owns every runtime texture it releases. */
    public static void clear() {
        if (!RenderSystem.isOnRenderThreadOrInit()) {
            RenderSystem.recordRenderCall(HumanoidStatueMaterials::clear);
            return;
        }
        RETIRED.putAll(CACHE);
        CACHE.clear();
        SOURCES.clear();
        PLAIN.clear();
        generation++;
        if (!renderingFrame) releaseRetired();
    }

    private static RenderType resolve(RenderType requested, ResourceLocation material) {
        RenderSystem.assertOnRenderThreadOrInit();
        Optional<ResourceLocation> source = SOURCES.get(requested);
        if (source == null) {
            source = sourceTexture(requested);
            SOURCES.put(requested, source);
            trim(SOURCES);
        }
        if (source.isEmpty()) return plain(material);
        Key key = new Key(source.get(), material, generation);
        Material found = CACHE.get(key);
        if (found != null) return found.renderType();
        // An earlier statue may have queued the same material before this frame's LRU eviction.
        found = RETIRED.remove(key);
        if (found == null) found = compose(key);
        CACHE.put(key, found);
        while (CACHE.size() > CAPACITY) {
            var oldest = CACHE.entrySet().iterator();
            var entry = oldest.next();
            oldest.remove();
            RETIRED.put(entry.getKey(), entry.getValue());
        }
        return found.renderType();
    }

    private static Optional<ResourceLocation> sourceTexture(RenderType requested) {
        if (!(requested instanceof StatueCompositeRenderTypeAccessor composite)) return Optional.empty();
        try {
            var state = (StatueCompositeStateAccessor) (Object) composite.dragonmaid$statueCompositeState();
            var texture = (StatueTextureStateInvoker) (Object) state.dragonmaid$statueTextureState();
            return texture.dragonmaid$statueCutoutTexture();
        } catch (RuntimeException ex) {
            // Third-party custom render types may not expose a readable resource texture.
            return Optional.empty();
        }
    }

    private static Material compose(Key key) {
        NativeImage result = null;
        DynamicTexture texture = null;
        try (NativeImage source = read(key.source()); NativeImage material = read(key.material())) {
            result = new NativeImage(source.getWidth(), source.getHeight(), false);
            for (int y = 0; y < result.getHeight(); y++) {
                for (int x = 0; x < result.getWidth(); x++) {
                    int surface = material.getPixelRGBA(x % material.getWidth(), y % material.getHeight());
                    int alpha = (source.getPixelRGBA(x, y) >>> 24) * (surface >>> 24) / 255;
                    result.setPixelRGBA(x, y, (surface & 0x00ffffff) | (alpha << 24));
                }
            }
            String digest = Hashing.sha256().hashString(key.source() + "\n" + key.material(), StandardCharsets.UTF_8).toString();
            ResourceLocation runtime = new ResourceLocation("dragonmaid", "statue_material/"
                    + Long.toUnsignedString(key.generation(), 16) + "/" + digest);
            RenderType renderType = materialType(runtime, key.material());
            texture = new DynamicTexture(result);
            result = null; // DynamicTexture owns the pixels from this point.
            Minecraft.getInstance().getTextureManager().register(runtime, texture);
            texture = null; // TextureManager owns it after successful registration.
            return new Material(runtime, renderType);
        } catch (IOException | RuntimeException ex) {
            // Atlas/dynamic-only sources have no PNG resource. Keep the plain stone material for them.
            return new Material(null, plain(key.material()));
        } finally {
            if (texture != null) texture.close();
            if (result != null) result.close();
        }
    }

    private static NativeImage read(ResourceLocation location) throws IOException {
        NativeImage image = null;
        try (var input = Minecraft.getInstance().getResourceManager().getResourceOrThrow(location).open()) {
            image = NativeImage.read(input);
            return image;
        } catch (IOException | RuntimeException ex) {
            if (image != null) image.close();
            throw ex;
        }
    }

    private static RenderType plain(ResourceLocation material) {
        RenderType found = PLAIN.get(material);
        if (found == null) {
            found = materialType(material, material);
            PLAIN.put(material, found);
            trim(PLAIN);
        }
        return found;
    }

    private static RenderType materialType(ResourceLocation texture, ResourceLocation material) {
        return material.getPath().contains("destroy_stage_")
                ? IafRenderType.getStoneCrackRenderType(texture) : RenderType.entityCutoutNoCull(texture);
    }

    private static void releaseRetired() {
        if (!RenderSystem.isOnRenderThreadOrInit()) {
            RenderSystem.recordRenderCall(HumanoidStatueMaterials::releaseRetired);
            return;
        }
        for (Material entry : RETIRED.values()) {
            if (entry.runtimeTexture() != null)
                Minecraft.getInstance().getTextureManager().release(entry.runtimeTexture());
        }
        RETIRED.clear();
    }

    private static <K, V> void trim(Map<K, V> cache) {
        while (cache.size() > CAPACITY) {
            var oldest = cache.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
    }
}
