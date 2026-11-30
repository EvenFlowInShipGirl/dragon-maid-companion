package com.example.dragonmaid.client;

import com.example.dragonmaid.particle.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/** Direct emissions share a budget; native lava keeps its own smoke and has a live-parent cap. */
final class BreathVisuals {
    private static final BreathFxBudget BUDGET = new BreathFxBudget();
    private static final BreathImpactQueue<Impact> IMPACTS = new BreathImpactQueue<>();
    private static final List<Remnant> REMNANTS = new ArrayList<>();
    private static final List<NativeLava> NATIVE_LAVA = new ArrayList<>();
    private static final List<NativeLava> FIRE_STREAM = new ArrayList<>();
    private static long lavaCleanupTick = Long.MIN_VALUE;
    static final ParticleOptions ICE_CHIP = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState());
    private static ClientLevel world;
    private record Impact(Vec3 point, Vec3 normal, boolean ice, boolean target, float strength) {}
    private record Remnant(Vec3 point, Vec3 ground, boolean ice, long started) {}
    private record NativeLava(Particle particle, long expires) {}
    private BreathVisuals() {}
    static int quality() { return Minecraft.getInstance().options.particles().get().getId(); }
    static void begin(ClientLevel level) {
        if (world != level) {
            REMNANTS.clear(); IMPACTS.clear(); NATIVE_LAVA.clear(); FIRE_STREAM.clear();
            lavaCleanupTick = Long.MIN_VALUE; BUDGET.reset(); world = level;
        }
        if (level != null) {
            BUDGET.begin(level.getGameTime(), quality());
            if (lavaCleanupTick != level.getGameTime()) {
                // A resource reload may clear the engine without ticking/removing our old references.
                NATIVE_LAVA.removeIf(entry -> !entry.particle.isAlive() || level.getGameTime() > entry.expires);
                FIRE_STREAM.removeIf(entry -> !entry.particle.isAlive() || level.getGameTime() > entry.expires);
                lavaCleanupTick = level.getGameTime();
            }
        }
    }
    static boolean ray(ClientLevel level) { begin(level); return BUDGET.ray(); }
    static boolean streamAvailable(ClientLevel level) { begin(level); return BUDGET.available(false); }
    static boolean near(Vec3 point, double radius) { return distanceSquared(point) <= radius * radius; }
    private static double distanceSquared(Vec3 point) {
        var camera = Minecraft.getInstance().getCameraEntity();
        return camera == null ? Double.POSITIVE_INFINITY : camera.position().distanceToSqr(point);
    }
    static void emit(ClientLevel level, ParticleOptions type, Vec3 point, Vec3 velocity, boolean impact, float scale) {
        begin(level);
        boolean core = type == ModParticles.FIRE_CORE.get() || type == ModParticles.FIRE_SPARK.get();
        boolean nativeLava = type == ModParticles.FIRE_EMBER.get() || type == ParticleTypes.LAVA;
        if (core && FIRE_STREAM.size() >= BreathFxTuning.fireCoreLimit(quality())) return;
        // Preserve the actual vanilla particle, including smoke emitted internally by its tick.
        // Bound live parents instead of replacing its lifetime, size, physics or smoke behavior.
        if (nativeLava) {
            int limit = quality() == 0 ? 48 : quality() == 1 ? 24 : 8;
            if (NATIVE_LAVA.size() >= (impact ? limit : limit * 2 / 3)) return;
        }
        double distance = distanceSquared(point);
        // Do not randomly erase the one defining impact flash. Its burst is already quality-scaled.
        if (distance > 64 * 64 || !impact && distance > 32 * 32 && level.random.nextInt(3) != 0
                || !BUDGET.particle(impact)) return;
        var particle = Minecraft.getInstance().particleEngine.createParticle(type, point.x, point.y, point.z,
                velocity.x, velocity.y, velocity.z);
        if (core) {
            if (particle != null) {
                if (particle instanceof FadingBreathParticle layered) layered.visualScale(scale);
                else if (particle instanceof TextureSheetParticle sheet)
                    particle.scale(BreathFxTuning.fireCoreCappedScale(sheet.getQuadSize(0), scale));
                else particle.scale(scale);
                FIRE_STREAM.add(new NativeLava(particle, level.getGameTime() + particle.getLifetime() + 2));
            }
            return;
        }
        if (nativeLava) {
            if (particle != null) NATIVE_LAVA.add(new NativeLava(particle, level.getGameTime() + particle.getLifetime() + 2));
            return; // The vanilla provider supplies its own launch velocity and random size.
        }
        if (type == ParticleTypes.SMOKE) return; // Keep the visible vanilla dark smoke, including alpha/size.
        if (particle instanceof FadingBreathParticle layered) layered.visualScale(scale);
        else if (particle != null && scale != 1) particle.scale(scale);
    }
    static void trail(ClientLevel level, double x, double y, double z) {
        emit(level, ModParticles.FIRE_BREATH.get(), new Vec3(x,y,z), new Vec3(0,.008,0), false, .13F);
    }
    static Vec3 scatter(ClientLevel level, double size) {
        return new Vec3((level.random.nextDouble()*2-1)*size,
                (level.random.nextDouble()*2-1)*size, (level.random.nextDouble()*2-1)*size);
    }
    static void impact(ClientLevel level, Vec3 point, Vec3 normal, boolean ice, boolean target, float strength) {
        begin(level);
        if (near(point,64)) IMPACTS.add(new Impact(point,normal,ice,target,strength),target,level.getGameTime());
    }
    private static void burst(ClientLevel level, Impact hit) {
        Vec3 normal = hit.normal;
        var camera = Minecraft.getInstance().getCameraEntity();
        if (normal.lengthSqr() < .1 && camera != null)
            normal = camera.getEyePosition().subtract(hit.point).normalize();
        Vec3 visible = hit.point.add(normal.scale(hit.target ? .55 : .12));
        int count = BreathFxTuning.burstCount(hit.ice,quality(),BUDGET.remaining(true));
        float size = hit.strength * (hit.target ? 1.35F : 1) * (hit.ice ? .8F : 1);
        emit(level,hit.ice ? ModParticles.ICE_IMPACT.get() : ModParticles.FIRE_IMPACT.get(),
                visible,Vec3.ZERO,true,size);
        for (int i=1;i<count;i++) {
            // Evenly spread the burst around the silhouette instead of hiding it inside the target.
            double y=1-2.0*(i-.5)/(count-1), angle=i*2.399963229728653;
            double ring=Math.sqrt(Math.max(0,1-y*y));
            Vec3 radial=new Vec3(Math.cos(angle)*ring,y,Math.sin(angle)*ring);
            if (!hit.target && radial.dot(normal)<0) radial=radial.subtract(normal.scale(2*radial.dot(normal)));
            Vec3 point=hit.point.add(radial.scale(hit.target ? .35 : .08)).add(normal.scale(.09));
            if(i%(hit.ice ? 6 : 4)==0) {
                emit(level,hit.ice ? ModParticles.ICE_MIST.get() : ParticleTypes.SMOKE,point,
                        radial.scale(.07).add(0,hit.ice ? .005 : .055,0),true,size*.75F);
            } else if(hit.ice && i%3==0) {
                emit(level,ICE_CHIP,point,radial.scale(.34*size).add(normal.scale(.08)),true,.75F);
            } else {
                emit(level,hit.ice ? ModParticles.ICE_SHARD.get() : ModParticles.FIRE_EMBER.get(),point,
                        radial.scale((.24+level.random.nextDouble()*.22)*size).add(0,hit.ice ? .035 : .14,0),true,size);
            }
        }
        Vec3 ground=null;
        if(ray(level)) {
            var trace=level.clip(new ClipContext(hit.point.add(0,.2,0),hit.point.add(0,-3,0),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,Minecraft.getInstance().player));
            if(trace.getType()==HitResult.Type.BLOCK && trace.getDirection()==net.minecraft.core.Direction.UP)
                ground=trace.getLocation().add(0,.05,0);
        }
        if(REMNANTS.size()<48) REMNANTS.add(new Remnant(visible,ground,hit.ice,level.getGameTime()));
    }
    static void tick(ClientLevel level) {
        begin(level);
        // Fresh target impacts first. Residue uses ordinary quota and cannot take the impact reserve.
        for(int i=0;i<4 && BUDGET.remaining(true)>=7;i++) {
            var hit=IMPACTS.poll(level.getGameTime()); if(hit==null)break; burst(level,hit);
        }
        for(var iterator=REMNANTS.iterator();iterator.hasNext();) {
            var r=iterator.next();long age=level.getGameTime()-r.started;
            if(age>(r.ice ? 12 : 16) || age<0){iterator.remove();continue;}
            if(!BreathFxTuning.residueTick(r.ice,age))continue;
            emit(level,r.ice ? ModParticles.ICE_MIST.get() : ParticleTypes.SMOKE,r.point.add(scatter(level,.18)),
                    scatter(level,.025).add(0,r.ice ? -.005 : .045,0),false,.6F);
            if(!r.ice && age<12)emit(level,ModParticles.FIRE_EMBER.get(),r.point.add(scatter(level,.24)),
                    scatter(level,.06).add(0,.07,0),false,.65F);
            if(r.ground!=null) {
                Vec3 ground=r.ground.add((level.random.nextDouble()-.5)*1.1,0,(level.random.nextDouble()-.5)*1.1);
                emit(level,r.ice ? ModParticles.ICE_MIST.get() : ModParticles.FIRE_BREATH.get(),ground,
                        new Vec3(0,.008,0),false,r.ice ? .6F : .42F);
                if(r.ice && age==4)emit(level,ICE_CHIP,ground,new Vec3(0,.07,0),false,.8F);
            }
        }
    }
}
