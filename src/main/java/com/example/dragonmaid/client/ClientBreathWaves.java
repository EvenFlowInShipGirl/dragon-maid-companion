package com.example.dragonmaid.client;

import com.example.dragonmaid.DragonMaid;
import com.example.dragonmaid.combat.BreathFan;
import com.example.dragonmaid.network.BreathWaveMessage;
import com.example.dragonmaid.network.BreathImpactMessage;
import com.example.dragonmaid.particle.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** A filled moving fan, independently sampled from a bounded collision cache. */
@Mod.EventBusSubscriber(modid = DragonMaid.MODID, value = Dist.CLIENT)
public final class ClientBreathWaves {
    private static final List<Front> ACTIVE = new ArrayList<>();
    private static final Map<ImpactKey,Long> SEEN = new HashMap<>();
    private record ImpactKey(long wave,long tick) {}
    private static ClientLevel currentLevel;
    private ClientBreathWaves() {}
    public static void accept(BreathWaveMessage message) {
        var level=Minecraft.getInstance().level;syncLevel(level);
        if(level==null || !level.dimension().location().equals(message.dimension()))return;
        if(!BreathVisuals.near(message.fan().origin(),64+message.fan().range()))return;
        double distance=Math.max(0,level.getGameTime()-message.gameTime())*message.fan().speed();
        if(distance>=message.fan().range())return;
        if (message.ice() && message.sourceUuid() != null && Math.abs(level.getGameTime() - message.gameTime()) <= 2
                && level.getEntity(message.sourceId()) instanceof com.github.alexthe666.iceandfire.entity.EntityIceDragon dragon
                && dragon.getUUID().equals(message.sourceUuid())) {
            Vec3 mouth = ClientMouthEffects.waterMouth(dragon);
            if (mouth != null) bridge(level, mouth, message.fan().origin());
        }
        if(ACTIVE.size()>=48)ACTIVE.remove(0);
        ACTIVE.add(new Front(message.fan(),message.ice(),distance,level.random.nextLong()));
    }
    /** Bounded cosmetic link only: never changes a wave's server-authoritative trajectory. */
    static void bridge(ClientLevel level, Vec3 mouth, Vec3 origin) {
        Vec3 delta = origin.subtract(mouth);
        double distance = delta.length();
        if (distance < .03 || distance > 2.5 || !BreathVisuals.near(mouth, 64) || !BreathVisuals.ray(level)) return;
        if (level.clip(new ClipContext(mouth, origin, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                Minecraft.getInstance().player)).getType() != HitResult.Type.MISS) return;
        int cap = BreathVisuals.quality() == 0 ? 16 : BreathVisuals.quality() == 1 ? 8 : 4;
        int count = Math.min(cap, Math.max(2, (int) Math.ceil(distance * 8) + 1));
        for (int i = 0; i < count && BreathVisuals.streamAvailable(level); i++) {
            Vec3 p = mouth.lerp(origin, (double)i / (count - 1));
            // These particles ignore collision: zero initial velocity keeps the checked link
            // from drifting through a nearby wall after the ray test.
            BreathVisuals.emit(level, ModParticles.ICE_BREATH.get(), p, Vec3.ZERO, false, .8F);
        }
    }
    public static void impact(BreathImpactMessage message) {
        var level=Minecraft.getInstance().level;syncLevel(level);
        if(level==null || !level.dimension().location().equals(message.dimension())
                || Math.abs(level.getGameTime()-message.gameTime())>10)return;
        var key=new ImpactKey(message.waveId(),message.gameTime());
        if(SEEN.putIfAbsent(key,level.getGameTime())!=null)return;
        if(SEEN.size()>256)SEEN.remove(SEEN.keySet().iterator().next());
        for(var point:message.points())BreathVisuals.impact(level,point,Vec3.ZERO,message.ice(),true,1);
    }
    private static void syncLevel(ClientLevel level) {
        if(currentLevel!=level){ACTIVE.clear();SEEN.clear();currentLevel=level;}
        BreathVisuals.begin(level);
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if(event.phase!=TickEvent.Phase.END)return;
        var minecraft=Minecraft.getInstance();syncLevel(minecraft.level);
        if(currentLevel==null || minecraft.isPaused())return;
        SEEN.values().removeIf(t -> currentLevel.getGameTime()-t>40);
        BreathVisuals.tick(currentLevel);
        if(!ACTIVE.isEmpty())Collections.rotate(ACTIVE,1);
        boolean crowded = ACTIVE.size() >= 6;
        ACTIVE.removeIf(front -> !front.tick(currentLevel, crowded));
    }
    private static final class Front {
        private final BreathFan fan;
        private final Vec3 right,up;
        private final boolean ice;
        private final long seed;
        private final double[] stops=new double[BreathScatter.CELLS];
        private final Vec3[] hitPoints=new Vec3[BreathScatter.CELLS], normals=new Vec3[BreathScatter.CELLS];
        private final boolean[] ready=new boolean[BreathScatter.CELLS], blocked=new boolean[BreathScatter.CELLS], impacted=new boolean[BreathScatter.CELLS];
        private final List<Vec3> surfaceBursts=new ArrayList<>();
        private double distance;
        private int age;
        Front(BreathFan fan,boolean ice,double distance,long seed){
            this.fan=fan;this.ice=ice;this.distance=distance;this.seed=seed;right=fan.right();up=fan.up();
        }
        private Vec3 point(double along,double side,double height) {
            return fan.center(along).add(right.scale(side*fan.width(along))).add(up.scale(height*fan.height(along)));
        }
        private boolean collision(ClientLevel level,int cell,BreathScatter.Sample sample) {
            if(ready[cell])return true;
            if(!BreathVisuals.ray(level))return false;
            Vec3 start=point(0,sample.side(),sample.height()), end=point(fan.range(),sample.side(),sample.height());
            var hit=level.clip(new ClipContext(start,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,Minecraft.getInstance().player));
            blocked[cell]=hit.getType()==HitResult.Type.BLOCK;
            stops[cell]=blocked[cell] ? Math.max(0,hit.getLocation().subtract(fan.origin()).dot(fan.forward())-.10) : fan.range();
            hitPoints[cell]=hit.getLocation();
            normals[cell]=blocked[cell] ? Vec3.atLowerCornerOf(hit.getDirection().getNormal()) : fan.forward().scale(-1);
            ready[cell]=true;return true;
        }
        boolean tick(ClientLevel level, boolean crowded) {
            double end=Math.min(fan.range(),distance+fan.speed());
            Vec3 center = fan.center((distance+end)*.5);
            double width = fan.width(end);
            if(!BreathVisuals.near(center,64+width)) {
                age++;distance=end;return distance<fan.range();
            }
            Vec3 openEnd=null;
            int count=BreathScatter.count(BreathVisuals.quality());
            boolean trimAccents = !BreathVisuals.near(center, (crowded ? 14 : 24) + width);
            for(int i=0;i<count;i++) {
                var role=ice ? BreathFxTuning.role(i,age) : BreathFxTuning.fireRole(i,age,count);
                if(role==BreathFxTuning.Role.SKIP)continue;
                if(trimAccents && role!=BreathFxTuning.Role.CORE && age>0 && (i+age)%(crowded ? 3 : 2)!=0)continue;
                var sample=ice ? BreathScatter.sample(seed,age,i) : BreathScatter.fireSample(seed,age,i);
                int cell=BreathScatter.cell(sample.side(),sample.height());
                if(!collision(level,cell,sample))continue;
                double stop=stops[cell];
                if(blocked[cell] && !impacted[cell] && end>=stop) {
                    impacted[cell]=true;
                    Vec3 hit=hitPoints[cell];
                    if(surfaceBursts.size()<8 && surfaceBursts.stream().noneMatch(p -> p.distanceToSqr(hit)<.8*.8)) {
                        surfaceBursts.add(hit);
                        BreathVisuals.impact(level,hit,normals[cell],ice,false,.85F);
                    }
                }
                if(!blocked[cell] && end>=fan.range())openEnd=point(fan.range(),sample.side(),sample.height());
                if(distance>=stop || !BreathVisuals.streamAvailable(level))continue;
                double along=distance+(Math.min(end,stop)-distance)*sample.depth();
                Vec3 position=point(along,sample.side(),sample.height());
                if(!BreathVisuals.near(position,64))continue;
                Vec3 direction=point(fan.range(),sample.side(),sample.height()).subtract(point(0,sample.side(),sample.height())).normalize();
                double clearance=Math.max(0,stop-along);
                ParticleOptions type;
                double speed;float scale;
                boolean texturedIce=ice && i%6==2 && (i/6)%3==0;
                if(role==BreathFxTuning.Role.CORE) {
                    type=ice ? (texturedIce ? BreathVisuals.ICE_CHIP : ModParticles.ICE_BREATH.get())
                            : (BreathFxTuning.fireCoreSpark(i,age,count) ? ModParticles.FIRE_SPARK.get() : ModParticles.FIRE_CORE.get());
                    speed=ice ? Math.min(.65,clearance/13) : Math.min(.9,clearance/15);
                    scale=ice ? (texturedIce ? .8F : 1.1F) : BreathFxTuning.fireCoreScale();
                } else if(role==BreathFxTuning.Role.EMBER) {
                    type=ModParticles.FIRE_EMBER.get();speed=0;scale=1;
                } else if(role==BreathFxTuning.Role.FRAGMENT) {
                    type=ice ? (i%12==5 ? BreathVisuals.ICE_CHIP : ModParticles.ICE_SHARD.get()) : ModParticles.FIRE_BREATH.get();
                    speed=Math.min(ice ? .20 : .12,clearance/18);scale=ice ? .65F : .6F;
                } else {
                    type=ice ? ModParticles.ICE_MIST.get() : ParticleTypes.SMOKE;
                    speed=Math.min(.065,clearance/18);scale=.65F;
                }
                Vec3 velocity=direction.scale(speed);
                if(role==BreathFxTuning.Role.FRAGMENT)
                    velocity=velocity.add(right.scale(sample.side()*.045)).add(up.scale(sample.height()*.035))
                            .add(BreathVisuals.scatter(level,.025)).add(0,ice ? .07 : .018,0);
                else if(role==BreathFxTuning.Role.HAZE)velocity=velocity.add(0,ice ? -.002 : .018,0);
                // Fire cores keep a bounded size even at the widest part of the fan.
                if(ice && role==BreathFxTuning.Role.CORE)
                    scale *= (float)Math.min(1.8,Math.sqrt(Math.max(1,fan.width(along)/1.5)));
                BreathVisuals.emit(level,type,position,velocity,false,scale);
            }
            if(openEnd!=null)BreathVisuals.impact(level,openEnd,fan.forward().scale(-1),ice,false,.65F);
            age++;distance=end;return distance<fan.range();
        }
    }
}
