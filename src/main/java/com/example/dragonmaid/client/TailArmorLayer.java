package com.example.dragonmaid.client;

import com.example.dragonmaid.item.ServiceDragonArmorItem;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.enums.EnumDragonTextures;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.EquipmentSlot;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import java.util.Map;
import java.util.WeakHashMap;

/** Six independent shells use the current animated bones, including cube-local rotations. */
final class TailArmorLayer extends GeoRenderLayer<IceFemaleAnimatable> {
    private final IceFemaleRenderer parent;
    // GeoBone equality only compares names/counts and can collide across resource reloads.
    // Cube quad arrays identify the actual baked geometry; shells never retain the source cube.
    private final Map<GeoCube, GeoCube> shells = new WeakHashMap<>();

    TailArmorLayer(IceFemaleRenderer parent) { super(parent); this.parent = parent; }

    @Override public void renderForBone(PoseStack pose, IceFemaleAnimatable animatable, GeoBone bone,
            RenderType renderType, MultiBufferSource buffers, VertexConsumer vertices, float partial,
            int light, int overlay) {
        int segment = TailArmorMesh.segment(bone.getName());
        var dragon = parent.getCurrentEntity();
        if (segment < 0 || dragon.isInvisible() || dragon.dragonInventory == null
                || bone.isHidden() || bone.getCubes().isEmpty()) return;
        // FEET is Ice and Fire's tail equipment slot (inventory index 4).
        var armor = EnumDragonTextures.Armor.getArmorForDragon(dragon, EquipmentSlot.FEET);
        if (armor == EnumDragonTextures.Armor.EMPTY) return;
        if (parent.queueArmor(pose, bone, true)) return;
        try { drawArmor(pose, bone, buffers, light); }
        finally { buffers.getBuffer(renderType); }
    }

    void drawArmor(PoseStack pose, GeoBone bone, MultiBufferSource buffers, int light) {
        var dragon = parent.getCurrentEntity();
        var armor = EnumDragonTextures.Armor.getArmorForDragon(dragon, EquipmentSlot.FEET);
        int segment = TailArmorMesh.segment(bone.getName());
        var texture = dragon instanceof EntityIceDragon ? armor.ICETEXTURE
                : dragon instanceof EntityLightningDragon ? armor.LIGHTNINGTEXTURE : armor.FIRETEXTURE;
        var stack = dragon.dragonInventory.getItem(4);
        var style = ServiceDragonArmorItem.styleOf(stack);
        if (style != null)
            texture = ServiceDragonArmorTextures.dyedTexture(ServiceArmorResources.of(style).humanoidTailTexture(dragon), stack);
        GeoCube shell = shells.computeIfAbsent(bone.getCubes().get(0), key -> TailArmorMesh.bake(key, segment));
        pose.pushPose();
        try {
            parent.renderCube(pose, shell, buffers.getBuffer(RenderType.armorCutoutNoCull(texture)),
                    light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        } finally {
            pose.popPose();
        }
    }
}
