package com.example.dragonmaid.combat;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.network.BreathWaveMessage;
import com.example.dragonmaid.network.DragonNetwork;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;

/** A handful of short-lived fronts per dragon; never one server entity per visual particle. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID)
public final class MovingBreaths {
    private static final Map<ServerLevel, List<Wave>> ACTIVE = new WeakHashMap<>();
    private static final int MAX_PER_DRAGON = 4;
    private static long nextWaveId;
    private MovingBreaths() {}

    public static void emit(EntityDragonBase dragon, LivingEntity target, BreathProfile profile) {
        if (profile.canHit(dragon, target)) emit(dragon, target.getBoundingBox().getCenter(), profile);
    }

    static void emit(EntityDragonBase dragon, Vec3 aim, BreathProfile profile) {
        emit(dragon, aim, profile, null);
    }

    static void emit(EntityDragonBase dragon, Vec3 aim, BreathProfile profile, LivingSealCombat.Attack burst) {
        if (!(dragon.level() instanceof ServerLevel level)) return;
        var waves = ACTIVE.computeIfAbsent(level, ignored -> new ArrayList<>());
        if (waves.stream().filter(w -> w.owner.equals(dragon.getUUID())).count() >= MAX_PER_DRAGON) return;
        Vec3 origin = com.example.dragonmaid.data.HumanoidWater.breathOrigin(dragon);
        Vec3 direction = aim.subtract(origin).normalize();
        if (direction.lengthSqr() < 0.5) return;
        var fan = new BreathFan(origin, direction, profile.range(), profile.halfAngle(), profile.speed());
        LivingSealCombat.Attack attack = burst == null ? LivingSealCombat.beginAttack(dragon) : burst;
        waves.add(new Wave(++nextWaveId, dragon.getUUID(), profile.stage(), fan,
                HumanoidCombat.breathDamageAmount(dragon, profile.stage()), DragonCombatAccessories.fireFang(dragon), attack));
        BreathAnimationSync.shot(dragon, com.example.dragonmaid.animation.BreathState.WAVE);
        DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon),
                new BreathWaveMessage(level.dimension().location(), fan, dragon instanceof EntityIceDragon,
                        level.getGameTime(), dragon.getId(), dragon.getUUID()));
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) advance(level);
    }

    public static void advance(ServerLevel level) {
        var waves = ACTIVE.get(level);
        if (waves == null) return;
        waves.removeIf(wave -> !wave.tick(level));
        if (waves.isEmpty()) ACTIVE.remove(level);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) { ACTIVE.remove(event.getLevel()); }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { ACTIVE.clear(); }

    public static int activeCount(ServerLevel level, UUID owner) {
        return (int) ACTIVE.getOrDefault(level, List.of()).stream().filter(w -> w.owner.equals(owner)).count();
    }

    private static final class Wave {
        private final long id;
        private final UUID owner;
        private final int stage;
        private final BreathFan fan;
        private final float damage;
        private final boolean poison;
        private final LivingSealCombat.Attack attack;
        private final Set<UUID> hit = new HashSet<>();
        private double distance;
        private int reportedImpacts;

        Wave(long id, UUID owner, int stage, BreathFan fan, float damage, boolean poison, LivingSealCombat.Attack attack) {
            this.id=id; this.owner = owner; this.stage = stage; this.fan = fan; this.damage = damage; this.poison = poison;
            this.attack = attack;
        }

        boolean tick(ServerLevel level) {
            if (!(level.getEntity(owner) instanceof EntityDragonBase dragon) || !dragon.isAlive() || dragon.isModelDead()) return false;
            double front = Math.min(fan.range(), distance + fan.speed());
            List<Vec3> impacts = null;
            for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class, fan.bounds(distance, front),
                    e -> HumanoidTargetGoal.isEnemy(dragon, e) && !hit.contains(e.getUUID()))) {
                if (!fan.intersects(enemy.getBoundingBox(), distance, front)) continue;
                // Trace from this front's fixed launch point, not the dragon's new position.
                if (level.clip(new ClipContext(fan.origin(), enemy.getBoundingBox().getCenter(),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, dragon)).getType() != HitResult.Type.MISS) continue;
                hit.add(enemy.getUUID());
                if (LivingSealCombat.hit(dragon, attack, () -> HumanoidCombat.damage(dragon, enemy, stage, damage, poison))
                        && reportedImpacts < 24 && (impacts == null || impacts.size() < 6)) {
                    if (impacts == null) impacts = new ArrayList<>();
                    impacts.add(enemy.getBoundingBox().getCenter()); reportedImpacts++;
                }
            }
            if (impacts != null) DragonNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> dragon),
                    new com.example.dragonmaid.network.BreathImpactMessage(level.dimension().location(),id,level.getGameTime(),
                            dragon instanceof EntityIceDragon,impacts));
            distance = front;
            return distance < fan.range();
        }
    }
}
