package com.example.dragonmaid.client;

import com.example.dragonmaid.appearance.Appearance;
import com.example.dragonmaid.appearance.Appearance.Slot;
import com.example.dragonmaid.appearance.Appearance.Variant;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;

/** A bounded cache per palette and outfit. Never write to shared GeckoLib bones or source textures. */
final class WardrobeTextures implements ResourceManagerReloadListener {
    static final WardrobeTextures INSTANCE = new WardrobeTextures();
    private record Key(String target, Appearance look, ResourceLocation original, ResourceLocation worn) {}
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("DragonMaidWardrobe");
    private final Map<Key,Skin> skins = new LinkedHashMap<>(32,0.75F,true);
    private final Map<Variant,ResourceLocation> wingTextures = new HashMap<>();

    static final class Skin {
        final ResourceLocation texture;
        final BakedGeoModel face, horns, chest;
        private GeoCube headSource;
        private List<GeoCube> head;
        private ScaledWingPattern scaledWing;
        private Map<GeoBone,List<GeoCube>> localScales;
        Skin(ResourceLocation texture,BakedGeoModel face,BakedGeoModel horns,BakedGeoModel chest) {
            this.texture=texture;
            this.face=face;
            this.horns=horns;
            this.chest=chest;
        }
        List<GeoCube> cubes(GeoBone bone) {
            String name=bone.getName();
            if(localScales!=null && (name.startsWith("horn_") || name.startsWith("tail_")))
                return localScales.computeIfAbsent(bone,WardrobeTextures::separateScales);
            if (scaledWing!=null && name.startsWith("wing_")) return scaledWing.cubes(bone);
            if (chest!=null && (name.equals("Chest") || name.equals("Chest2")))
                return chest.getBone(name).map(GeoBone::getCubes).orElse(bone.getCubes());
            if (horns!=null && (name.equals("horn_left") || name.equals("horn_right")))
                return horns.getBone(name).orElseThrow().getCubes();
            if (face!=null) {
                if (name.equals("sleep_eyelids")) return face.getBone(name).orElseThrow().getCubes();
                if (name.equals("Head") && !bone.getCubes().isEmpty()) {
                    var original=bone.getCubes().get(0);
                    if (original!=headSource) {
                        var quads=original.quads().clone();
                        for(int i=0;i<quads.length;i++)
                            if (quads[i]!=null && quads[i].direction()==Direction.NORTH) quads[i]=null;
                        var parts=new ArrayList<>(bone.getCubes());
                        parts.set(0,new GeoCube(quads,original.pivot(),original.rotation(),original.size(),
                                original.inflate(),original.mirror()));
                        // The replacement plane uses Head-local coordinates and the same face UV.
                        parts.addAll(face.getBone("appearance_face_front").orElseThrow().getCubes());
                        head=parts;
                        headSource=original;
                    }
                    return head;
                }
            }
            return bone.getCubes();
        }
    }
    // III/IV have smaller horns and tails than V. Keep their geometry and move only
    // the shared 8x8 texture patch away from the wing bones. Never edit baked models.
    private static final int TAIL_ROW=112;
    private static List<GeoCube> separateScales(GeoBone bone) {
        int row=bone.getName().startsWith("tail_")?TAIL_ROW:0;
        return bone.getCubes().stream().map(cube -> {
            var faces=cube.quads().clone();
            boolean changed=false;
            for(int i=0;i<faces.length;i++) {
                var face=faces[i];
                if(face==null) continue;
                var vertices=face.vertices().clone();
                boolean shared=true;
                for(var v:vertices) if(v.texU()<64F/128 || v.texU()>72F/128 || v.texV()>8F/128) shared=false;
                if(!shared) continue;
                for(int j=0;j<vertices.length;j++) {
                    var v=vertices[j];
                    vertices[j]=new GeoVertex(v.position(),v.texU()-64F/128,v.texV()+row/128F);
                }
                faces[i]=new GeoQuad(vertices,face.normal(),face.direction());
                changed=true;
            }
            return changed?new GeoCube(faces,cube.pivot(),cube.rotation(),cube.size(),cube.inflate(),cube.mirror()):cube;
        }).toList();
    }
    @Override public void onResourceManagerReload(ResourceManager manager) {
        skins.forEach(WardrobeTextures::release);
        skins.clear();
        wingTextures.forEach((part,id) -> {
            if (part.pattern()!=null && !id.toString().equals(part.texture()))
                Minecraft.getInstance().getTextureManager().release(id);
        });
        wingTextures.clear();
    }
    ResourceLocation wingTexture(Variant part) {
        return wingTextures.computeIfAbsent(part,v -> {
            var original=new ResourceLocation(v.texture());
            if (v.pattern()==null) return original;
            // Preserve the part's silhouette, filling untouched edge pixels from the original.
            NativeImage image=null;
            try (var pattern=read(v.pattern())) {
                image=read(v.texture());
                for(int y=0;y<128;y++) for(int x=0;x<128;x++) {
                    int color=pattern.getPixelRGBA(x,y);
                    if((color>>>24)!=0 && (image.getPixelRGBA(x,y)>>>24)!=0) image.setPixelRGBA(x,y,color);
                }
                var id=Minecraft.getInstance().getTextureManager().register("dragonmaid_wing",new DynamicTexture(image));
                image=null;
                return id;
            } catch(IOException | RuntimeException error) {
                LOG.warn("Cannot apply wing pattern {}: {}",v.pattern(),error.toString());
                return original;
            } finally {
                if(image!=null) image.close();
            }
        });
    }
    private static void release(Key key,Skin skin) {
        if (!key.worn.equals(skin.texture)) Minecraft.getInstance().getTextureManager().release(skin.texture);
    }
    Skin resolve(FemaleDragonAssets assets,int stage,int color,Appearance look,ResourceLocation worn) {
        if (look.parts().isEmpty()) return null;
        int species=switch(assets.species) {case "fire" -> 0; case "ice" -> 1; default -> 2;};
        var key=new Key(Appearance.key(species,assets.male,stage,color),look,assets.texture(stage,color),worn);
        var cached=skins.get(key);
        if(cached!=null) return cached;
        var skin=build(key);
        if(skins.size()>=128) {
            var oldest=skins.keySet().iterator().next();
            release(oldest,skins.remove(oldest));
        }
        skins.put(key,skin);
        return skin;
    }
    private static NativeImage read(String file) throws IOException {
        try (var stream=Minecraft.getInstance().getResourceManager().open(new ResourceLocation(file))) {
            var image=NativeImage.read(NativeImage.Format.RGBA,stream);
            if (image.getWidth()==128 && image.getHeight()==128) return image;
            image.close();
            throw new IOException("Expected 128x128: "+file);
        }
    }
    private static void overlay(NativeImage dst,String path,String mask) throws IOException {
        try (var layer=read(path); var clear=mask==null?null:read(mask)) {
            for(int y=0;y<128;y++) for(int x=0;x<128;x++) {
                int p=layer.getPixelRGBA(x,y);
                if((p>>>24)!=0) dst.setPixelRGBA(x,y,p);
                else if(clear!=null && (clear.getPixelRGBA(x,y)&0x00ffffff)==0x00ffffff) dst.setPixelRGBA(x,y,0);
            }
        }
    }
    private static BakedGeoModel model(String path,String... required) {
        if(path==null) return null;
        var geo=GeckoLibCache.getBakedModels().get(new ResourceLocation(path));
        if (geo==null) return null;
        for (String bone : required)
            if(geo.getBone(bone).filter(b -> !b.getCubes().isEmpty()).isEmpty()) return null;
        return geo;
    }
    private static boolean isolate(Variant part) { return part!=null && part.isolate(); }
    private static boolean sheet(Variant part) { return part!=null && part.sheetLabel()!=null; }

