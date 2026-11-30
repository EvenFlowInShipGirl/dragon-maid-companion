package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.BladeCombat;
import com.example.dragonmaid.combat.SpecialWeapons;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.loading.object.BakedAnimations;

public final class PlayerKatanaPose {
    private static final float WINDUP_TICKS = 7;
    private static final float DRAW_BLEND_TICKS = 3;
    private static final float RECOVERY_BLEND_TICKS = 6;
    static final ResourceLocation DRAGON_KATANA = new ResourceLocation(DragonMaid.MODID,
            "animations/combat/lightning/dragon_katana.animation.json");
    private static final Map<AbstractClientPlayer, Draw> DRAWS = new WeakHashMap<>();
    private static BakedAnimations source;
    private static DrawClip release;
    private static DrawClip recover;

    private PlayerKatanaPose() {}

    public static void startDraw(int entityId, UUID uuid) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(entityId) instanceof AbstractClientPlayer player
                && player.getUUID().equals(uuid) && SpecialWeapons.isKatana(player.getMainHandItem())) {
            DRAWS.put(player, new Draw(player.tickCount, player.getMainHandItem().getItem(), player.getInventory().selected));
        }
    }

    public static void apply(PlayerModel<?> model, AbstractClientPlayer player, float ageInTicks, float headPitch) {
        PlayerKatanaGrip.clear();
        var stack = player.getMainHandItem();
        if (!player.isAlive() || player.isSpectator() || !SpecialWeapons.isKatana(stack)) {
            DRAWS.remove(player);
            return;
        }

        boolean charging = player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND
                && SpecialWeapons.isKatana(player.getUseItem());
        boolean rightHanded = player.getMainArm() == HumanoidArm.RIGHT;
        float mirror = rightHanded ? 1 : -1;
        ModelPart mainArm = rightHanded ? model.rightArm : model.leftArm;
        ModelPart supportArm = rightHanded ? model.leftArm : model.rightArm;
        Draw draw = DRAWS.get(player);
        if (draw != null) {
            float elapsed = Math.max(0, ageInTicks - draw.startTick);
            if (stack.is(draw.item) && player.getInventory().selected == draw.slot
                    && !(charging && elapsed >= BladeCombat.DRAW_RECOVERY_TICKS)
                    && draw(model, player, mainArm, supportArm, mirror, elapsed, headPitch)) {
                copyOverlays(model);
                return;
            }
            DRAWS.remove(player);
        }

        if (!charging) {
            PlayerKatanaGrip.hold(model, player, mainArm, supportArm);
            copyOverlays(model);
            return;
        }
        float ticks = player.getTicksUsingItem() + Mth.clamp(ageInTicks - player.tickCount, 0, 1);
        float weight = ease(ticks / WINDUP_TICKS);
        ready(model, mirror, weight);
        PlayerKatanaGrip.charge(model, player, mainArm, supportArm, weight);
        copyOverlays(model);
    }

    private static boolean draw(PlayerModel<?> model, AbstractClientPlayer player, ModelPart mainArm, ModelPart supportArm,
            float mirror, float elapsed, float headPitch) {
        var animations = GeckoLibCache.getBakedAnimations().get(DRAGON_KATANA);
        if (source != animations) {
            source = animations;
            release = DrawClip.from(animations, "katana_release");
            recover = DrawClip.from(animations, "katana_recover");
        }
        if (release == null) return false;

        double cutEnd = release.length;
        double finish = cutEnd + (recover == null ? 0 : recover.length);
        if (elapsed >= finish) return false;
        if (elapsed < DRAW_BLEND_TICKS) ready(model, mirror, 1);
        float weight = ease(elapsed / DRAW_BLEND_TICKS)
                * ease((float)(finish - elapsed) / RECOVERY_BLEND_TICKS);
        float aim = aimPitch(headPitch);
        if (elapsed < cutEnd) release.apply(model, mainArm, supportArm, mirror, elapsed, weight, aim);
        else recover.apply(model, mainArm, supportArm, mirror, elapsed - cutEnd, weight, aim);
        PlayerKatanaGrip.draw(model, player, mainArm, supportArm, elapsed, (float)cutEnd, (float)finish, aim);
        return true;
    }

    private static void ready(PlayerModel<?> model, float mirror, float weight) {
        model.body.yRot -= mirror * .50F * weight;
    }

    private static float aimPitch(float degrees) {
        return Mth.clamp(degrees * Mth.DEG_TO_RAD, -.9F, .9F);
    }

    static float ease(float time) {
        float t = Mth.clamp(time, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void copyOverlays(PlayerModel<?> model) {
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.jacket.copyFrom(model.body);
    }

    private record Draw(int startTick, Item item, int slot) {}

    private static final class DrawClip {
        private final BoneAnimation root, waist, body;
        private final ArmTrack right, left;
        private final double length;
        private final Quaternionf torso = new Quaternionf();
        private final Quaternionf sample = new Quaternionf();
        private final Quaternionf blended = new Quaternionf();
        private final Quaternionf arm = new Quaternionf();
        private final Vector3f hand = new Vector3f();
        private final Vector3f forearm = new Vector3f();
        private final float[] angles = new float[3];

        private DrawClip(Animation clip, Map<String, BoneAnimation> bones) {
            length = clip.length();
            root = bones.get("Root");
            waist = bones.get("Waist");
            body = bones.get("Body");
            right = new ArmTrack(bones.get("Right Arm"), bones.get("arm_lower_right"), bones.get("hand_right"));
            left = new ArmTrack(bones.get("Left Arm"), bones.get("arm_lower_left"), bones.get("hand_left"));
        }

        static DrawClip from(BakedAnimations animations, String clipName) {
            if (animations == null) return null;
            Animation clip = animations.getAnimation("animation.dragon_special." + clipName);
            if (clip == null || clip.length() <= 0) return null;
            var bones = new HashMap<String, BoneAnimation>();
            for (BoneAnimation bone : clip.boneAnimations()) bones.put(bone.boneName(), bone);
            return new DrawClip(clip, bones);
        }

        void apply(PlayerModel<?> model, ModelPart mainArm, ModelPart supportArm, float mirror,
                double ticks, float weight, float aim) {
            torso.set(rotation(root, ticks)).mul(rotation(waist, ticks));
            arm.set(torso).mul(rotation(body, ticks));
            blendRotation(model.body, arm, mirror, weight);
            // Vanilla does not reset the torso's roll between players drawn with this model.
            model.body.xRot = angles[0];
            model.body.yRot = angles[1];
            applyArm(mainArm, right, mirror, ticks, weight, aim);
            applyArm(supportArm, left, mirror, ticks, weight, aim * .3F);
        }

        private void applyArm(ModelPart part, ArmTrack track, float mirror, double ticks, float weight, float aim) {
            arm.set(torso).mul(rotation(track.upper, ticks));
            arm.transform(hand.set(0, 4, 0));
            arm.mul(rotation(track.lower, ticks)).transform(forearm.set(0, 6, 0));
            // Aim the player's single arm segment toward the authored wrist and retain the grip's twist.
            arm.mul(rotation(track.hand, ticks));
            hand.add(forearm);
            arm.transform(forearm.set(0, 1, 0));
            sample.rotationTo(forearm, hand).mul(arm).rotateLocalX(aim);
            blendRotation(part, sample, mirror, weight);
            part.xRot = angles[0];
            part.yRot = angles[1];
            part.zRot = angles[2];
        }

        private Quaternionf rotation(BoneAnimation track, double ticks) {
            return track == null ? sample.identity() : SharedAnimationPose.vanillaRotation(track, ticks, sample);
        }

        private void blendRotation(ModelPart part, Quaternionf target, float mirror, float weight) {
            target.y *= mirror;
            target.z *= mirror;
            blended.rotationZYX(part.zRot, part.yRot, part.xRot).slerp(target, weight);
            SharedAnimationPose.writeRotation(blended, angles, 0);
        }
    }

    private record ArmTrack(BoneAnimation upper, BoneAnimation lower, BoneAnimation hand) {}
}
