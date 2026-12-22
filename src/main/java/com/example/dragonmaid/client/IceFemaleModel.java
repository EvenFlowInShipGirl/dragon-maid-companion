package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.example.dragonmaid.data.HumanoidGroundMount;
import com.example.dragonmaid.config.DragonMaidClientConfig.Appearance;
import com.example.dragonmaid.movement.HumanoidFlight;
import com.example.dragonmaid.combat.HumanoidRoar;
import com.example.dragonmaid.combat.HumanoidIdleLook;
import com.example.dragonmaid.combat.DragonShield;
import com.example.dragonmaid.combat.BladeMotion;
import com.example.dragonmaid.combat.HumanoidGoal;
import com.example.dragonmaid.combat.HumanoidMeleeTiming;
import com.example.dragonmaid.combat.AirTridentThrow;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;
import java.util.Map;
import java.util.WeakHashMap;

/** All delivered humanoids share animation code with species/sex-specific geometry and rest clips. */
final class IceFemaleModel extends GeoModel<IceFemaleAnimatable> {
    private static final String[] CARRYING_BONES = {"Waist", "Head", "Body", "Right Arm", "Left Arm",
            "arm_lower_right", "arm_lower_left", "hand_right", "hand_left", "wing_right", "wing_tip_right",
            "wing_hand_right", "wing_left", "wing_tip_left", "wing_hand_left",
            "tail_1", "tail_2", "tail_3", "tail_4", "tail_5", "tail_6"};
    private static final ResourceLocation[] SHARED_ANIMATIONS = { asset("animations/shared/dragon_shared.idle_walk.animation.json"),
            asset("animations/shared/dragon_shared.legacy_tail.animation.json"),
            asset("animations/shared/dragon_shared.breath_followup.animation.json"),
            asset("animations/breath/fire_ice/dragon_fire_ice.breath_first.animation.json"),
            asset("animations/shared/dragon_shared.tail_sweep.animation.json"),
            asset("animations/shared/dragon_shared.rescue_giant_tail.animation.json"),
            asset("animations/shared/dragon_shared.armed_tail_spin.animation.json"),
            asset("animations/shared/dragon_shared.waterfowl_blade_tail.animation.json"),
            asset("animations/shared/dragon_lightning.wing_thrust.animation.json"),
            asset("animations/shared/dragon_shared.claw_combo.animation.json"),
            asset("animations/shared/dragon_shared.sword_combo.animation.json"),
            asset("animations/shared/dragon_shared.hover_fall_land.animation.json"),
            asset("animations/shared/dragon_shared.flight_movement.animation.json"),
            asset("animations/shared/dragon_female.bridal_poses.animation.json") };
    private static final String[] LOWER_ARMS = {"arm_lower_right", "arm_lower_left", "hand_right", "hand_left"};
    private static final String[] FLYING_CARRY_ARMS = {"Right Arm", "Left Arm", "arm_lower_right", "arm_lower_left",
            "hand_right", "hand_left"};
    private static final String[] FLYING_GUARD_BONES = {"Chest", "Right Arm", "Left Arm", "arm_lower_right", "arm_lower_left",
            "hand_right", "hand_left"};
    private static final String[] FLIGHT_DIRECTIONS = {"fly_forward", "fly_backward", "fly_left", "fly_right"};
    private static final String[] TAIL = {"tail_1", "tail_2", "tail_3", "tail_4", "tail_5", "tail_6"};
    private static final String[] BREATH_LEGS = {"Root", "Right Leg", "Left Leg", "leg_lower_right", "leg_lower_left", "foot_right", "foot_left"};
    private static final String[] WATER_BREATH_BONES = {"Waist", "Chest", "Head", "Right Arm", "Left Arm",
            "arm_lower_right", "arm_lower_left", "hand_right", "hand_left", "wing_right", "wing_tip_right", "wing_left", "wing_tip_left"};
    private static final int PLAYER_CARRY_POSE = 600, DRAGON_CARRY_POSE = 601, FLYING_CARRY_POSE = 630;
    private final FemaleDragonAssets assets;
    private final int stage;
    private final ResourceLocation[] animationFallbacks;
    private final HumanoidModel<EntityDragonBase> vanillaPose;
    private SharedAnimationPose rig;
    WardrobeWings.Rest wingRest;
    private float[] targetPose, walkPose, eyePose, legacyTailPose, legacyTailWalkPose;
    private final Map<EntityDragonBase, SharedAnimationPose.Transition> transitions = new WeakHashMap<>();
    private final Map<EntityDragonBase, BreathPoseLayer> breathLayers = new WeakHashMap<>();
    private final Map<EntityDragonBase, SitTimeline> sitting = new WeakHashMap<>();
    private final Map<EntityDragonBase, FemaleLifeTimeline> life = new WeakHashMap<>();
    private final Map<EntityDragonBase, LightningBreathTimeline> lightningBreath = new WeakHashMap<>();
    private final Map<EntityDragonBase, ForgeBreathTimeline> forgeBreath = new WeakHashMap<>();
    private record SitSupport(int tick, boolean supported) {}
    private final Map<EntityDragonBase, SitSupport> sitSupports = new WeakHashMap<>();
    private boolean heldItemsStowed;
    private boolean tridentPose;
    private boolean airTridentPose;
    private boolean airTridentReleased;
    private float tridentGripZ;

    boolean heldItemsStowed() { return heldItemsStowed; }
    void setHeldItemsStowed(boolean stowed) { heldItemsStowed = stowed; }
    boolean tridentPose() { return tridentPose; }
    boolean airTridentPose() { return airTridentPose; }
    boolean airTridentReleased() { return airTridentReleased; }
    float tridentGripZ() { return tridentGripZ; }

    boolean lightningBreathFinishing(IceFemaleAnimatable animatable, EntityDragonBase dragon, float partial) {
        var timeline = lightningBreath.get(dragon);
        return timeline != null && timeline.finishing(dragon.tickCount + partial, HumanoidMotion.get(dragon).generation(),
                getAnimation(animatable, assets.breathPrefix + ".breath_end").length());
    }

    private static boolean carryPose(int mode) {
        return mode == PLAYER_CARRY_POSE || mode == DRAGON_CARRY_POSE
                || mode >= FLYING_CARRY_POSE && mode <= FLYING_CARRY_POSE + HumanoidFlight.Phase.TOUCHDOWN.ordinal();
    }

