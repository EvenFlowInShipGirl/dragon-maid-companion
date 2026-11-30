package com.example.dragonmaid.client;

import com.example.dragonmaid.item.ServiceDragonArmorItem;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** IAF-compatible pixel blending with explicit ownership of every decoded image. */
final class ManagedLayeredTexture extends AbstractTexture {
    record Layer(ResourceLocation texture, int color) {}

    private final List<Layer> layers;
    private PendingImage pending;
    private boolean closed;

    ManagedLayeredTexture(List<Layer> layers) {
        if (layers.isEmpty()) throw new IllegalArgumentException("A layered texture needs a base image");
        this.layers = List.copyOf(layers);
    }

    @Override public void load(ResourceManager resources) throws IOException {
        PendingImage next = new PendingImage(compose(resources));
        PendingImage previous;
        synchronized (this) {
            if (closed) {
                next.close();
                throw new IOException("Service layered texture already closed");
            }
            previous = pending;
            pending = next;
        }
        if (previous != null) previous.close();
        try {
            if (RenderSystem.isOnRenderThreadOrInit()) upload(next);
            else RenderSystem.recordRenderCall(() -> upload(next));
        } catch (RuntimeException | Error error) {
            synchronized (this) {
                if (pending == next) pending = null;
            }
            next.close();
            throw error;
        }
    }

    private NativeImage compose(ResourceManager resources) throws IOException {
        NativeImage base = readLayer(resources, layers.get(0));
        boolean complete = false;
        try {
            for (int layer = 1; layer < layers.size(); layer++) {
                try (NativeImage overlay = readLayer(resources, layers.get(layer))) {
                    // Preserve IAF's order, clipping and NativeImage.blendPixel behavior.
                    for (int y = 0; y < Math.min(overlay.getHeight(), base.getHeight()); y++)
                        for (int x = 0; x < Math.min(overlay.getWidth(), base.getWidth()); x++)
                            base.blendPixel(x, y, overlay.getPixelRGBA(x, y));
                }
            }
            complete = true;
            return base;
        } finally {
            if (!complete) base.close();
        }
    }

    private static NativeImage readLayer(ResourceManager resources, Layer layer) throws IOException {
        NativeImage image = null;
        try (var stream = resources.getResourceOrThrow(layer.texture()).open()) {
            image = NativeImage.read(stream);
            if (layer.color() != ServiceDragonArmorItem.UNDYED_COLOR) tintCloth(image, layer.color());
        } catch (IOException | RuntimeException | Error error) {
            // A stream.close failure after a successful decode must not lose its image.
            if (image != null) image.close();
            throw error;
        }
        return image;
    }

    private static void tintCloth(NativeImage image, int color) {
        int dyeRed = color >> 16 & 255;
        int dyeGreen = color >> 8 & 255;
        int dyeBlue = color & 255;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getPixelRGBA(x, y);
                int alpha = pixel >>> 24;
                int red = pixel & 255;
                int green = pixel >> 8 & 255;
                int blue = pixel >> 16 & 255;
                // The shipped maid armor palettes separate light fabric from dark trim.
                if (alpha == 0 || Math.min(red, Math.min(green, blue)) < 112) continue;
                int dyedRed = red * dyeRed / 255;
                int dyedGreen = green * dyeGreen / 255;
                int dyedBlue = blue * dyeBlue / 255;
                image.setPixelRGBA(x, y, alpha << 24 | dyedBlue << 16 | dyedGreen << 8 | dyedRed);
            }
        }
    }

    private void upload(PendingImage next) {
        NativeImage image = next.take();
        if (image == null) return; // Canceled before the queued render call ran.
        synchronized (this) {
            try {
                if (closed || pending != next) return;
                pending = null;
                RenderSystem.assertOnRenderThreadOrInit();
                TextureUtil.prepareImage(getId(), image.getWidth(), image.getHeight());
                // This call is already on the render thread. Ownership stays here, so
                // NativeImage must not also close itself in its upload finally block.
                image.upload(0, 0, 0, false);
            } finally {
                image.close();
            }
        }
    }

    @Override public void close() {
        PendingImage canceled;
        synchronized (this) {
            closed = true;
            canceled = pending;
            pending = null;
        }
        if (canceled != null) canceled.close();
        // TextureManager owns releaseId, including after any in-progress upload completes.
    }

    private static final class PendingImage {
        private NativeImage image;
        PendingImage(NativeImage image) { this.image = image; }
        synchronized NativeImage take() {
            NativeImage result = image;
            image = null;
            return result;
        }
        void close() {
            NativeImage owned = take();
            if (owned != null) owned.close();
        }
    }
}
