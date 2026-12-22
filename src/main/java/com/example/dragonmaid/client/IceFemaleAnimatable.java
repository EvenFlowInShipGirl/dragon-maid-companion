package com.example.dragonmaid.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.example.dragonmaid.data.DragonForms;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.DataTicket;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Client-only animation adapter. The original dragon still owns all gameplay and sleep decisions. */
final class IceFemaleAnimatable implements GeoReplacedEntity {
    // GeckoLib 4.8 (#761) began adding partialTick to GeoReplacedEntity clocks itself.
    // Cache the runtime dependency version once; the development version may differ.
    private static final boolean LIBRARY_INTERPOLATES = ModList.get().getModContainerById("geckolib")
            .orElseThrow().getModInfo().getVersion().compareTo(new DefaultArtifactVersion("4.8")) >= 0;
    static final DataTicket<Boolean> SLEEP_POSE = new DataTicket<>("dragonmaid_sleep_pose", Boolean.class);
    static final DataTicket<Boolean> RESUME_SEATED = new DataTicket<>("dragonmaid_resume_seated", Boolean.class);
    private final RawAnimation enter, sleep, exit, enterFromSit, exitToSit;
    private AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private Level level;
    private final FemaleDragonAssets assets;
    private record SeatedPose(boolean seated, int tick, int generation) {}
    private final java.util.Map<EntityDragonBase, SeatedPose> seatedPoses = new java.util.WeakHashMap<>();

    IceFemaleAnimatable(FemaleDragonAssets assets) {
        this.assets = assets;
        enterFromSit = RawAnimation.begin().thenPlay(assets.seatedSleepEnter()).thenLoop(assets.sleepPrefix + ".sleep");
        sleep = RawAnimation.begin().thenLoop(assets.sleepPrefix + ".sleep");
        exitToSit = RawAnimation.begin().thenPlay(assets.seatedSleepExit());
        enter = assets.kneelingSleep() ? RawAnimation.begin().thenPlay(assets.sitPrefix + ".sit_enter")
                .thenPlay(assets.sleepPrefix + ".sleep_enter").thenLoop(assets.sleepPrefix + ".sleep")
                : RawAnimation.begin().thenPlay(assets.sleepPrefix + ".sleep_enter").thenLoop(assets.sleepPrefix + ".sleep");
        exit = assets.kneelingSleep() ? RawAnimation.begin().thenPlay(assets.sleepPrefix + ".sleep_exit")
                .thenPlay(assets.sitPrefix + ".sit_exit") : RawAnimation.begin().thenPlay(assets.sleepPrefix + ".sleep_exit");
    }

    void rememberSeatedPose(EntityDragonBase dragon, boolean seated, int generation) {
        var previous = seatedPoses.get(dragon);
        if (previous == null || previous.tick != dragon.tickCount || previous.seated != seated
                || previous.generation != generation) {
            seatedPoses.put(dragon, new SeatedPose(seated, dragon.tickCount, generation));
        }
    }

    private boolean wasSeated(EntityDragonBase dragon, int generation) {
        var pose = seatedPoses.get(dragon);
        return pose != null && pose.seated && pose.generation == generation
                && dragon.tickCount >= pose.tick && dragon.tickCount - pose.tick <= 5;
    }

    void prepare(EntityDragonBase dragon) {
        // Entity ids may be reused after reconnecting or changing worlds.
        if (level != dragon.level()) {
            clearWorldState();
            level = dragon.level();
        }
    }

    boolean clearWorldState() {
        boolean usedWorld = level != null;
        level = null;
        cache = GeckoLibUtil.createInstanceCache(this);
        seatedPoses.clear();
        return usedWorld;
    }

    @Override public EntityType<?> getReplacingEntityType() { return assets.entityType(); }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public double getTick(Object entity) {
        // Adding partialTick twice makes animation time jump backwards at tick boundaries.
        return ReplacedEntityAnimationClock.tick(((Entity) entity).tickCount,
                Minecraft.getInstance().getFrameTime(), LIBRARY_INTERPOLATES);
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // A separate state machine is created for each dragon's AnimatableManager.
        SleepSequence sequence = new SleepSequence();
        controllers.add(new SleepController(this,sequence));
    }