    IceFemaleModel(EntityRendererProvider.Context context, FemaleDragonAssets assets, int stage) {
        this.assets = assets;
        this.stage = stage;
        var resources = new java.util.ArrayList<>(java.util.List.of(SHARED_ANIMATIONS));
        resources.add(assets.sitResource);
        if (assets.lifeResource != null) resources.add(assets.lifeResource);
        if (assets.breathResource != null) resources.add(assets.breathResource);
        if (assets.species.equals("ice")) {
            // The clips have the same animation ID; register exactly the current model stage.
            resources.add(asset("animations/water/dragon_ice_stage" + (3 + FemaleDragonAssets.stageIndex(stage))
                    + ".swim_tail.animation.json"));
        }
        resources.add(asset("animations/water/dragon_" + waterIdleSpecies() + ".water_idle.animation.json"));
        if (assets.species.equals("fire")) resources.add(asset("animations/combat/fire/dragon_axe.combo.animation.json"));
        if (assets.species.equals("ice")) {
            resources.add(asset("animations/combat/ice/dragon_ice.trident.animation.json"));
            resources.add(asset("animations/combat/ice/dragon_ice.trident.air.animation.json"));
        }
        if (assets.species.equals("lightning")) {
            resources.add(asset("animations/combat/lightning/dragon_longsword.animation.json"));
            resources.add(PlayerKatanaPose.DRAGON_KATANA);
        }
        animationFallbacks = resources.toArray(ResourceLocation[]::new);
        vanillaPose = HumanoidDragonRenderer.createPoseModel(context, !assets.male, false);
    }
    private BakedGeoModel checkedFinModel;

    /** Ice surface idling shares the existing upright fire-dragon water pose. */
    private String waterIdleSpecies() { return assets.species.equals("ice") ? "fire" : assets.species; }

    @Override public BakedGeoModel getBakedModel(ResourceLocation location) {
        BakedGeoModel baked = super.getBakedModel(location);
        if (assets.species.equals("ice") && location.equals(assets.model(stage)) && baked != checkedFinModel) {
            baked.getBone("tail_6").ifPresent(bone -> {
                for (GeoCube cube : bone.getCubes()) removeDuplicateFinFace(cube);
            });
            checkedFinModel = baked;
        }
        return baked;
    }

    private static void removeDuplicateFinFace(GeoCube cube) {
        if (cube.size().y() != 0 || cube.inflate() != 0 || cube.size().x() <= 0 || cube.size().z() <= 0) return;
        GeoQuad[] quads = cube.quads();
        GeoQuad up = null;
        int downIndex = -1;
        for (int i = 0; i < quads.length; i++) {
            if (quads[i] == null) continue;
            if (quads[i].direction() == Direction.UP) up = quads[i];
            if (quads[i].direction() == Direction.DOWN) downIndex = i;
        }
        if (up == null || downIndex < 0) return;
        GeoQuad down = quads[downIndex];
        if (up.vertices().length != down.vertices().length) return;
        for (GeoVertex vertex : up.vertices()) {
            boolean same = false;
            for (GeoVertex other : down.vertices()) {
                if (vertex.position().equals(other.position())
                        && Float.compare(vertex.texU(), other.texU()) == 0
                        && Float.compare(vertex.texV(), other.texV()) == 0) {
                    same = true;
                    break;
                }
            }
            if (!same) return;
        }
        // NoCull already draws both sides. A second identical face fights the first at the same depth.
        quads[downIndex] = null;
    }

    private static ResourceLocation asset(String path) { return new ResourceLocation(DragonMaid.MODID, path); }
    @Override public ResourceLocation getModelResource(IceFemaleAnimatable animatable) { return assets.model(stage); }
    @Override public ResourceLocation getTextureResource(IceFemaleAnimatable animatable) { return assets.texture(stage, 0); }
    @Override public ResourceLocation getAnimationResource(IceFemaleAnimatable animatable) { return assets.sleepResource; }
    @Override public ResourceLocation[] getAnimationResourceFallbacks(IceFemaleAnimatable animatable) { return animationFallbacks; }

    void clearWorldState() {
        heldItemsStowed = false;
        tridentPose = false;
        wingRest = null;
        airTridentPose = false;
        airTridentReleased = false;
        tridentGripZ = 0;
        transitions.clear();
        breathLayers.clear();
        sitting.clear();
        life.clear();
        lightningBreath.clear();
        forgeBreath.clear();
        sitSupports.clear();
        rig = null;
        targetPose = walkPose = eyePose = legacyTailPose = legacyTailWalkPose = null;
    }

