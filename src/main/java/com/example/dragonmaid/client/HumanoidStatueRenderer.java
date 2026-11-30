package com.example.dragonmaid.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityStoneStatue;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Draws only humanoid dragon statues; the statue retains its native identity and collision box. */
public final class HumanoidStatueRenderer {
    // The delivered ice fins intentionally have one plane. Stone must draw both sides as the living model does.
    private static final ResourceLocation STONE = new ResourceLocation("minecraft", "textures/block/stone.png");
    private static final ResourceLocation[] CRACKS = new ResourceLocation[10];
    private record Cached(CompoundTag source, EntityDragonBase dragon) {}
    private static final Map<EntityStoneStatue, Cached> CACHE = new WeakHashMap<>();

    private HumanoidStatueRenderer() {}

    public static void clear() {
        CACHE.clear();
        HumanoidStatueMaterials.clear();
    }

    public static boolean render(EntityStoneStatue statue, float yaw, float partial, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        CompoundTag source = statue.getTrappedTag();
        if (!source.getCompound("DragonMaid").getBoolean("Humanoid")
                || !(statue.getTrappedEntityType() == IafEntityRegistry.FIRE_DRAGON.get()
                || statue.getTrappedEntityType() == IafEntityRegistry.ICE_DRAGON.get()
                || statue.getTrappedEntityType() == IafEntityRegistry.LIGHTNING_DRAGON.get())) return false;
        if (ClientRegistration.dragonRenderers.isEmpty()) return true;
        Cached cached = CACHE.get(statue);
        if (cached == null || cached.source() != source) {
            EntityDragonBase dragon = null;
            try {
                dragon = (EntityDragonBase) statue.getTrappedEntityType().create(statue.level());
                if (dragon != null) {
                    dragon.load(source.copy());
                    dragon.setInvisible(false);
                    dragon.setNoAi(true);
                    dragon.setNoGravity(true);
                }
            } catch (RuntimeException ex) {
                LogUtils.getLogger().warn("Could not read humanoid statue {}", statue.getUUID(), ex);
                dragon = null;
            }
            cached = new Cached(source, dragon);
            CACHE.put(statue, cached);
        }
        if (cached.dragon() == null) return true;
        EntityDragonBase dragon = cached.dragon();
        dragon.setPos(statue.position());
        var renderer = ClientRegistration.dragonRenderers.get(FemaleDragonAssets.of(dragon))
                [FemaleDragonAssets.stageIndex(com.example.dragonmaid.accessory.MiniatureForm.humanoidModelStage(dragon))];
        float bodyYaw = Mth.rotLerp(partial, statue.yRotO, statue.getYRot());
        try {
            renderer.renderStatue(dragon, bodyYaw, pose, buffers, light, STONE);
            if (statue.getCrackAmount() > 0) {
                int crack = Mth.clamp(statue.getCrackAmount() - 1, 0, 9);
                if (CRACKS[crack] == null) CRACKS[crack] =
                        new ResourceLocation("minecraft", "textures/block/destroy_stage_" + crack + ".png");
                renderer.renderStatue(dragon, bodyYaw, pose, buffers, light, CRACKS[crack]);
            }
        } catch (RuntimeException ex) {
            // Do not fall back to the giant native dragon when a model/optional equipment cannot be read.
            CACHE.put(statue, new Cached(source, null));
            LogUtils.getLogger().warn("Could not draw humanoid statue {}", statue.getUUID(), ex);
        }
        return true;
    }
}
