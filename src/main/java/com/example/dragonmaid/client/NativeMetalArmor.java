package com.example.dragonmaid.client;

import com.github.alexthe666.iceandfire.client.model.armor.ModelCopperArmor;
import com.github.alexthe666.iceandfire.client.model.armor.ModelSilverArmor;
import com.github.alexthe666.iceandfire.item.ItemDragonArmor;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.resources.ResourceLocation;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.item.ItemStack;

/** Uses IAF's actual metal armor geometry, including helmet and robe children. */
enum NativeMetalArmor {
    SILVER("silver"), COPPER("copper");
    private final ResourceLocation outerTexture, innerTexture;
    NativeMetalArmor(String material) {
        outerTexture = new ResourceLocation("iceandfire", "textures/models/armor/armor_" + material + "_metal_layer_1.png");
        innerTexture = new ResourceLocation("iceandfire", "textures/models/armor/armor_" + material + "_metal_layer_2.png");
    }
    static NativeMetalArmor of(ItemStack stack) {
        if (!(stack.getItem() instanceof ItemDragonArmor armor)) return null;
        return switch (armor.type) { case SILVER -> SILVER; case COPPER -> COPPER; default -> null; };
    }
    ResourceLocation texture(int slot) { return slot == 4 ? innerTexture : outerTexture; }
    ResourceLocation texture(int slot, String bone) {
        return slot == 4 && LegArmorMesh.textureLayer(bone) == 1 ? outerTexture : texture(slot);
    }
    HumanoidModel<EntityDragonBase> model(boolean inner) {
        // Same offsets as IAF ArmorModelBase. Bake an owned instance; IAF constructors share static parts.
        var deformation = new CubeDeformation(inner ? .38F : .45F);
        var mesh = this == SILVER ? ModelSilverArmor.createMesh(deformation, 0) : ModelCopperArmor.createMesh(deformation, 0);
        return new HumanoidModel<>(LayerDefinition.create(mesh, 64, 64).bakeRoot());
    }
}
