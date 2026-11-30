package com.example.dragonmaid.client;

import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.network.FeedingEffectMessage;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;

/** Event-driven: no tick listener, entity scan, animation evaluation or persistent bone tracking. */
public final class ClientMouthEffects {
    private record Meal(Item item, long expires) {}
    // Values must not retain their weak entity keys or a level. Invisible/offscreen queues stay bounded.
    private static final Map<EntityDragonBase, ArrayDeque<Meal>> MEALS = new WeakHashMap<>();
    private static final Map<EntityDragonBase, Vec3> LIGHTNING = new WeakHashMap<>();
    private record Mouth(Vec3 position, long tick) {}
    private static final Map<EntityDragonBase, Mouth> WATER_MOUTHS = new WeakHashMap<>();
    private static final Map<EntityDragonBase, Long> FORGE_BRIDGES = new WeakHashMap<>();
    private ClientMouthEffects() {}

    public static boolean isGuiPreview() {
        // The world still renders in perspective behind open menus. HUD portraits use the GUI projection too.
        return RenderSystem.getVertexSorting() == VertexSorting.ORTHOGRAPHIC_Z;
    }

    public static void receive(FeedingEffectMessage message) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(message.dimension())
                || !(level.getEntity(message.entityId()) instanceof EntityDragonBase dragon)
                || !dragon.getUUID().equals(message.uuid()) || !DragonForms.isHumanoid(dragon)) return;
        Item item = Item.byId(message.itemId());
        if (item == Items.AIR) return;
        var meals = MEALS.computeIfAbsent(dragon, key -> new ArrayDeque<>());
        while (meals.size() >= 8) meals.removeFirst();
        meals.addLast(new Meal(item, level.getGameTime() + 10));
    }

    /** Called once by the existing render pass; idle entities only do cheap flag/map checks. */
    static Matrix4f begin(EntityDragonBase dragon, PoseStack pose) {
        if (isGuiPreview()) return null;
        LIGHTNING.remove(dragon);
        WATER_MOUTHS.remove(dragon);
        var meals = MEALS.get(dragon);
        if (meals != null) {
            meals.removeIf(meal -> meal.expires < dragon.level().getGameTime());
            if (meals.isEmpty()) MEALS.remove(dragon);
        }
        return MEALS.containsKey(dragon) || dragon instanceof EntityLightningDragon lightning && lightning.hasLightningTarget()
                || waterBreath(dragon)
                ? new Matrix4f(pose.last().pose()).invert() : null;
    }

    private static boolean waterBreath(EntityDragonBase dragon) {
        int action = DragonForms.state(dragon).dragonmaid$getAction();
        return Minecraft.getInstance().screen == null && dragon.level() == Minecraft.getInstance().level
                && !dragon.isInvisible() && dragon instanceof EntityIceDragon && DragonForms.isHumanoid(dragon)
                && com.example.dragonmaid.data.HumanoidWater.submerged(dragon) && !dragon.onGround()
                && (action == 2 || action == 3 || action == com.example.dragonmaid.compat.HumanoidForge.ACTION);
    }

    static Vec3 waterMouth(EntityDragonBase dragon) {
        var mouth = WATER_MOUTHS.get(dragon);
        long now = dragon.level().getGameTime();
        return waterBreath(dragon) && mouth != null && now >= mouth.tick() && now - mouth.tick() <= 2
                ? mouth.position() : null;
    }

    /** Cancel the camera/entity render transform before converting a mouth point to a world offset. */
    static Vec3 offset(Matrix4fc inverse, Matrix4fc headPose, float x, float y, float z) {
        Vector3f point = new Matrix4f(inverse).mul(headPose).transformPosition(new Vector3f(x, y, z));
        return new Vec3(point.x, point.y, point.z);
    }

    static void capture(EntityDragonBase dragon, Matrix4fc inverse, PoseStack headPose,
            float x, float y, float z, float partial) {
        Vec3 offset = offset(inverse, headPose.last().pose(), x, y, z);
        if (waterBreath(dragon)) {
            Vec3 mouth = dragon.getPosition(partial).add(offset);
            long tick = dragon.level().getGameTime();
            WATER_MOUTHS.put(dragon, new Mouth(mouth, tick));
            if (DragonForms.state(dragon).dragonmaid$getAction() == com.example.dragonmaid.compat.HumanoidForge.ACTION
                    && !Long.valueOf(tick).equals(FORGE_BRIDGES.get(dragon))) {
                FORGE_BRIDGES.put(dragon, tick);
                ClientBreathWaves.bridge((net.minecraft.client.multiplayer.ClientLevel) dragon.level(), mouth,
                        com.example.dragonmaid.data.HumanoidWater.breathOrigin(dragon));
            }
        }
        if (dragon instanceof EntityLightningDragon lightning && lightning.hasLightningTarget()) {
            // IAF subtracts the non-interpolated entity position from the render stack itself.
            LIGHTNING.put(dragon, dragon.position().add(offset));
        }
        var meals = MEALS.remove(dragon);
        if (meals == null) return;
        Vec3 mouth = dragon.getPosition(partial).add(offset);
        var random = dragon.getRandom();
        for (Meal meal : meals) {
            if (meal.expires < dragon.level().getGameTime()) continue;
            var particle = new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(meal.item));
            for (int i = 0; i < 15; i++) dragon.level().addParticle(particle, mouth.x, mouth.y, mouth.z,
                    random.nextGaussian() * 0.07, random.nextGaussian() * 0.07, random.nextGaussian() * 0.07);
        }
    }

    public static Vec3 lightningStart(EntityLightningDragon dragon) {
        Vec3 mouth = LIGHTNING.remove(dragon); // Only the immediately preceding model render may supply this bolt.
        if (!DragonForms.isHumanoid(dragon)) return dragon.getHeadPosition();
        return mouth != null ? mouth : dragon.getEyePosition().add(dragon.getLookAngle().scale(0.25 * DragonForms.modelScale(dragon)));
    }
}
