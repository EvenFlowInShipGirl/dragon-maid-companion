package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.AirTridentThrow;
import com.example.dragonmaid.combat.BladeMotion;
import com.example.dragonmaid.combat.DragonShield;
import com.example.dragonmaid.combat.HumanoidGoal;
import com.example.dragonmaid.combat.HumanoidRoar;
import com.example.dragonmaid.combat.HumanoidTailSweep;
import com.example.dragonmaid.config.DragonMaidClientConfig;
import com.example.dragonmaid.config.DragonMaidClientConfig.Appearance;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidGroundMount;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Applies the paired art pose to the normal skinned player and equipment layers. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class HumanoidRidingPose {
    static final String BEING_CARRIED = "animation.dragon_female.bridal.being_carried";
    static final String CARRY_PLAYER = "animation.dragon_female.bridal.carry_player";
    private static final float PLAYER_RENDER_SCALE = .9375F;
    // Pivots from the paired art reference, mapped to vanilla's unsplit limbs.
    private static final PartPose HELD_HEAD = new PartPose(9.830F, -2.883F, -10, 9.616F, 54.554F, 46.509F);
    private static final PartPose HELD_BODY = new PartPose(9.830F, -2.883F, -10, -55, 90, 0);
    private static final PartPose HELD_RIGHT_ARM = new PartPose(8.192F, -1.736F, -5, 87.495F, -11.818F, 107.877F);
    private static final PartPose HELD_LEFT_ARM = new PartPose(8.192F, -1.736F, -15, 129.444F, 51.453F, -169.359F);
    private static final PartPose HELD_RIGHT_LEG = new PartPose(0, 4, -8.1F, -93.563F, 85.758F, -44.961F);
    private static final PartPose HELD_LEFT_LEG = new PartPose(0, 4, -11.9F, 84.602F, 85.758F, 135.039F);
    private static final PartPose CARRIER_HEAD = new PartPose(0, -.030F, -.607F, -4.781F, 11.815F, 2.114F);
    private static final PartPose CARRIER_BODY = new PartPose(0, .231F, -2.084F, 10, 0, 0);
    private static final PartPose CARRIER_RIGHT_ARM = new PartPose(-5, 2.200F, -1.736F, -29.700F, -44.224F, -2.586F);
    private static final PartPose CARRIER_LEFT_ARM = new PartPose(5, 2.200F, -1.736F, -63.548F, 24.822F, -58.922F);

    private HumanoidRidingPose() {}

    private static EntityDragonBase mount(AbstractClientPlayer player) {
        return player.getVehicle() instanceof EntityDragonBase dragon && HumanoidGroundMount.active(dragon) ? dragon : null;
    }

    private static EntityDragonBase carriedDragon(AbstractClientPlayer player, float partial) {
        var dragon = mount(player);
        return dragon != null && appearance(dragon, partial) == Appearance.PLAYER_CARRIES_DRAGON ? dragon : null;
    }

    static Appearance appearance(EntityDragonBase dragon, float partial) {
        Appearance configured = DragonMaidClientConfig.appearance(dragon);
        if (configured == Appearance.PIGGYBACK) return configured;
        if (configured == Appearance.PLAYER_CARRIES_DRAGON
                && HumanoidFlight.phase(dragon) != HumanoidFlight.Phase.GROUND)
            return Appearance.PIGGYBACK;
        return combatPose(dragon, partial) ? Appearance.PIGGYBACK : configured;
    }

    private static boolean combatPose(EntityDragonBase dragon, float partial) {
        if (dragon.isModelDead() || dragon.isSleeping()) return false;
        int action = DragonForms.state(dragon).dragonmaid$getAction();
        if (action == 1 || action == 2 || action == 3 || action == 5 || action == HumanoidTailSweep.ACTION
                || action == AirTridentThrow.ACTION || action == HumanoidGoal.MOUNTED_DIRECT_STRIKE_ACTION
                || DragonShield.isRaised(dragon) || dragon.swinging || dragon.getAttackAnim(partial) > 0
                || HumanoidRoar.isRoaring(dragon)
                || ClientTailSweepAnimations.frame(dragon, partial) != null) return true;
        if (dragon instanceof EntityLightningDragon) {
            if (BladeMotion.frame(dragon, partial) != null) return true;
            var stages = ClientRegistration.dragonRenderers.get(FemaleDragonAssets.of(dragon));
            if (stages == null) return false;
            int stage = FemaleDragonAssets.stageIndex(com.example.dragonmaid.accessory.MiniatureForm.humanoidModelStage(dragon));
            var renderer = stages[stage];
            return ((IceFemaleModel) renderer.getGeoModel()).lightningBreathFinishing(renderer.getAnimatable(), dragon, partial);
        }
        var breath = ClientBreathAnimations.frame(dragon, partial);
        return breath != null && breath.weight() > 0;
    }

    public static Vec3 carrierEyes(AbstractClientPlayer player, float partial) {
        var dragon = carriedDragon(player, partial);
        return dragon == null ? null : dragon.getPosition(partial).add(0, player.getEyeHeight(Pose.STANDING), 0);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hideOccupiedHands(RenderHandEvent event) {
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player != null && minecraft.getCameraEntity() == player && carriedDragon(player, event.getPartialTick()) != null)
            event.setCanceled(true);
    }

    public static boolean placePlayer(AbstractClientPlayer player, PoseStack pose, float partial) {
        var dragon = mount(player);
        if (dragon == null) return false;
        var appearance = appearance(dragon, partial);
        float yaw = Mth.rotLerp(partial, dragon.yBodyRotO, dragon.yBodyRot);
        Vec3 offset = dragon.getPosition(partial).subtract(player.getPosition(partial));
        if (appearance == Appearance.PIGGYBACK) {
            offset = offset.add(Vec3.directionFromRotation(0, yaw).scale(-.42 * DragonForms.modelScale(dragon)))
                    .add(0, DragonForms.height(dragon) * .62 - .70, 0);
        }
        // LivingEntityRenderer has already pushed the model pose. Move only the
        // rendered player to the dragon's interpolated origin; the camera and seat stay put.
        pose.translate(offset.x, offset.y + (player.isCrouching() ? .125 : 0), offset.z);
        pose.mulPose(Axis.YP.rotationDegrees(180F - yaw));
        return true;
    }

    /** Saves the shared model before changing it for this third-person draw. */
    public static PlayerParts animatePlayer(PlayerModel<?> model, AbstractClientPlayer player, float partial) {
        var dragon = mount(player);
        if (dragon == null) return null;
        var previous = new PlayerParts(model);
        switch (appearance(dragon, partial)) {
            case PLAYER_CARRIES_DRAGON -> {
                CARRIER_HEAD.apply(model.head, 0, 0);
                CARRIER_BODY.apply(model.body, 0, 0);
                CARRIER_RIGHT_ARM.apply(model.rightArm, 0, 0);
                CARRIER_LEFT_ARM.apply(model.leftArm, 0, 0);
                var motion = HumanoidMotion.get(dragon);
                float step = Mth.cos((float) motion.walkTick(partial) * .34F) * .65F * motion.weight(partial);
                model.rightLeg.setPos(-1.9F, 12, 0);
                model.leftLeg.setPos(1.9F, 12, 0);
                model.rightLeg.setRotation(step, 0, .07F);
                model.leftLeg.setRotation(-step, 0, -.07F);
            }
            case DRAGON_CARRIES_PLAYER -> {
                float growth = DragonForms.modelScale(dragon) / PLAYER_RENDER_SCALE - 1;
                // Anchor the whole player at the carried waist. Scaling each joint's
                // position independently pulls the unscaled limbs away from the torso.
                float up = (HELD_RIGHT_LEG.y - 24) * growth;
                float forward = HELD_BODY.z * growth;
                HELD_HEAD.apply(model.head, up, forward);
                HELD_BODY.apply(model.body, up, forward);
                HELD_RIGHT_ARM.apply(model.rightArm, up, forward);
                HELD_LEFT_ARM.apply(model.leftArm, up, forward);
                HELD_RIGHT_LEG.apply(model.rightLeg, up, forward);
                HELD_LEFT_LEG.apply(model.leftLeg, up, forward);
            }
            case PIGGYBACK -> {
                model.rightArm.setRotation(-1.18F, -.15F, .15F);
                model.leftArm.setRotation(-1.18F, .15F, -.15F);
            }
        }
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
        return previous;
    }

    public static final class PlayerParts {
        private final ModelPart[] parts;
        private final net.minecraft.client.model.geom.PartPose[] poses;

        private PlayerParts(PlayerModel<?> model) {
            parts = new ModelPart[]{model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg,
                    model.hat, model.jacket, model.rightSleeve, model.leftSleeve, model.rightPants, model.leftPants};
            poses = new net.minecraft.client.model.geom.PartPose[parts.length];
            for (int i = 0; i < parts.length; i++) poses[i] = parts[i].storePose();
        }

        public void restore() {
            for (int i = 0; i < parts.length; i++) {
                var saved = poses[i];
                parts[i].setPos(saved.x, saved.y, saved.z);
                parts[i].setRotation(saved.xRot, saved.yRot, saved.zRot);
            }
        }
    }

    private record PartPose(float x, float y, float z, float pitch, float yaw, float roll) {
        void apply(ModelPart part, float verticalOffset, float forwardOffset) {
            part.setPos(x, y + verticalOffset, z + forwardOffset);
            part.setRotation(pitch * Mth.DEG_TO_RAD, yaw * Mth.DEG_TO_RAD, roll * Mth.DEG_TO_RAD);
        }
    }
}