    /** Expose the body's actual clip clock to the detachable wings, without running a second controller. */
    static final class SleepController extends AnimationController<IceFemaleAnimatable> {
        private double clipTick;
        SleepController(IceFemaleAnimatable owner,SleepSequence sequence) {
            super(owner,"sleep",0,sequence::animate);
        }
        @Override protected double adjustTick(double tick) {
            return clipTick=super.adjustTick(tick);
        }
        WardrobeWings.Rest wings(boolean kneeling) {
            if(getCurrentAnimation()==null) return null;
            var rest=WardrobeWings.Rest.of(getCurrentAnimation().animation(),clipTick);
            // Kneeling dragons play the sit portion separately.
            if(kneeling && rest.phase().startsWith("sleep_"))
                return new WardrobeWings.Rest(rest.phase().equals("sleep_enter")?"sit_sleep_enter":"sleep_sit_exit",
                        rest.tick(),rest.length());
            return rest;
        }
    }

    private final class SleepSequence {
        private boolean initialized;
        private boolean wasSleeping;
        private boolean exiting;
        private RawAnimation sleepingAnimation = enter;
        private RawAnimation wakingAnimation = exit;
        private boolean wakeToSeated;
        private int lastTick;
        private int motionGeneration = Integer.MIN_VALUE;

        PlayState animate(AnimationState<IceFemaleAnimatable> state) {
            EntityDragonBase dragon = (EntityDragonBase) state.getData(DataTickets.ENTITY);
            var motion = HumanoidMotion.get(dragon);
            if (motionGeneration != motion.generation()) {
                initialized = false;
                exiting = false;
                motionGeneration = motion.generation();
            }
            var controller = state.getController();
            state.setData(SLEEP_POSE, false);
            state.setData(RESUME_SEATED, false);
            if (dragon.isModelDead()) {
                initialized = false;
                exiting = false;
                return PlayState.STOP;
            }
            // Returning from dragon form, an unloaded chunk or a long offscreen interval must
            // not replay a stale wake-up sequence. Already sleeping dragons start in the loop.
            if (initialized && (dragon.tickCount < lastTick || dragon.tickCount - lastTick > 5)) initialized = false;
            lastTick = dragon.tickCount;
            boolean sleeping = dragon.isSleeping();
            // Combat wake-up must not spend three seconds playing the authored peaceful exit.
            if (!sleeping && (dragon.hurtTime > 0
                    || motion.weight(1) > 0.1F
                    || com.example.dragonmaid.data.DragonForms.state(dragon).dragonmaid$getAction() != 0)) {
                initialized = true;
                wasSleeping = false;
                exiting = false;
                controller.forceAnimationReset();
                return PlayState.STOP;
            }
            if (!initialized) {
                initialized = true;
                wasSleeping = sleeping;
                exiting = false;
                sleepingAnimation = sleeping && dragon.sleepProgress >= 20F ? sleep
                        : wasSeated(dragon, motion.generation()) ? enterFromSit : enter;
                controller.forceAnimationReset();
            } else if (sleeping != wasSleeping) {
                wasSleeping = sleeping;
                exiting = !sleeping;
                sleepingAnimation = wasSeated(dragon, motion.generation()) ? enterFromSit : enter;
                controller.forceAnimationReset();
                if (exiting) {
                    wakeToSeated = DragonForms.isSeated(dragon);
                    wakingAnimation = wakeToSeated ? exitToSit : exit;
                    state.setData(SLEEP_POSE, true);
                    return state.setAndContinue(wakingAnimation);
                }
            }
            if (sleeping) {
                state.setData(SLEEP_POSE, true);
                return state.setAndContinue(sleepingAnimation);
            }
            // A changed sit command during waking takes effect immediately.
            if (exiting && wakeToSeated != DragonForms.isSeated(dragon)) {
                exiting = false;
                controller.forceAnimationReset();
                state.setData(RESUME_SEATED, DragonForms.isSeated(dragon));
                return PlayState.STOP;
            }
            if (exiting && !controller.hasAnimationFinished()) {
                state.setData(SLEEP_POSE, true);
                return state.setAndContinue(wakingAnimation);
            }
            if (exiting && wakeToSeated) state.setData(RESUME_SEATED, true);
            exiting = false;
            return PlayState.STOP;
        }
    }
}