    @Override public void setCustomAnimations(IceFemaleAnimatable animatable, long instanceId,
            AnimationState<IceFemaleAnimatable> state) {
        wingRest = null;
        tridentPose = false;
        airTridentPose = false;
        airTridentReleased = false;
        tridentGripZ = 0;
        var dragon = (EntityDragonBase) state.getData(DataTickets.ENTITY);
        boolean mounted = HumanoidGroundMount.active(dragon);
        var flight = HumanoidFlight.phase(dragon);
        boolean flightPose = flight != HumanoidFlight.Phase.GROUND;
        var bones = getAnimationProcessor().getRegisteredBones();
        if (rig == null || !rig.matches(bones)) {
            rig = new SharedAnimationPose(bones);
            targetPose = rig.buffer(); walkPose = rig.buffer();
            eyePose = rig.buffer(); legacyTailPose = rig.buffer(); legacyTailWalkPose = rig.buffer();
            transitions.clear(); // Resource reload may replace the bones and default poses.
            breathLayers.clear();
            sitting.clear();
            life.clear();
            lightningBreath.clear();
            forgeBreath.clear();
            sitSupports.clear();
        }
        var motion = HumanoidMotion.get(dragon);
        var falling = motion.falling();
        var breath = ClientBreathAnimations.frame(dragon, state.getPartialTick());
        var tailSweep = ClientTailSweepAnimations.frame(dragon, state.getPartialTick());
        double time = dragon.tickCount + state.getPartialTick();
        var injuryEnter = getAnimation(animatable, assets.sitPrefix + ".injury_enter");
        var injuryBreath = getAnimation(animatable, assets.sitPrefix + ".injury_breath");
        var dying = getAnimation(animatable, assets.sitPrefix + ".death");
        var injuryExit = getAnimation(animatable, assets.sitPrefix + ".injury_exit");
        boolean sleepPose = Boolean.TRUE.equals(state.getData(IceFemaleAnimatable.SLEEP_POSE));
        boolean waterPose = com.example.dragonmaid.data.HumanoidWater.active(dragon) || HumanoidFlight.swimsInLava(dragon);
        boolean submerged = com.example.dragonmaid.data.HumanoidWater.submerged(dragon);
        int action = DragonForms.state(dragon).dragonmaid$getAction();
        if (action == HumanoidGoal.MOUNTED_DIRECT_STRIKE_ACTION) action = 0;
        boolean airThrow = assets.species.equals("ice") && action == AirTridentThrow.ACTION;
        var blade = assets.species.equals("lightning") ? BladeMotion.frame(dragon, state.getPartialTick()) : null;
        var bladeClip = blade == null ? null : getAnimation(animatable, blade.clip());
        long worldTick = dragon.level().getGameTime();
        HumanoidMeleeTiming melee = action == 1
                ? HumanoidMeleeTiming.decode(DragonForms.state(dragon).dragonmaid$getMeleeMotion(), worldTick) : null;
        BreathTimeline.Frame forgeFrame = null;
        if (assets.breathResource == null) {
            boolean forgeInterrupt = tailSweep != null || sleepPose || dragon.isSleeping()
                    || dragon.isModelDead() || dragon.isPassenger() || action == 1 || action == 2
                    || action == 3 || action == 5 || dragon.getAttackAnim(state.getPartialTick()) > 0
                    || HumanoidRoar.isRoaring(dragon);
            forgeFrame = forgeBreath.computeIfAbsent(dragon, ignored -> new ForgeBreathTimeline()).update(time,
                    action == com.example.dragonmaid.compat.HumanoidForge.ACTION, forgeInterrupt, motion.generation());
            if (forgeFrame != null) breath = forgeFrame;
        }
        // Fire/ice forge work is an upper-body layer: the authored seated legs stay seated.
        boolean compactBreath = breath != null && (melee != null || breath.melee() && breath.weight() > 0)
                && action != com.example.dragonmaid.compat.HumanoidForge.ACTION;
        if (compactBreath && (action == 2 || action == 3)) action = 0;
        boolean seatedForge = assets.breathResource == null
                && (action == com.example.dragonmaid.compat.HumanoidForge.ACTION || forgeFrame != null);
        LightningBreathTimeline.Frame lightning = null;
        if (assets.breathResource != null) {
            boolean interrupt = bladeClip != null || DragonShield.isRaised(dragon) || compactBreath || tailSweep != null
                    || sleepPose || dragon.isSleeping() || dragon.isModelDead() || dragon.isPassenger()
                    || !waterPose && DragonForms.isSeated(dragon) && action != com.example.dragonmaid.compat.HumanoidForge.ACTION
                    || action == 1 || action == 5 || dragon.getAttackAnim(state.getPartialTick()) > 0
                    || HumanoidRoar.isRoaring(dragon);
            lightning = lightningBreath.computeIfAbsent(dragon, ignored -> new LightningBreathTimeline()).update(time,
                    action == 2 || action == 3 || action == com.example.dragonmaid.compat.HumanoidForge.ACTION,
                    interrupt, motion.generation(), getAnimation(animatable, assets.breathPrefix + ".breath_start").length(),
                    getAnimation(animatable, assets.breathPrefix + ".breath_loop").length(),
                    getAnimation(animatable, assets.breathPrefix + ".breath_end").length());
        }
        boolean lightningPose = lightning != null && lightning.active();
        boolean fallPose = falling.phase() != HumanoidFallTimeline.Phase.NONE
                && !waterPose && !lightningPose && (breath == null || breath.weight() <= 0)
                && action == 0 && dragon.getAttackAnim(state.getPartialTick()) <= 0
                && !HumanoidRoar.isRoaring(dragon) && !DragonShield.isRaised(dragon);
        var sitEnter = getAnimation(animatable, assets.sitPrefix + ".sit_enter");
        var sitLoop = getAnimation(animatable, assets.sitPrefix + ".sit");
        var sitExit = getAnimation(animatable, assets.sitPrefix + ".sit_exit");
        boolean sitInterrupted = tailSweep != null || sleepPose || dragon.isSleeping() || dragon.isModelDead()
                || dragon.hurtTime > 0 || !hasSitSupport(dragon) || dragon.isInWaterOrBubble() || dragon.isInLava()
                || dragon.isPassenger() || mounted || fallPose || flightPose || action != 0 && !seatedForge
                || dragon.getAttackAnim(state.getPartialTick()) > 0 || HumanoidRoar.isRoaring(dragon)
                || lightningPose || !seatedForge && assets.breathResource == null && breath != null && breath.weight() > 0
                || !DragonForms.isSeated(dragon) && motion.weight(1) > .1F;
        var lifeFrame = life.computeIfAbsent(dragon, ignored -> new FemaleLifeTimeline()).update(time,
                dragon.isModelDead(), com.example.dragonmaid.data.HumanoidLife.isInjured(dragon),
                dragon.modelDeadProgress < 20, motion.generation(),
                injuryEnter.length(), injuryBreath.length(), dying.length(), injuryExit.length(),
                DragonForms.isSeated(dragon) && !sitInterrupted);
        boolean recovering = lifeFrame.phase() == FemaleLifeTimeline.Phase.RECOVERING;
        var sitTimeline = sitting.computeIfAbsent(dragon, ignored -> new SitTimeline());
        if (lifeFrame.resumeSeated() || Boolean.TRUE.equals(state.getData(IceFemaleAnimatable.RESUME_SEATED))) sitTimeline.resumeLoop();
        var sit = sitTimeline.update(time,
                DragonForms.isSeated(dragon), sitInterrupted || recovering, motion.generation(),
                sitEnter.length(), sitLoop.length(), sitExit.length());
        // Match the pose actually drawn, including peaceful wake-up/stand-up transitions.
        // Combat interrupts these timelines immediately, so equipment can reappear at once.
        heldItemsStowed = sleepPose || sit.active();
        if (!sleepPose) animatable.rememberSeatedPose(dragon,
                sit.active() && sit.phase() != SitTimeline.Phase.EXIT, motion.generation());
        getBone("sleep_eyelids").ifPresent(bone -> bone.setHidden(!sleepPose && !sit.active() && !dragon.isModelDead() && !recovering));
        int mode;
        boolean locomotionEyes = false;
        if (sleepPose) {
            if(state.getController() instanceof IceFemaleAnimatable.SleepController clock)
                wingRest=clock.wings(assets.kneelingSleep());
            // GeckoLib has evaluated the sleep sequence, including its authored Root.
            // Blending from the previous final pose also fades out the procedural tail.
            rig.capture(targetPose);
            mode = 2;
        } else if (dragon.isModelDead() || recovering) {
            var clip = switch (lifeFrame.phase()) {
                case ENTER -> injuryEnter;
                case INJURED -> injuryBreath;
                case RECOVERING -> injuryExit;
                case DYING -> dying;
                default -> getAnimation(animatable, assets.sitPrefix + ".dead");
            };
            rig.sampleOnce(clip, lifeFrame.tick(), targetPose);
            mode = -100 - lifeFrame.revision();
        } else if (flightPose || airThrow) {
            if (flightPose) sampleFlight(animatable, dragon, motion, flight, state.getPartialTick(), time);
            else rig.sample(getAnimation(animatable, "animation.dragon_shared.idle"), time, targetPose);
            if (airThrow) {
                double age = AirTridentThrow.age(dragon, state.getPartialTick());
                rig.sampleOnce(getAnimation(animatable, AirTridentThrow.CLIP), age, walkPose);
                aimThrowPose(dragon, state.getPartialTick(), age, AirTridentThrow.RELEASE_TICK, walkPose);
                SharedAnimationPose.mix(targetPose, walkPose, AirTridentThrow.weight(age), targetPose);
                tridentPose = airTridentPose = true;
                airTridentReleased = age >= AirTridentThrow.RELEASE_TICK;
                tridentGripZ = TridentGrip.offset(AirTridentThrow.CLIP, age);
            } else if (mounted && bladeClip != null) {
                if (blade.loop()) rig.sample(bladeClip, blade.ticks(), walkPose);
                else rig.sampleOnce(bladeClip, blade.ticks(), walkPose);
                for (String bone : FLYING_GUARD_BONES) rig.mixBone(bone, walkPose, 1, targetPose);
            } else if (flight == HumanoidFlight.Phase.AIR) {
                float weight = breath == null ? 0 : breath.weight();
                if (lightningPose) {
                    var clip = getAnimation(animatable, assets.breathPrefix + switch (lightning.phase()) {
                        case START -> ".breath_start";
                        case LOOP -> ".breath_loop";
                        case END -> ".breath_end";
                        default -> ".breath_loop";
                    });
                    rig.sampleOnce(clip, lightning.tick(), walkPose);
                    rig.addRotationFrom("Head", "Head", walkPose, 1, targetPose);
                    weight = 1;
                } else if (weight > 0) {
                    rig.reset(walkPose);
                    breathLayers.computeIfAbsent(dragon, ignored -> new BreathPoseLayer(rig)).apply(rig,
                            getAnimation(animatable, "animation.dragon_fire_ice.breath_first"),
                            getAnimation(animatable, "animation.dragon_shared.breath_followup"), breath, time, walkPose);
                    rig.addRotationFrom("Head", "Head", walkPose, 1, targetPose);
                    rig.addRotationFrom("Waist", "Body", walkPose, .3F, targetPose);
                }
                // Flight uses the synced look angles even between attacks and during idle glances.
                if (HumanoidFlight.autonomousInAir(dragon)) weight = 1;
                if (weight > 0) {
                    EntityModelData head = state.getData(DataTickets.ENTITY_MODEL_DATA);
                    if (head != null) {
                        rig.add(targetPose, "Head", 0, head.headPitch() * Mth.DEG_TO_RAD * weight);
                        rig.add(targetPose, "Head", 1, head.netHeadYaw() * Mth.DEG_TO_RAD * weight);
                    }
                }
            }
            mode = airThrow ? 626 : 620 + flight.ordinal();
        } else if (tailSweep != null) {
            // One authored full-body action owns the body, feet, eyes and six tail bones.
            // No gait, look-at, everyday inertia, breath or vanilla attack is added here.
            double segment = tailSweep.motion().segmentStart(tailSweep.tick());
            rig.sampleOnce(getAnimation(animatable, tailSweep.motion().animation(segment)), tailSweep.tick() - segment, targetPose);
            if (tailSweep.weight() < 1) {
                // First return to standing idle; walking restarts from its reset phase afterward.
                rig.sample(getAnimation(animatable, "animation.dragon_shared.idle"), time, walkPose);
                if (tailSweep.armed()) rig.set(walkPose, "sleep_eyelids", 7, 0);
                SharedAnimationPose.mix(walkPose, targetPose, tailSweep.weight(), targetPose);
            }
            getBone("sleep_eyelids").ifPresent(bone -> bone.setHidden(true));
            mode = Integer.MAX_VALUE; // Keep separate from advancing sit/breath revision modes.
        } else if (bladeClip != null) {
            if (blade.loop()) rig.sample(bladeClip, blade.ticks(), targetPose);
            else rig.sampleOnce(bladeClip, blade.ticks(), targetPose);
            if (action == BladeMotion.LONG_GUARD || action == BladeMotion.LONG_IMPACT)
                mixWalkingLegs(animatable, motion, state.getPartialTick(), dragon);
            getBone("sleep_eyelids").ifPresent(bone -> bone.setHidden(true));
            mode = Integer.MAX_VALUE - 2;
        } else if (melee != null) {
            var frame = melee.frame(worldTick, state.getPartialTick());
            tridentPose = melee.trident();
            if (tridentPose) tridentGripZ = TridentGrip.offset(frame.clip(), frame.tick());
            rig.sampleOnce(getAnimation(animatable, frame.clip()), frame.tick(), targetPose);
            if (frame.weight() < 1) {
                float weight = Mth.clamp(frame.weight(), 0, 1);
                rig.sample(getAnimation(animatable, "animation.dragon_shared.idle"), time, walkPose);
                SharedAnimationPose.mix(walkPose, targetPose, weight * weight * (3 - 2 * weight), targetPose);
            }
            if (!melee.throwingTrident()) mixWalkingLegs(animatable, motion, state.getPartialTick(), dragon);
            else aimThrowPose(dragon, state.getPartialTick(), worldTick - melee.start() + state.getPartialTick(),
                    melee.hitTick(), targetPose);
            getBone("sleep_eyelids").ifPresent(bone -> bone.setHidden(true));
            mode = Integer.MAX_VALUE - 1; // enter, successive strikes and exit share authored seams
        } else if (fallPose) {
            var phase = falling.phase();
            var clip = getAnimation(animatable, phase.clip);
            double age = falling.age(state.getPartialTick());
            if (phase == HumanoidFallTimeline.Phase.FALL) rig.sample(clip, age, targetPose);
            else rig.sampleOnce(clip, age, targetPose);
            if (phase == HumanoidFallTimeline.Phase.LAND || phase == HumanoidFallTimeline.Phase.RECOVER)
                mixWalkingLegs(animatable, motion, state.getPartialTick(), dragon);
            // The clips already animate the head. Do not add look-at or procedural wings/tail.
            getBone("sleep_eyelids").ifPresent(bone -> bone.setHidden(true));
            mode = switch (phase) {
                case ENTER, FALL -> 610; // authored matching endpoints
                case BRACE -> 611;
                default -> 612; // touchdown and recovery share an endpoint
            };
        } else if (sit.active()) {
            // Authored full-body tracks own Root, feet, wings, tail and blinking while seated.
            var animation = switch (sit.phase()) {
                case ENTER -> sitEnter;
                case LOOP -> sitLoop;
                case EXIT -> sitExit;
                default -> throw new IllegalStateException("Inactive sitting pose");
            };
            wingRest=WardrobeWings.Rest.of(animation,sit.tick());
            if (sit.phase() == SitTimeline.Phase.LOOP) rig.sample(animation, sit.tick(), targetPose);
            else rig.sampleOnce(animation, sit.tick(), targetPose);
            if (seatedForge && forgeFrame != null) {
                breathLayers.computeIfAbsent(dragon, ignored -> new BreathPoseLayer(rig)).apply(rig,
                        getAnimation(animatable, "animation.dragon_fire_ice.breath_first"),
                        getAnimation(animatable, "animation.dragon_shared.breath_followup"), forgeFrame,
                        dragon.level().getGameTime() + state.getPartialTick(), targetPose);
                EntityModelData head = state.getData(DataTickets.ENTITY_MODEL_DATA);
                rig.add(targetPose, "Head", 0, head.headPitch() * Mth.DEG_TO_RAD * forgeFrame.weight());
                rig.add(targetPose, "Head", 1, head.netHeadYaw() * Mth.DEG_TO_RAD * forgeFrame.weight());
            } else if (!seatedForge && sit.phase() == SitTimeline.Phase.LOOP
                    && HumanoidIdleLook.seatedGlance(dragon) && (breath == null || breath.weight() <= 0)) {
                // Add to the authored breathing/head motion, never replace its pose
                // or rotate the seated body, wings, legs, tail, or blink tracks.
                EntityModelData head = state.getData(DataTickets.ENTITY_MODEL_DATA);
                rig.add(targetPose, "Head", 0, Mth.clamp(head.headPitch(), -25, 25) * Mth.DEG_TO_RAD);
                rig.add(targetPose, "Head", 1, Mth.clamp(head.netHeadYaw(), -45, 45) * Mth.DEG_TO_RAD);
            }
            mode = 100 + sit.revision();
        } else if (waterPose) {
            boolean swimming = com.example.dragonmaid.data.HumanoidWater.canDive(dragon)
                    && submerged && !dragon.onGround();
            if (swimming) {
                rig.reset(targetPose);
                EntityModelData head = state.getData(DataTickets.ENTITY_MODEL_DATA);
                // The entity pitch is also used to tilt the whole swimming body. While
                // idle glance owns the look control, use it for the head instead so a
                // nearby player above/below does not make the entire dragon dive.
                boolean idleSwimLook = DragonForms.state(dragon).dragonmaid$isIdleLooking()
                        && action == 0 && !lightningPose && breath == null
                        && !dragon.isBreathingFire() && !HumanoidRoar.isRoaring(dragon)
                        && dragon.getAttackAnim(state.getPartialTick()) <= 0;
                // prepareMobModel reads the entity's swim flag. Override afterward: these are
                // humanoid visuals, not IAF's distinct large ice-dragon swimming controller.
                vanillaPose.attackTime = 0;
                vanillaPose.young = false;
                vanillaPose.prepareMobModel(dragon, state.getLimbSwing(), state.getLimbSwingAmount(), state.getPartialTick());
                vanillaPose.swimAmount = 1;
                vanillaPose.setupAnim(dragon, state.getLimbSwing(), state.getLimbSwingAmount(), (float)time,
                        -head.netHeadYaw(), -head.headPitch());
                // Preserve the player swim pose; idle pitch is relative to that pose.
                vanillaPose.head.xRot = -Mth.PI / 4
                        - (idleSwimLook ? head.headPitch() * Mth.DEG_TO_RAD : 0);
                copyPose("Head", vanillaPose.head, 0, 0, 0);
                copyPose("Body", vanillaPose.body, 0, 0, 0);
                copyPose("Right Arm", vanillaPose.rightArm, -5, 2, 0);
                copyPose("Left Arm", vanillaPose.leftArm, 5, 2, 0);
                copyPose("Right Leg", vanillaPose.rightLeg, -1.9F, 12, 0);
                copyPose("Left Leg", vanillaPose.leftLeg, 1.9F, 12, 0);
                SwimPose.root(rig, targetPose, idleSwimLook ? 0
                        : Mth.lerp(state.getPartialTick(), dragon.xRotO, dragon.getXRot()));
                // Only the six authored tail bones complement the existing player swim pose;
                // retain its root, head, arms and legs. Turning inertia is added below.
                var swimTail = getAnimation(animatable, "animation.dragon_ice.swim_tail");
                if (swimTail != null) {
                    rig.sample(swimTail, time, walkPose);
                    for (String bone : TAIL) rig.mixBone(bone, walkPose, 1, targetPose);
                }
                // Blend entering/exiting look so the root does not snap when its pitch
                // changes ownership. Breath and combat retain their original swim mode.
                mode = idleSwimLook ? 32 : 30;
            } else {
                // At the surface do not blend in the land gait or horizontal swim stroke.
                boolean waterIdle = !dragon.onGround()
                        && action == 0 && !lightningPose && breath == null
                        && !dragon.isBreathingFire() && !HumanoidRoar.isRoaring(dragon)
                        && dragon.getAttackAnim(state.getPartialTick()) <= 0;
                var waterIdleAnimation = waterIdle
                        ? getAnimation(animatable, "animation.dragon_" + waterIdleSpecies() + ".water_idle") : null;
                waterIdle = waterIdleAnimation != null;
                rig.sample(waterIdle ? waterIdleAnimation
                        : getAnimation(animatable, "animation.dragon_shared.idle"), time, targetPose);
                // The full-body water clips also own their authored blink.
                if (waterIdle) getBone("sleep_eyelids").ifPresent(bone -> bone.setHidden(false));
                float tailWeight = lightningPose || action == 1 || action == 5
                        || breath == null && (action == 2 || action == 3
                            || action == com.example.dragonmaid.compat.HumanoidForge.ACTION)
                        || dragon.getAttackAnim(state.getPartialTick()) > 0 || HumanoidRoar.isRoaring(dragon)
                        ? 1 : breath == null ? 0 : breath.weight();
                if (tailWeight > 0) restoreLegacyTailX(animatable, time, 0, 0, tailWeight);
                EntityModelData head = state.getData(DataTickets.ENTITY_MODEL_DATA);
                rig.add(targetPose, "Head", 0, head.headPitch() * Mth.DEG_TO_RAD);
                rig.add(targetPose, "Head", 1, head.netHeadYaw() * Mth.DEG_TO_RAD);
                mode = waterIdle ? 33 : 31;
            }
            for (int i = 0; i < TAIL.length; i++)
                rig.add(targetPose, TAIL[i], 1, motion.tailRadians(i, state.getPartialTick()));
            // Water provides the lower-body pose; breathing owns only its authored upper body.
            EntityModelData head = state.getData(DataTickets.ENTITY_MODEL_DATA);
            if (lightningPose) {
                var animation = getAnimation(animatable, assets.breathPrefix + switch (lightning.phase()) {
                    case START -> ".breath_start";
                    case LOOP -> ".breath_loop";
                    case END -> ".breath_end";
                    default -> throw new IllegalStateException("Inactive lightning pose");
                });
                rig.sampleOnce(animation, lightning.tick(), walkPose);
                for (String bone : WATER_BREATH_BONES) rig.mixBone(bone, walkPose, 1, targetPose);
                rig.add(targetPose, "Head", 0, head.headPitch() * Mth.DEG_TO_RAD
                        + (swimming ? Mth.HALF_PI + dragon.getXRot() * Mth.DEG_TO_RAD : 0));
                rig.add(targetPose, "Head", 1, head.netHeadYaw() * Mth.DEG_TO_RAD);
            } else if (assets.breathResource == null && !compactBreath && breath != null && (action == 0 || action == 2 || action == 3
                    || action == com.example.dragonmaid.compat.HumanoidForge.ACTION)) {
                breathLayers.computeIfAbsent(dragon, ignored -> new BreathPoseLayer(rig)).apply(rig,
                        getAnimation(animatable, "animation.dragon_fire_ice.breath_first"),
                        getAnimation(animatable, "animation.dragon_shared.breath_followup"), breath,
                        dragon.level().getGameTime() + state.getPartialTick(), targetPose);
                rig.add(targetPose, "Head", 0, (head.headPitch() * Mth.DEG_TO_RAD
                        + (swimming ? Mth.HALF_PI + dragon.getXRot() * Mth.DEG_TO_RAD : 0)) * breath.weight());
                rig.add(targetPose, "Head", 1, head.netHeadYaw() * Mth.DEG_TO_RAD * breath.weight());
            }
        } else if (lightningPose) {
            var animation = getAnimation(animatable, assets.breathPrefix + switch (lightning.phase()) {
                case START -> ".breath_start";
                case LOOP -> ".breath_loop";
                case END -> ".breath_end";
                default -> throw new IllegalStateException("Inactive lightning pose");
            });
            rig.sampleOnce(animation, lightning.tick(), targetPose);
            EntityModelData head = state.getData(DataTickets.ENTITY_MODEL_DATA);
            rig.add(targetPose, "Head", 0, head.headPitch() * Mth.DEG_TO_RAD);
            rig.add(targetPose, "Head", 1, head.netHeadYaw() * Mth.DEG_TO_RAD);
            // Keep the authored staggered stance when still; actual locomotion owns moving feet.
            if (HumanoidMotion.groundMotion(dragon) || DragonForms.isSeated(dragon) && dragon.onGround()
                    && !dragon.isInWaterOrBubble() && !dragon.isInLava()) {
                rig.sample(getAnimation(animatable, "animation.dragon_shared.walk"), motion.walkTick(state.getPartialTick()), walkPose);
                float weight = motion.weight(state.getPartialTick());
                for (String bone : BREATH_LEGS) rig.mixBone(bone, walkPose, weight * weight * (3 - 2 * weight), targetPose);
            } else {
                vanillaPose.attackTime = 0; vanillaPose.young = false;
                vanillaPose.swimAmount = dragon.getSwimAmount(state.getPartialTick());
                vanillaPose.prepareMobModel(dragon, state.getLimbSwing(), state.getLimbSwingAmount(), state.getPartialTick());
                vanillaPose.setupAnim(dragon, state.getLimbSwing(), state.getLimbSwingAmount(), (float)time, -head.netHeadYaw(), -head.headPitch());
                for (String bone : BREATH_LEGS) rig.resetBone(targetPose, bone);
                copyPose("Right Leg", vanillaPose.rightLeg, -1.9F, 12, 0);
                copyPose("Left Leg", vanillaPose.leftLeg, 1.9F, 12, 0);
            }
            mode = 400 + lightning.revision();
        } else {
            boolean vanillaMovement = !HumanoidMotion.groundMotion(dragon);
            boolean managedBreath = assets.breathResource == null && !compactBreath && breath != null && (action == 0 || action == 2 || action == 3
                    || action == com.example.dragonmaid.compat.HumanoidForge.ACTION);
            boolean combatPose = action != 0 && !managedBreath
                    || dragon.getAttackAnim(state.getPartialTick()) > 0 || HumanoidRoar.isRoaring(dragon);
            locomotionEyes = !vanillaMovement && !combatPose;
            EntityModelData head = state.getData(DataTickets.ENTITY_MODEL_DATA);
            if (vanillaMovement) {
                rig.reset(targetPose);
                mode = 1;
            } else {
                float walkWeight = motion.weight(state.getPartialTick());
                if (walkWeight == 0) {
                    rig.sample(getAnimation(animatable, "animation.dragon_shared.idle"), time, targetPose);
                } else if (walkWeight == 1) {
                    rig.sample(getAnimation(animatable, "animation.dragon_shared.walk"), motion.walkTick(state.getPartialTick()), targetPose);
                } else {
                    rig.sample(getAnimation(animatable, "animation.dragon_shared.idle"), time, targetPose);
                    rig.sample(getAnimation(animatable, "animation.dragon_shared.walk"), motion.walkTick(state.getPartialTick()), walkPose);
                    SharedAnimationPose.mix(targetPose, walkPose, walkWeight * walkWeight * (3 - 2 * walkWeight), targetPose);
                }
                for (int i = 0; i < TAIL.length; i++)
                    rig.add(targetPose, TAIL[i], 1, motion.tailRadians(i, state.getPartialTick()));
                float tailWeight = combatPose ? 1 : managedBreath ? breath.weight() : 0;
                if (tailWeight > 0)
                    restoreLegacyTailX(animatable, time, motion.walkTick(state.getPartialTick()), walkWeight, tailWeight);
                mode = combatPose ? 10 + action : 0;
            }
            if (vanillaMovement || combatPose) {
                float attackProgress = dragon.getAttackAnim(state.getPartialTick());
                vanillaPose.attackTime = action == 1 && DragonForms.state(dragon).dragonmaid$isFastClaw()
                        ? Math.min(1F, attackProgress * 1.2F) : attackProgress;
                vanillaPose.young = false;
                vanillaPose.swimAmount = dragon.getSwimAmount(state.getPartialTick());
                // Preserve attack poses without adding vanilla walking arms to the new gait.
                float limb = vanillaMovement ? state.getLimbSwing() : 0;
                float amount = vanillaMovement ? state.getLimbSwingAmount() : 0;
                vanillaPose.prepareMobModel(dragon, limb, amount, state.getPartialTick());
                vanillaPose.setupAnim(dragon, limb, amount, (float)time, -head.netHeadYaw(), -head.headPitch());
                copyPose("Head", vanillaPose.head, 0, 0, 0);
                copyPose("Body", vanillaPose.body, 0, 0, 0);
                copyPose("Right Arm", vanillaPose.rightArm, -5, 2, 0);
                copyPose("Left Arm", vanillaPose.leftArm, 5, 2, 0);
                for (String name : LOWER_ARMS) rig.resetBone(targetPose, name);
                if (vanillaMovement) {
                    copyPose("Right Leg", vanillaPose.rightLeg, -1.9F, 12, 0);
                    copyPose("Left Leg", vanillaPose.leftLeg, 1.9F, 12, 0);
                }
                // Sitting height belongs exclusively to the authored clips, including fallback frames.
            }
            if (managedBreath && !combatPose) {
                breathLayers.computeIfAbsent(dragon, ignored -> new BreathPoseLayer(rig)).apply(rig,
                        getAnimation(animatable, "animation.dragon_fire_ice.breath_first"),
                        getAnimation(animatable, "animation.dragon_shared.breath_followup"), breath,
                        dragon.level().getGameTime() + state.getPartialTick(), targetPose);
            }
            if (!combatPose && !vanillaMovement) {
                // Keep the authored head/waist compensation, then add the target look angles.
                rig.add(targetPose, "Head", 0, head.headPitch() * Mth.DEG_TO_RAD);
                rig.add(targetPose, "Head", 1, head.netHeadYaw() * Mth.DEG_TO_RAD);
            } else if (managedBreath && !combatPose && breath.weight() > 0) {
                // The upper-body layer replaced vanilla head rotation in water/air too.
                rig.add(targetPose, "Head", 0, head.headPitch() * Mth.DEG_TO_RAD * breath.weight());
                rig.add(targetPose, "Head", 1, head.netHeadYaw() * Mth.DEG_TO_RAD * breath.weight());
            }
        }
        // Place the shield-bearing forearm across the chest. The actual item is attached
        // to this hand bone, so its own third-person model and the forearm move together.
        if (!flightPose && compactBreath && bladeClip == null && tailSweep == null && !sleepPose && !sit.active()
                && !dragon.isModelDead() && !recovering && action != 5) {
            breathLayers.computeIfAbsent(dragon, ignored -> new BreathPoseLayer(rig)).applyMelee(rig,
                    getAnimation(animatable, "animation.dragon_shared.breath_followup"), breath, targetPose);
        }
        if ((!flightPose || mounted) && DragonShield.isRaised(dragon) && action == 0 && melee == null && tailSweep == null
                && !sleepPose && !sit.active() && !recovering && !dragon.isModelDead()
                && (mounted || !lightningPose && (breath == null || breath.weight() <= 0))) {
            rig.set(targetPose, "Left Arm", 0, 0.72F);
            rig.set(targetPose, "Left Arm", 1, -0.52F);
            rig.set(targetPose, "Left Arm", 2, 0.12F);
            rig.set(targetPose, "arm_lower_left", 0, 0.35F);
            rig.set(targetPose, "arm_lower_left", 1, 0);
            rig.set(targetPose, "arm_lower_left", 2, 0);
            rig.resetBone(targetPose, "hand_left");
            mode = Integer.MAX_VALUE - 2;
        }
        var riding = mounted ? HumanoidRidingPose.appearance(dragon, state.getPartialTick()) : null;
        if (riding == Appearance.PLAYER_CARRIES_DRAGON) {
            rig.sampleOnce(getAnimation(animatable, HumanoidRidingPose.BEING_CARRIED), 0, targetPose);
            heldItemsStowed = true;
            mode = PLAYER_CARRY_POSE;
        } else if (riding == Appearance.DRAGON_CARRIES_PLAYER) {
            rig.sampleOnce(getAnimation(animatable, HumanoidRidingPose.CARRY_PLAYER), 0, legacyTailWalkPose);
            for (String bone : flightPose ? FLYING_CARRY_ARMS : CARRYING_BONES)
                rig.mixBone(bone, legacyTailWalkPose, 1, targetPose);
            heldItemsStowed = true;
            mode = flightPose ? FLYING_CARRY_POSE + flight.ordinal() : DRAGON_CARRY_POSE;
        }
        boolean armedEyelids = mode == Integer.MAX_VALUE && tailSweep.armed();
        if (armedEyelids) rig.positionScale("sleep_eyelids", targetPose, eyePose);
        var transition = transitions.computeIfAbsent(dragon, ignored -> new SharedAnimationPose.Transition(targetPose.length));
        // The player's seat moves with the pose change, so don't blend the dragon through the old seat.
        boolean changingCarry = mounted && carryPose(transition.mode()) != carryPose(mode);
        double actionAge = mode == Integer.MAX_VALUE ? tailSweep.age() : 0;
        transition.apply(targetPose, mode, time, motion.generation(), assets.male,
                changingCarry ? Math.max(actionAge, LocomotionMotion.BLEND_TICKS) : actionAge);
        // Keep the authored jump blink independent of the preceding idle/sitting pose.
        if (armedEyelids) rig.positionScale("sleep_eyelids", eyePose, targetPose);
        if (!airThrow && melee == null && bladeClip == null && tailSweep == null && !fallPose && !waterPose && !sleepPose && !sit.active() && !dragon.isModelDead() && !recovering && !lightningPose) {
            var eye = dragon.isModelDead() ? BreathTimeline.EyeFrame.OPEN
                    : assets.breathResource == null ? ClientBreathAnimations.eye(dragon, state.getPartialTick()) : BreathTimeline.EyeFrame.OPEN;
            // Use the idle eyelid track at entity time, independent of the gait's speed and weight.
            // Sample after the body blend so stopping or accelerating does not change a blink.
            if (locomotionEyes && eye.weight() <= 0 && (assets.breathResource != null || breath == null || breath.weight() <= 0)) {
                rig.sampleBone(getAnimation(animatable, "animation.dragon_shared.idle"), time, "sleep_eyelids", eyePose);
                getBone("sleep_eyelids").ifPresent(bone -> bone.setHidden(false));
                rig.eyelids(eyePose, 1, targetPose);
            } else {
                getBone("sleep_eyelids").ifPresent(bone -> bone.setHidden(eye.weight() <= 0));
                rig.sampleOnce(getAnimation(animatable, eye.first() ? "animation.dragon_fire_ice.breath_first"
                        : "animation.dragon_shared.breath_followup"), eye.tick(), eyePose);
                rig.eyelids(eyePose, eye.weight(), targetPose);
            }
        }
        rig.apply(targetPose);
        if (armedEyelids) getBone("sleep_eyelids").ifPresent(bone -> bone.setHidden(bone.getScaleY() <= 0.0001F));
    }

