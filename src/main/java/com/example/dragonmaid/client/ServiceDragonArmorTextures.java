package com.example.dragonmaid.client;

import com.example.dragonmaid.client.ManagedLayeredTexture.Layer;
import com.example.dragonmaid.item.ServiceDragonArmorItem;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.enums.EnumDragonTextures;
import com.google.common.hash.Hashing;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Client appearance is independent of the SILVER ordinal used by IAF's attributes. */
public final class ServiceDragonArmorTextures {
    private static final EquipmentSlot[] SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    // Retain up to 96 combinations across frames; pending frame releases may exceed this.
    private static final int CACHE_CAPACITY = 96;
    private static final long IDLE_NANOS = TimeUnit.SECONDS.toNanos(120);
    private static final long MAINTENANCE_NANOS = TimeUnit.SECONDS.toNanos(1);
    // A renderer may already have queued geometry using a retired texture this frame.
    // Keep it registered until the frame's buffers have been submitted.
    private static final Set<ResourceLocation> RETIRED = new LinkedHashSet<>();
    private static final IdleResourceCache<List<Layer>, ResourceLocation> CACHE =
            new IdleResourceCache<>(CACHE_CAPACITY, IDLE_NANOS, RETIRED::add);
    private static long nextMaintenance;
    private static long generation;
    private static boolean renderingFrame;

    private ServiceDragonArmorTextures() {}

    public static boolean hasCustomArmor(EntityDragonBase dragon) {
        if (dragon.dragonInventory == null) return false;
        for (EquipmentSlot slot : SLOTS) {
            if (ServiceDragonArmorItem.styleOf(dragon.getItemBySlot(slot), dragon) != null) return true;
        }
        return false;
    }

    public static ResourceLocation texture(EntityDragonBase dragon) {
        RenderSystem.assertOnRenderThread();
        var layers = new ArrayList<Layer>(SLOTS.length);
        for (int i = 0; i < SLOTS.length; i++) {
            var stack = dragon.getItemBySlot(SLOTS[i]);
            var style = ServiceDragonArmorItem.styleOf(stack, dragon);
            ResourceLocation texture;
            if (style != null) {
                texture = ServiceArmorResources.of(style).dragonTexture(dragon, i + 1);
            } else {
                var armor = EnumDragonTextures.Armor.getArmorForDragon(dragon, SLOTS[i]);
                texture = dragon instanceof EntityIceDragon ? armor.ICETEXTURE
                        : dragon instanceof EntityLightningDragon ? armor.LIGHTNINGTEXTURE : armor.FIRETEXTURE;
            }
            layers.add(new Layer(texture, ServiceDragonArmorItem.dyeColor(stack)));
        }
        return composite(List.copyOf(layers));
    }

    static ResourceLocation dyedTexture(ResourceLocation texture, ItemStack armor) {
        int color = ServiceDragonArmorItem.dyeColor(armor);
        return color == ServiceDragonArmorItem.UNDYED_COLOR ? texture : composite(List.of(new Layer(texture, color)));
    }

    private static ResourceLocation composite(List<Layer> key) {
        RenderSystem.assertOnRenderThread();
        // A slot's color joins its texture in the key, including in mixed sets.
        return CACHE.get(key, System.nanoTime(), () -> {
            var hasher = Hashing.sha256().newHasher();
            for (Layer layer : key)
                hasher.putString(layer.texture().toString(), StandardCharsets.UTF_8).putByte((byte) 0).putInt(layer.color());
            var digest = hasher.hash();
            var location = new ResourceLocation("dragonmaid", "service_armor/composite/"
                    + Long.toUnsignedString(generation, 16) + "/" + digest);
            // Reusing a key before frame end revives its still-registered texture, rather
            // than replacing it and later accidentally releasing the replacement.
            if (!RETIRED.remove(location))
                Minecraft.getInstance().getTextureManager().register(location, new ManagedLayeredTexture(key));
            return location;
        });
    }

    static void beginFrame() { renderingFrame = true; }

    static void endFrame() {
        renderingFrame = false;
        releaseRetired();
    }

    static void tick() {
        long now = System.nanoTime();
        if (nextMaintenance != 0 && now - nextMaintenance < 0) return;
        nextMaintenance = now + MAINTENANCE_NANOS;
        // Access order is also last-use order, so stop at the first non-expired entry.
        CACHE.evictIdle(now);
        if (!renderingFrame) releaseRetired();
    }

    static void clearCache() {
        Runnable clear = () -> {
            CACHE.clear();
            // A resource reload must rebuild identical paths, rather than revive the
            // previous generation's pixels while their release waits for frame end.
            generation++;
            nextMaintenance = 0;
            if (!renderingFrame) releaseRetired();
        };
        if (RenderSystem.isOnRenderThread()) clear.run();
        else RenderSystem.recordRenderCall(clear::run);
    }

    private static void releaseRetired() {
        RenderSystem.assertOnRenderThread();
        var textures = Minecraft.getInstance().getTextureManager();
        RETIRED.forEach(textures::release);
        RETIRED.clear();
    }
}