    // Native 128px sheets keep the original geometry and eyelids. Copy transparent texels
    // too, so an uncovered face can clear the lower head overlay without changing the hair.
    private static void applySheet(NativeImage dst,Variant part,Slot slot,boolean scarfUV) throws IOException {
        try(var src=read(part.texture())) {
            for(int y=0;y<16;y++) for(int x=0;x<64;x++) {
                boolean face=x>=8 && x<16 && y>=10;
                // The wrap occupies the underside and the last three rows of the outer head.
                if(scarfUV && ((x>=48 && x<56 && y<8) || (x>=32 && y>=13))) face=true;
                if(face==(slot==Slot.FACE)) dst.setPixelRGBA(x,y,src.getPixelRGBA(x,y));
            }
            if(slot==Slot.FACE)
                for(int y=96;y<100;y++) for(int x=64;x<72;x++) dst.setPixelRGBA(x,y,src.getPixelRGBA(x,y));
        }
    }
    private static Skin build(Key k) {
        var target=Appearance.target(k.target);
        var look=k.look.resolved(k.target);
        if(target==null || look.parts().isEmpty()) return new Skin(k.worn,null,null,null);
        var wing=Appearance.variant(look.id(Slot.WING),k.target);
        if(wing!=null && wing.membrane()!=null && look.parts().size()==1) return new Skin(k.worn,null,null,null);
        // A broken optional layer falls back independently. Keep the saved choice intact.
        for (int retry=0;retry<=Slot.values().length;retry++) {
            var layers=new EnumMap<Slot,Variant>(Slot.class);
            for (var part:look.parts().entrySet()) layers.put(part.getKey(),Appearance.variant(part.getValue(),k.target));
            var hair=Appearance.style(look.id(Slot.HAIR));
            var ear=hair==null?null:Appearance.variant(hair.ear(),k.target);
            var horn=hair==null?null:Appearance.variant(hair.horn(),k.target);
            var face=layers.get(Slot.FACE);
            var tail=layers.get(Slot.TAIL);
            boolean separate=horn!=null || isolate(tail);
            Slot loading=null;
            NativeImage result=null;
            ScaledWingPattern scaledWing=null;
            try(var original=read(k.original.toString())) {
                boolean nativeParts=layers.values().stream().allMatch(v -> sheet(v) || v.membrane()!=null);
                result=read(nativeParts?k.original.toString():target.base());
                var outfit=layers.get(Slot.OUTFIT);
                var chest=layers.get(Slot.CHEST);
                BakedGeoModel shape=null;
                if(chest!=null) {
                    loading=Slot.CHEST;
                    shape=k.target.startsWith("ice_female_5_") ? model(chest.model(),"Chest","Chest2") : model(chest.model(),"Chest");
                    if(shape==null) throw new IOException("Missing chest geometry");
                    if(outfit==null) overlay(result,chest.texture(),null);
                }
                // The two masks follow actual body faces. A rectangular sheet copy would also erase ice tail UVs.
                for(Slot slot:List.of(Slot.OUTFIT,Slot.LEGS)) {
                    var part=layers.get(slot);
                    loading=part==null?null:slot;
                    if(part!=null) overlay(result,part.texture(),part.mask());
                    else if(!nativeParts) {
                        String fallback=slot==Slot.OUTFIT?target.outfit():target.legs();
                        if(fallback!=null) overlay(result,fallback,null);
                    }
                }
                boolean scarfUV=k.target.startsWith("fire_male_") && k.target.endsWith("_red");
                for(Slot slot:List.of(Slot.HAIR,Slot.WING,Slot.TAIL)) {
                    loading=slot;
                    var piece=layers.get(slot);
                    if(sheet(piece)) applySheet(result,piece,slot,scarfUV);
                    else if(slot==Slot.WING && piece!=null && Appearance.style(look.id(slot)).inherited(k.target)) {
                        try (var source=read(piece.texture())) {
                            // Only these Triode palettes change just the wing hands.
                            boolean hands=look.id(slot).equals("dragonmaid:wing_trial") &&
                                    k.target.startsWith("fire_") && !k.target.endsWith("_red");
                            scaledWing=ScaledWingPattern.apply(result,source,k.target,hands);
                        }
                    }
                    else if(piece!=null && piece.membrane()==null) overlay(result,piece.texture(),piece.mask());
                }
                loading=Slot.HAIR;
                if(ear!=null) overlay(result,ear.texture(),null);
                BakedGeoModel horns=null, eyes=null;
                boolean useLocalScales=separate && !k.target.contains("_5_");
                if(useLocalScales) {
                    for(int y=0;y<8;y++) for(int x=0;x<8;x++) {
                        result.setPixelRGBA(x,TAIL_ROW+y,result.getPixelRGBA(64+x,y));
                        int base=original.getPixelRGBA(64+x,y);
                        result.setPixelRGBA(64+x,y,base);
                        result.setPixelRGBA(x,y,base);
                    }
                    if(horn!=null) overlay(result,horn.texture(),null);
                } else if(separate) {
                    loading=horn!=null?Slot.HAIR:Slot.TAIL;
                    horns=model(target.hornModel(),"horn_left","horn_right");
                    if(horns==null) throw new IOException("Missing isolated horn bones");
                    overlay(result,horn==null?target.horn():horn.texture(),null);
                }
                if(sheet(face)) {
                    loading=Slot.FACE;
                    applySheet(result,face,Slot.FACE,scarfUV);
                } else if(face!=null) {
                    loading=Slot.FACE;
                    eyes=model(face.model(),"appearance_face_front","sleep_eyelids");
                    if(eyes==null) throw new IOException("Missing face or eyelid bones");
                    int[][] corners=new int[2][face.caps()];
                    for(int x=0;x<2;x++) for(int y=0;y<face.caps();y++)
                        corners[x][y]=result.getPixelRGBA(8+7*x,13+y);
                    overlay(result,face.texture(),null);
                    for(int x=0;x<2;x++) {
                        for(int y=0;y<face.caps();y++) result.setPixelRGBA(72+x,96+y,corners[x][y]);
                        int u=10+3*x;
                        for(int v=12;v<=14;v++) result.setPixelRGBA(u,v,original.getPixelRGBA(u,Math.min(v,13)));
                    }
                }
                loading=null;
                // The equipped Frosttide fin owns only pixels changed by its own stage texture.
                if(!k.original.equals(k.worn)) try(var equipped=read(k.worn.toString())) {
                    for(int y=0;y<128;y++) for(int x=0;x<128;x++) {
                        int pixel=equipped.getPixelRGBA(x,y);
                        if(pixel!=original.getPixelRGBA(x,y)) result.setPixelRGBA(x,y,pixel);
                    }
                }
                var id=Minecraft.getInstance().getTextureManager().register("dragonmaid_wardrobe",new DynamicTexture(result));
                result=null;
                var skin=new Skin(id,eyes,horns,shape);
                skin.scaledWing=scaledWing;
                if(useLocalScales) skin.localScales=new IdentityHashMap<>();
                return skin;
            } catch(IOException | RuntimeException error) {
                LOG.warn("Cannot compose {} slot {}: {}",k.target,loading,error.toString());
                if(loading==null || look.id(loading).isEmpty()) break;
                look=look.with(loading,"");
            } finally {
                if(result!=null) result.close();
            }
        }
        return new Skin(k.worn,null,null,null);
    }
}
