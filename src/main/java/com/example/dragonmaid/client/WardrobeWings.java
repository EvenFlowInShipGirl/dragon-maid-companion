package com.example.dragonmaid.client;

import com.example.dragonmaid.appearance.Appearance.Variant;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animation.Animation;

/** A separate rig and atlas. Shared GeckoLib models must never be edited on a fitting screen. */
final class WardrobeWings {
    record Rest(String phase, double tick, double length) {
        static Rest of(Animation clip, double tick) {
            String name=clip.name();
            return new Rest(name.substring(name.lastIndexOf('.')+1),tick,clip.length());
        }
    }
    private final Map<String,Pair> pairs=new HashMap<>();
    private final Set<ContinuousWingMesh> invalid=new HashSet<>();
    private BakedGeoModel host;

    void clear() { pairs.clear(); invalid.clear(); host=null; }

    Pair prepare(Variant v,BakedGeoModel body,Rest rest) {
        if(v==null || v.membrane()==null) return null;
        if(body!=host) { clear(); host=body; }
        var profile=ContinuousWingResources.INSTANCE.get(new ResourceLocation(v.membrane()));
        if(profile==null || invalid.contains(profile) || !profile.model.toString().equals(v.model())) return null;
        var source=GeckoLibCache.getBakedModels().get(profile.model);
        if(source==null) return null;
        var pair=pairs.get(v.membrane());
        if(pair==null || pair.profile!=profile || pair.source!=source) {
            try {
                pair=new Pair(body,source,profile,v);
                pairs.put(v.membrane(),pair);
            } catch(IllegalArgumentException e) {
                invalid.add(profile);
                org.slf4j.LoggerFactory.getLogger("DragonMaidWings").warn("Cannot fit {}: {}",v.model(),e.getMessage());
                return null;
            }
        }
        pair.pose(rest);
        return pair.bound.update()?pair:null;
    }

    static final class Pair {
        final GeoBone root;
        final ContinuousWingMesh.Bound bound;
        final ContinuousWingMesh profile;
        final BakedGeoModel source;
        private final List<GeoBone> bones=new ArrayList<>();
        private final GeoBone[] drivers;
        private final SharedAnimationPose rig;
        private final float[] frame;
        private final Animation enter,hold,exit,settle,sleep,lift;

        Pair(BakedGeoModel host,BakedGeoModel source,ContinuousWingMesh profile,Variant v) {
            this.profile=profile;
            this.source=source;
            root=copy(source.topLevelBones().get(0),null);
            bound=profile.bind(new BakedGeoModel(List.of(root),source.properties()));
            rig=new SharedAnimationPose(bones);
            frame=rig.buffer();
            drivers=new GeoBone[bones.size()];
            for(int i=0;i<bones.size();i++) {
                String name=bones.get(i).getName();
                drivers[i]=host.getBone(name).orElse(null);
                ContinuousWingMesh.require(drivers[i]!=null || name.startsWith("wing_distal_"),"host bone "+name);
            }
            var clips=GeckoLibCache.getBakedAnimations().get(new ResourceLocation(v.rest()));
            ContinuousWingMesh.require(clips!=null,"rest animation file");
            String prefix=v.prefix()+"_";
            enter=clips.getAnimation(prefix+"enter");
            hold=clips.getAnimation(prefix+"hold");
            exit=clips.getAnimation(prefix+"exit");
            boolean regular=v.sleep().equals("regular");
            String lying=prefix+v.sleep()+"_";
            settle=regular?null:clips.getAnimation(lying+"settle");
            sleep=regular?hold:clips.getAnimation(lying+"hold");
            lift=regular?null:clips.getAnimation(lying+"lift");
            ContinuousWingMesh.require(enter!=null && hold!=null && exit!=null && sleep!=null &&
                    (regular || (settle!=null && lift!=null)),"rest animation clips");
        }

        private GeoBone copy(GeoBone from,GeoBone parent) {
            var b=new GeoBone(parent,from.getName(),from.getMirror(),from.getInflate(),from.shouldNeverRender(),from.getReset());
            b.setPivotX(from.getPivotX()); b.setPivotY(from.getPivotY()); b.setPivotZ(from.getPivotZ());
            b.updateRotation(from.getRotX(),from.getRotY(),from.getRotZ());
            b.updatePosition(from.getPosX(),from.getPosY(),from.getPosZ());
            b.updateScale(from.getScaleX(),from.getScaleY(),from.getScaleZ());
            b.getCubes().addAll(from.getCubes());
            b.saveInitialSnapshot();
            bones.add(b);
            for(var child:from.getChildBones()) b.getChildBones().add(copy(child,b));
            return b;
        }

        private void sequence(Rest rest,Animation first,Animation second) {
            if(first==null) { first=second; second=null; }
            if(first==null) { rig.sample(hold,rest.tick(),frame); return; }
            double time=rest.tick()/Math.max(1,rest.length())*(first.length()+(second==null?0:second.length()));
            if(second!=null && time>=first.length()) rig.sampleOnce(second,time-first.length(),frame);
            else rig.sampleOnce(first,time,frame);
        }
        void pose(Rest rest) {
            if(rest!=null) {
                switch(rest.phase()) {
                    case "sit_enter" -> sequence(rest,enter,null);
                    case "sit_exit" -> sequence(rest,exit,null);
                    case "sit_sleep_enter" -> sequence(rest,settle,null);
                    case "sleep_sit_exit" -> sequence(rest,lift,null);
                    case "sleep_enter" -> sequence(rest,enter,settle);
                    case "sleep_exit" -> sequence(rest,lift,exit);
                    case "sleep" -> rig.sample(sleep,rest.tick(),frame);
                    default -> rig.sample(hold,rest.tick(),frame);
                }
                rig.apply(frame);
            }
            // Match final body transforms. In motion copy rotation deltas, not the old wing's bind angles.
            for(int i=0;i<bones.size();i++) {
                var from=drivers[i];
                var to=bones.get(i);
                if(rest!=null && to.getName().startsWith("wing_")) continue;
                if(from==null) {
                    var bind=to.getInitialSnapshot();
                    to.updateRotation(bind.getRotX(),bind.getRotY(),bind.getRotZ());
                    to.updatePosition(bind.getOffsetX(),bind.getOffsetY(),bind.getOffsetZ());
                    to.updateScale(bind.getScaleX(),bind.getScaleY(),bind.getScaleZ());
                    continue;
                }
                var a=from.getInitialSnapshot();
                var b=to.getInitialSnapshot();
                to.updateRotation(b.getRotX()+from.getRotX()-a.getRotX(),
                        b.getRotY()+from.getRotY()-a.getRotY(),b.getRotZ()+from.getRotZ()-a.getRotZ());
                to.updatePosition(from.getPosX(),from.getPosY(),from.getPosZ());
                to.updateScale(from.getScaleX(),from.getScaleY(),from.getScaleZ());
            }
        }
    }
}