    private void aimThrowPose(EntityDragonBase dragon, float partial, double age, int release, float[] pose) {
        float weight = Mth.clamp((float) Math.min(age / 3, (release + 6 - age) / 6), 0, 1);
        float pitch = -dragon.getViewXRot(partial) * Mth.DEG_TO_RAD * weight;
        rig.add(pose, "Head", 0, Mth.clamp(pitch, -1.25F, 1.25F));
        // Keep the authored elbow/wrist action. Rotate the throwing shoulder in its parent basis
        // so its angle is independent of the authored roll and the wings remain undisturbed.
        rig.rotateParentX(pose, "Right Arm", Mth.clamp(pitch, -.9F, .9F));
    }

    private void sampleFlight(IceFemaleAnimatable animatable, EntityDragonBase dragon, LocomotionMotion motion,
            HumanoidFlight.Phase phase, float partial, double time) {
        double age = HumanoidFlight.phaseAge(dragon) + partial;
        if (phase == HumanoidFlight.Phase.TAKEOFF || phase == HumanoidFlight.Phase.TOUCHDOWN) {
            String clip = phase == HumanoidFlight.Phase.TAKEOFF ? "hover_enter" : age < 9 ? "land" : "land_recover";
            rig.sampleOnce(getAnimation(animatable, "animation.dragon_shared." + clip),
                    clip.equals("land_recover") ? age - 9 : age, targetPose);
            if (phase == HumanoidFlight.Phase.TOUCHDOWN) mixWalkingLegs(animatable, motion, partial, dragon);
            return;
        }
        var hover = getAnimation(animatable, "animation.dragon_shared.hover");
        rig.sample(hover, time, targetPose);
        float x = motion.flightX(partial), z = motion.flightZ(partial);
        float yaw = Mth.rotLerp(partial, dragon.yBodyRotO, dragon.yBodyRot) * Mth.DEG_TO_RAD;
        float forward = -x * Mth.sin(yaw) + z * Mth.cos(yaw);
        float left = x * Mth.cos(yaw) + z * Mth.sin(yaw);
        float pace = (float) Math.max(.08, HumanoidFlight.cruiseSpeed(dragon));
        float weight = Mth.clamp((float) Math.hypot(forward, left) / pace, 0, 1);
        if (weight < .02F) return;
        int forwardClip = forward >= 0 ? 0 : 1;
        int sideClip = left >= 0 ? 2 : 3;
        float mix = Math.abs(left) / (Math.abs(left) + Math.abs(forward));
        if (mix < 1)
            rig.sample(getAnimation(animatable, "animation.dragon_shared." + FLIGHT_DIRECTIONS[forwardClip]), time, walkPose);
        if (mix > 0) {
            rig.sample(getAnimation(animatable, "animation.dragon_shared." + FLIGHT_DIRECTIONS[sideClip]), time, legacyTailWalkPose);
            if (mix == 1) System.arraycopy(legacyTailWalkPose, 0, walkPose, 0, walkPose.length);
            else SharedAnimationPose.mix(walkPose, legacyTailWalkPose, mix, walkPose);
        }
        SharedAnimationPose.mix(targetPose, walkPose, weight, targetPose);
    }

