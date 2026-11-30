package com.example.dragonmaid.gametest;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.data.DragonForms;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.github.alexthe666.iceandfire.misc.IafSoundRegistry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DragonMaid.MODID)
@PrefixGameTestTemplate(false)
public final class HumanoidDragonVoiceGameTests {
    @GameTest(template = "empty", batch = "humanoid_voice")
    public static void allThreeSpeciesEmitTheNativeVoicesWithTheRequestedPitch(GameTestHelper h) {
        var species = List.of(
                new VoiceSet(IafEntityRegistry.FIRE_DRAGON.get(),
                        new Voice(IafSoundRegistry.FIREDRAGON_CHILD_IDLE, IafSoundRegistry.FIREDRAGON_CHILD_HURT,
                                IafSoundRegistry.FIREDRAGON_CHILD_DEATH, IafSoundRegistry.FIREDRAGON_CHILD_ROAR),
                        new Voice(IafSoundRegistry.FIREDRAGON_TEEN_IDLE, IafSoundRegistry.FIREDRAGON_TEEN_HURT,
                                IafSoundRegistry.FIREDRAGON_TEEN_DEATH, IafSoundRegistry.FIREDRAGON_TEEN_ROAR)),
                new VoiceSet(IafEntityRegistry.ICE_DRAGON.get(),
                        new Voice(IafSoundRegistry.ICEDRAGON_CHILD_IDLE, IafSoundRegistry.ICEDRAGON_CHILD_HURT,
                                IafSoundRegistry.ICEDRAGON_CHILD_DEATH, IafSoundRegistry.ICEDRAGON_CHILD_ROAR),
                        new Voice(IafSoundRegistry.ICEDRAGON_TEEN_IDLE, IafSoundRegistry.ICEDRAGON_TEEN_HURT,
                                IafSoundRegistry.ICEDRAGON_TEEN_DEATH, IafSoundRegistry.ICEDRAGON_TEEN_ROAR)),
                new VoiceSet(IafEntityRegistry.LIGHTNING_DRAGON.get(),
                        new Voice(IafSoundRegistry.LIGHTNINGDRAGON_CHILD_IDLE, IafSoundRegistry.LIGHTNINGDRAGON_CHILD_HURT,
                                IafSoundRegistry.LIGHTNINGDRAGON_CHILD_DEATH, IafSoundRegistry.LIGHTNINGDRAGON_CHILD_ROAR),
                        new Voice(IafSoundRegistry.LIGHTNINGDRAGON_TEEN_IDLE, IafSoundRegistry.LIGHTNINGDRAGON_TEEN_HURT,
                                IafSoundRegistry.LIGHTNINGDRAGON_TEEN_DEATH, IafSoundRegistry.LIGHTNINGDRAGON_TEEN_ROAR)));
        var cases = List.of(
                new VoiceCase(10, false, false, 1.5F),
                new VoiceCase(35, false, false, 1F),
                new VoiceCase(60, false, true, 1F),
                new VoiceCase(60, true, false, 1.5F),
                new VoiceCase(85, true, false, 1F),
                new VoiceCase(110, true, true, 1F));
        try (var capture = new Capture(h.getLevel())) {
            for (VoiceSet sounds : species) {
                for (VoiceCase test : cases) {
                    var voice = test.teen() ? sounds.teen() : sounds.child();
                    var dragon = dragon(h, sounds.type(), test.days(), test.humanoid());
                    try {
                        dragon.playAmbientSound();
                        Heard ambient = capture.single(h, voice.ambient());
                        h.assertTrue(Math.abs(ambient.pitch() - test.pitch()) < .201F, "Wrong ambient pitch for " + test);
                        if (!test.humanoid()) continue;
                        atDragon(h, dragon, ambient);

                        dragon.hurt(h.getLevel().damageSources().generic(), 1F);
                        Heard hurt = capture.single(h, voice.hurt());
                        h.assertTrue(Math.abs(hurt.pitch() - test.pitch()) < .201F, "Wrong hurt pitch for " + test);
                        atDragon(h, dragon, hurt);
                        dragon.playSound(voice.death(), 1F, 1F);
                        atDragon(h, dragon, capture.single(h, voice.death()));
                        h.assertTrue(dragon.getRoarSound() == voice.roar(), "Roar did not select the expected native recording");
                        dragon.playSound(dragon.getRoarSound(), 1F, 1F);
                        atDragon(h, dragon, capture.single(h, voice.roar()));
                    } finally {
                        dragon.discard();
                    }
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "humanoid_voice")
    public static void keepsNativeSilenceAndHumanEatingUsesTheHead(GameTestHelper h) {
        var dragon = dragon(h, IafEntityRegistry.FIRE_DRAGON.get(), 60, true);
        try (var capture = new Capture(h.getLevel())) {
            dragon.setInSittingPose(true);
            dragon.playAmbientSound();
            h.assertTrue(capture.played.isEmpty(), "A sleeping dragon played an ambient call");
            dragon.setInSittingPose(false);
            dragon.setSilent(true);
            dragon.playAmbientSound();
            dragon.playSound(SoundEvents.GENERIC_EAT, 1F, 1F);
            h.assertTrue(capture.played.isEmpty(), "A silent dragon emitted an eating or ambient sound");
            dragon.setSilent(false);
            dragon.playSound(SoundEvents.GENERIC_EAT, 1F, .95F);
            Heard eat = capture.single(h, SoundEvents.GENERIC_EAT);
            h.assertTrue(eat.position().distanceToSqr(dragon.getEyePosition()) < 1e-6,
                    "Expected eating sound at humanoid head, got " + eat.position());
            h.assertTrue(eat.pitch() == .95F, "Call pitch adjustment changed eating pitch");

            DragonForms.state(dragon).dragonmaid$setHumanoid(false);
            dragon.setAgeInDays(110);
            dragon.playAmbientSound();
            capture.single(h, IafSoundRegistry.FIREDRAGON_ADULT_IDLE);
        } finally {
            dragon.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "humanoid_voice")
    public static void nativeRoarsProvideBothVoicesWithoutInterruptingHumanCombat(GameTestHelper h) {
        var enemy = h.spawn(EntityType.ZOMBIE, 5, 5, 4);
        enemy.setNoAi(true);
        try (var capture = new Capture(h.getLevel())) {
            for (int days : new int[]{60, 110}) {
                var dragon = dragon(h, IafEntityRegistry.FIRE_DRAGON.get(), days, true);
                try {
                    dragon.setAnimation(EntityDragonBase.ANIMATION_BITE);
                    var normal = hearNativeRoar(h, dragon, capture, 4096, false);
                    var deep = hearNativeRoar(h, dragon, capture, 0, true);
                    h.assertTrue(deep.volume() > normal.volume(), "The deeper native roar lost its volume variation");
                    h.assertTrue(dragon.getAnimation() == EntityDragonBase.ANIMATION_BITE,
                            "Ambient roars interrupted a humanoid attack");
                    h.assertTrue(!enemy.hasEffect(MobEffects.WEAKNESS), "Ambient roar applied the combat effect");

                    dragon.setInSittingPose(true);
                    dragon.roar();
                    h.assertTrue(capture.played.isEmpty(), "A sleeping humanoid roared");
                    dragon.setInSittingPose(false);
                    dragon.setAnimation(EntityDragonBase.ANIMATION_ROAR);
                    dragon.setAnimationTick(0);
                    dragon.roar();
                    h.assertTrue(capture.played.isEmpty(), "Ambient roar overlapped with a battle cry");

                    DragonForms.state(dragon).dragonmaid$setHumanoid(false);
                    dragon.setAnimation(EntityDragonBase.ANIMATION_BITE);
                    dragon.getRandom().setSeed(0);
                    dragon.roar();
                    h.assertTrue(dragon.getAnimation() == EntityDragonBase.ANIMATION_EPIC_ROAR,
                            "The native dragon-form animation was suppressed");
                    capture.played.clear();
                } finally {
                    dragon.discard();
                }
            }
        } finally {
            enemy.discard();
        }
        h.succeed();
    }

    private static Heard hearNativeRoar(GameTestHelper h, EntityDragonBase dragon, Capture capture,
                                       long seed, boolean epic) {
        dragon.getRandom().setSeed(seed);
        h.assertTrue(dragon.getRandom().nextBoolean() == epic, "Roar test seed selected the wrong branch");
        float expectedPitch = (dragon.getVoicePitch() + (dragon.getDragonStage() == 3 ? .5F : 0F))
                * (epic ? .7F : 1F);
        dragon.getRandom().setSeed(seed);
        dragon.roar();
        var heard = capture.single(h, dragon.getRoarSound());
        atDragon(h, dragon, heard);
        h.assertTrue(Math.abs(heard.pitch() - expectedPitch) < .001F, "Native roar pitch: " + heard.pitch());
        return heard;
    }

    private static EntityDragonBase dragon(GameTestHelper h, EntityType<? extends EntityDragonBase> type,
                                           int days, boolean human) {
        var dragon = type.create(h.getLevel());
        dragon.setAgeInDays(days);
        dragon.setNoAi(true);
        dragon.setNoGravity(true);
        dragon.setPos(h.absoluteVec(new Vec3(4, 6, 4)));
        DragonForms.state(dragon).dragonmaid$setHumanoid(human);
        if (!human) dragon.refreshDimensions();
        h.getLevel().addFreshEntity(dragon);
        dragon.setHealth(dragon.getMaxHealth());
        return dragon;
    }

    private static void atDragon(GameTestHelper h, EntityDragonBase dragon, Heard voice) {
        h.assertTrue(voice.emitter() == dragon, "Expected a voice attached to the humanoid dragon");
    }

    private record VoiceSet(EntityType<? extends EntityDragonBase> type, Voice child, Voice teen) {}

    private record VoiceCase(int days, boolean humanoid, boolean teen, float pitch) {}

    private record Voice(SoundEvent ambient, SoundEvent hurt, SoundEvent death, SoundEvent roar) {}

    private record Heard(SoundEvent sound, Entity emitter, Vec3 position, float pitch, float volume) {}

    private static final class Capture implements AutoCloseable {
        private final Level level;
        private final List<Heard> played = new ArrayList<>();

        private Capture(Level level) {
            this.level = level;
            MinecraftForge.EVENT_BUS.register(this);
        }

        @SubscribeEvent
        public void onSound(PlayLevelSoundEvent.AtPosition event) {
            if (event.getLevel() == level && event.getSound() != null) {
                played.add(new Heard(event.getSound().value(), null, event.getPosition(), event.getOriginalPitch(),
                        event.getOriginalVolume()));
            }
        }

        @SubscribeEvent
        public void onSound(PlayLevelSoundEvent.AtEntity event) {
            if (event.getLevel() == level && event.getSound() != null) {
                played.add(new Heard(event.getSound().value(), event.getEntity(), event.getEntity().position(), event.getOriginalPitch(),
                        event.getOriginalVolume()));
            }
        }

        private Heard single(GameTestHelper h, SoundEvent expected) {
            var matching = played.stream().filter(sound -> sound.sound() == expected).toList();
            h.assertTrue(matching.size() == 1, "Expected one " + expected.getLocation() + ", got " + played);
            played.clear();
            return matching.get(0);
        }

        @Override
        public void close() {
            MinecraftForge.EVENT_BUS.unregister(this);
        }
    }
}