    private void restoreLegacyTailX(IceFemaleAnimatable animatable, double idleTime, double walkTime,
                                    float walkWeight, float weight) {
        var idle = getAnimation(animatable, "animation.dragon_shared.idle_legacy_tail");
        var walk = getAnimation(animatable, "animation.dragon_shared.walk_legacy_tail");
        if (idle == null || walk == null) return;
        if (walkWeight >= 1) {
            rig.sample(walk, walkTime, legacyTailPose);
        } else {
            rig.sample(idle, idleTime, legacyTailPose);
            if (walkWeight > 0) {
                rig.sample(walk, walkTime, legacyTailWalkPose);
                SharedAnimationPose.mix(legacyTailPose, legacyTailWalkPose,
                        walkWeight * walkWeight * (3 - 2 * walkWeight), legacyTailPose);
            }
        }
        float blend = Mth.clamp(weight, 0, 1);
        for (String bone : TAIL) rig.blendChannel(bone, 0, legacyTailPose, blend, targetPose);
    }

    private void mixWalkingLegs(IceFemaleAnimatable animatable, LocomotionMotion motion, float partialTick,
            EntityDragonBase dragon) {
        float weight = motion.weight(partialTick);
        if (weight <= 0 || !HumanoidMotion.groundMotion(dragon)) return;
        rig.sample(getAnimation(animatable, "animation.dragon_shared.walk"), motion.walkTick(partialTick), walkPose);
        float blend = weight * weight * (3 - 2 * weight);
        for (String bone : BREATH_LEGS) rig.mixBone(bone, walkPose, blend, targetPose);
        rig.blendChannel("Waist", 4, walkPose, blend * 0.25F, targetPose);
    }

    private void copyPose(String name, ModelPart part, float x, float y, float z) {
        // Vanilla uses a downward Y axis; GeckoLib uses an upward Y axis.
        rig.set(targetPose, name, 0, -part.xRot); rig.set(targetPose, name, 1, -part.yRot); rig.set(targetPose, name, 2, part.zRot);
        rig.set(targetPose, name, 3, part.x - x); rig.set(targetPose, name, 4, -(part.y - y)); rig.set(targetPose, name, 5, part.z - z);
    }

    private boolean hasSitSupport(EntityDragonBase dragon) {
        if (dragon.onGround()) return true;
        // A stationary entity restored from a horn can initially have an unset client ground flag.
        // Query only the thin slice under its feet, never walls or another entity's collision box.
        if (!DragonForms.isSeated(dragon)) return false;
        var cached = sitSupports.get(dragon);
        if (cached == null || cached.tick() != dragon.tickCount) {
            var box = dragon.getBoundingBox();
            var feet = new AABB(box.minX + .02, box.minY - .08, box.minZ + .02,
                    box.maxX - .02, box.minY + .01, box.maxZ - .02);
            cached = new SitSupport(dragon.tickCount,
                    dragon.level().getBlockCollisions(dragon, feet).iterator().hasNext());
            sitSupports.put(dragon, cached);
        }
        return cached.supported();
    }
}
