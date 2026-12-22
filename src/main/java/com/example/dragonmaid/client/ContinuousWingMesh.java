package com.example.dragonmaid.client;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.*;

/** Pre-triangulated shared positions. No animation replay, collision, physics or world-tick work. */
final class ContinuousWingMesh {
    record Rig(String name,String parent,float[] pivot,float[] rotation) {}
    record Anchor(String bone,float[] local) {}
    record Point(int[] anchors,float[] weights) {}
    record Face(int[] vertices,float[] front,float[] back) {}
    record Wing(Anchor[] anchors,Point[] points,Face[] faces) {}
    final String id,modelHash;
    final ResourceLocation model;
    final Rig[] rig;
    final Wing[] wings;
    final Map<String,int[]> hidden;
    final Map<String,Integer> counts;

    private ContinuousWingMesh(String id,ResourceLocation model,String hash,Rig[] rig,Wing[] wings,
                               Map<String,int[]> hidden,Map<String,Integer> counts) {
        this.id=id;this.model=model;this.modelHash=hash;this.rig=rig;this.wings=wings;this.hidden=hidden;this.counts=counts;
    }
    static ContinuousWingMesh parse(JsonObject json) {
        return parse(json,false);
    }
    static ContinuousWingMesh parse(JsonObject json,boolean sharedSurface) {
        require("dragonmaid.continuous_wing.v1".equals(json.get("schema").getAsString()),"schema");
        float[] tex=floats(json.getAsJsonArray("texture_size"),2);require(tex[0]==128&&tex[1]==128,"texture dimensions");
        var rig=new ArrayList<Rig>();var unique=new HashSet<String>();
        for(var item:json.getAsJsonArray("rig")) {
            var b=item.getAsJsonObject();String name=b.get("name").getAsString();require(unique.add(name),"duplicate bone");
            rig.add(new Rig(name,b.get("parent").isJsonNull()?null:b.get("parent").getAsString(),floats(b.getAsJsonArray("origin"),3),floats(b.getAsJsonArray("rotation"),3)));
        }
        var wings=new ArrayList<Wing>();var sides=new HashSet<String>();
        for(var item:json.getAsJsonArray("wings")) {
            var w=item.getAsJsonObject();require(sides.add(w.get("side").getAsString()),"duplicate side");
            var anchors=new ArrayList<Anchor>();
            for(var a:w.getAsJsonArray("anchors")) {var j=a.getAsJsonObject();String name=j.get("bone").getAsString();require(unique.contains(name),"anchor bone");anchors.add(new Anchor(name,floats(j.getAsJsonArray("bone_local"),3)));}
            require(anchors.size()==16,"anchor count");var points=new ArrayList<Point>();
            for(var v:w.getAsJsonArray("vertices")) {
                var j=v.getAsJsonObject();int[] indices=ints(j.getAsJsonArray("anchors"),3,anchors.size());float[] weights=floats(j.getAsJsonArray("weights"),3);
                float total=weights[0]+weights[1]+weights[2];require(Math.abs(total-1)<1e-5,"weights sum");for(float f:weights)require(f>=0&&f<=1,"negative weight");
                points.add(new Point(indices,weights));
            }
            require(points.size()>2&&points.size()<=4096,"vertex count");var faces=new ArrayList<Face>();
            for(var t:w.getAsJsonArray("triangles")) {
                var j=t.getAsJsonObject();int[] v=ints(j.getAsJsonArray("v"),3,points.size());
                require(v[0]!=v[1]&&v[0]!=v[2]&&v[1]!=v[2],"degenerate topology");
                var back=uv(j.getAsJsonArray("uv_back"));
                faces.add(new Face(v,sharedSurface?back:uv(j.getAsJsonArray("uv_front")),back));
            }
            require(!faces.isEmpty()&&faces.size()<=8192,"face count");wings.add(new Wing(anchors.toArray(Anchor[]::new),points.toArray(Point[]::new),faces.toArray(Face[]::new)));
        }
        require(sides.equals(Set.of("left","right")),"both wings required");
        var hidden=new HashMap<String,int[]>();var counts=new HashMap<String,Integer>();
        for(var e:json.getAsJsonObject("hide_cube_counts").entrySet()) {
            int count=e.getValue().getAsInt();require(unique.contains(e.getKey())&&count>0,"membrane bone/cubes");
            int[] indices=ints(json.getAsJsonObject("hide_cube_indices").getAsJsonArray(e.getKey()),-1,count);
            require(indices.length>0,"empty replacement");var distinct=new HashSet<Integer>();for(int i:indices)require(distinct.add(i),"duplicate replacement");
            counts.put(e.getKey(),count);hidden.put(e.getKey(),indices);
        }
        require(hidden.size()==10,"membrane mapping");
        return new ContinuousWingMesh(json.get("profile").getAsString(),new ResourceLocation(json.get("model").getAsString()),json.get("model_sha256").getAsString(),rig.toArray(Rig[]::new),wings.toArray(Wing[]::new),Map.copyOf(hidden),Map.copyOf(counts));
    }
    static void require(boolean value,String message) {if(!value)throw new IllegalArgumentException("Continuous wing: "+message);}
    private static float[] floats(JsonArray a,int size) {require(a.size()==size,"vector size");float[] out=new float[size];for(int i=0;i<size;i++){out[i]=a.get(i).getAsFloat();require(Float.isFinite(out[i]),"nonfinite number");}return out;}
    private static int[] ints(JsonArray a,int size,int bound) {require(size<0||a.size()==size,"indices size");int[] out=new int[a.size()];for(int i=0;i<out.length;i++){out[i]=a.get(i).getAsInt();require(out[i]>=0&&out[i]<bound,"index range");}return out;}
    private static float[] uv(JsonArray a) {require(a.size()==3,"UV corners");float[] out=new float[6];for(int i=0;i<3;i++){var v=floats(a.get(i).getAsJsonArray(),2);for(int j=0;j<2;j++){require(v[j]>=0&&v[j]<=128.0001,"UV range");out[i*2+j]=v[j]/128;}}return out;}

    Bound bind(BakedGeoModel baked) {
        var bones=new ArrayList<GeoBone>();for(var b:baked.topLevelBones())flatten(b,bones);
        require(baked.topLevelBones().size()==1,"one complete root");require(bones.size()==rig.length,"rig bone count");
        var names=new HashMap<String,GeoBone>();for(var b:bones)require(names.put(b.getName(),b)==null,"duplicate baked bone");
        for(var expected:rig) {
            var bone=names.get(expected.name);require(bone!=null,"missing bone "+expected.name);
            require(Objects.equals(expected.parent,bone.getParent()==null?null:bone.getParent().getName()),"parent "+expected.name);
            require(near(bone.getPivotX(),expected.pivot[0])&&near(bone.getPivotY(),expected.pivot[1])&&near(bone.getPivotZ(),expected.pivot[2]),"pivot "+expected.name);
            var bind=bone.getInitialSnapshot();
            require(bind!=null,"missing bind pose "+expected.name);
            require(near(bind.getRotX(),(float)Math.toRadians(expected.rotation[0]))&&near(bind.getRotY(),(float)Math.toRadians(expected.rotation[1]))&&near(bind.getRotZ(),(float)Math.toRadians(expected.rotation[2])),"rotation "+expected.name);
        }
        var cubes=Collections.newSetFromMap(new IdentityHashMap<GeoCube,Boolean>());
        for(var e:hidden.entrySet()) {var bone=names.get(e.getKey());require(bone.getCubes().size()==counts.get(e.getKey()),"cube count "+e.getKey());for(int i:e.getValue())cubes.add(bone.getCubes().get(i));}
        return new Bound(this,bones,names,cubes);
    }
    private static void flatten(GeoBone b,List<GeoBone> out) {out.add(b);for(var c:b.getChildBones())flatten(c,out);}
    private static boolean near(float a,float b) {return Math.abs(a-b)<1e-4;}

    static final class Bound {
        final ContinuousWingMesh mesh;
        final GeoBone[] bones;
        final int[] parents;
        final int[] usedBones;
        final Matrix4f[] matrices;
        final int[][] anchorBones;
        final float[][] anchors,positions;
        private final float[][] drawPositions;
        final Set<GeoCube> hiddenCubes;
        final GeoBone[] membraneBones;
        private final Vector3f temp=new Vector3f();
        private final Vector4f drawPosition = new Vector4f();
        private final float[] previousTransforms;
        private final float[][] faceNormals;
        private boolean positionsValid;
        Bound(ContinuousWingMesh mesh,List<GeoBone> bones,Map<String,GeoBone> names,Set<GeoCube> cubes) {
            this.mesh=mesh;this.bones=bones.toArray(GeoBone[]::new);hiddenCubes=cubes;
            membraneBones=mesh.hidden.keySet().stream().map(names::get).toArray(GeoBone[]::new);
            var indices=new IdentityHashMap<GeoBone,Integer>();for(int i=0;i<this.bones.length;i++)indices.put(this.bones[i],i);
            parents=new int[bones.size()];matrices=new Matrix4f[bones.size()];
            for(int i=0;i<parents.length;i++){parents[i]=this.bones[i].getParent()==null?-1:indices.get(this.bones[i].getParent());matrices[i]=new Matrix4f();require(parents[i]<i,"parent order");}
            anchorBones=new int[2][];anchors=new float[2][];positions=new float[2][];drawPositions=new float[2][];
            for(int w=0;w<2;w++){var wing=mesh.wings[w];anchorBones[w]=new int[wing.anchors.length];anchors[w]=new float[wing.anchors.length*3];positions[w]=new float[wing.points.length*3];drawPositions[w]=new float[positions[w].length];for(int a=0;a<wing.anchors.length;a++)anchorBones[w][a]=indices.get(names.get(wing.anchors[a].bone));}
            var ancestors = new BitSet(bones.size());
            for (int[] wing : anchorBones) for (int anchor : wing)
                for (int i = anchor; i >= 0 && !ancestors.get(i); i = parents[i]) ancestors.set(i);
            usedBones = ancestors.stream().toArray();
            previousTransforms = new float[usedBones.length * 9];
            faceNormals = new float[][]{new float[mesh.wings[0].faces.length * 3],
                    new float[mesh.wings[1].faces.length * 3]};
        }
        /** Actual final GeoBone transforms in Gecko model space; scratch arrays are reused, never entity-keyed. */
        boolean update() {
            for(var bone:membraneBones) {
                if(bone.isHidden())return false;
                for(var parent=bone.getParent();parent!=null;parent=parent.getParent())if(parent.isHidingChildren())return false;
            }
            boolean changed = !positionsValid;
            int cursor = 0;
            for (int i : usedBones) {
                GeoBone bone = bones[i];
                changed |= remember(cursor++, bone.getPosX());
                changed |= remember(cursor++, bone.getPosY());
                changed |= remember(cursor++, bone.getPosZ());
                changed |= remember(cursor++, bone.getRotX());
                changed |= remember(cursor++, bone.getRotY());
                changed |= remember(cursor++, bone.getRotZ());
                changed |= remember(cursor++, bone.getScaleX());
                changed |= remember(cursor++, bone.getScaleY());
                changed |= remember(cursor++, bone.getScaleZ());
            }
            if (!changed) return true;
            positionsValid = false;
            for(int i : usedBones) {
                GeoBone b=bones[i];Matrix4f m=matrices[i];if(parents[i]<0)m.identity();else m.set(matrices[parents[i]]);
                m.translate(-b.getPosX()/16,b.getPosY()/16,b.getPosZ()/16).translate(b.getPivotX()/16,b.getPivotY()/16,b.getPivotZ()/16)
                        .rotateZYX(b.getRotZ(),b.getRotY(),b.getRotX()).scale(b.getScaleX(),b.getScaleY(),b.getScaleZ())
                        .translate(-b.getPivotX()/16,-b.getPivotY()/16,-b.getPivotZ()/16);
                if(!m.isFinite())return false;
            }
            for(int w=0;w<2;w++) {
                Wing wing=mesh.wings[w];float[] a=anchors[w],p=positions[w];
                for(int i=0;i<wing.anchors.length;i++) {
                    Anchor anchor=wing.anchors[i];GeoBone bone=bones[anchorBones[w][i]];
                    // BB -> exported geo flips X; Gecko's bake flips X back. No second reflection here.
                    matrices[anchorBones[w][i]].transformPosition((bone.getPivotX()+anchor.local[0])/16,(bone.getPivotY()+anchor.local[1])/16,(bone.getPivotZ()+anchor.local[2])/16,temp);
                    a[i*3]=temp.x;a[i*3+1]=temp.y;a[i*3+2]=temp.z;
                }
                for(int i=0;i<wing.points.length;i++) {
                    Point v=wing.points[i];for(int axis=0;axis<3;axis++){float sum=0;for(int k=0;k<3;k++)sum+=a[v.anchors[k]*3+axis]*v.weights[k];if(!Float.isFinite(sum))return false;p[i*3+axis]=sum;}
                }
                updateNormals(wing.faces, p, faceNormals[w]);
            }
            positionsValid = true;
            return true;
        }

        private boolean remember(int index, float value) {
            boolean changed = previousTransforms[index] != value;
            previousTransforms[index] = value;
            return changed;
        }

        private static void updateNormals(Face[] faces, float[] p, float[] normals) {
            int index = 0;
            for (var face : faces) {
                int a = face.vertices[0] * 3, b = face.vertices[1] * 3, c = face.vertices[2] * 3;
                float x1 = p[b] - p[a], y1 = p[b + 1] - p[a + 1], z1 = p[b + 2] - p[a + 2];
                float x2 = p[c] - p[a], y2 = p[c + 1] - p[a + 1], z2 = p[c + 2] - p[a + 2];
                float nx = y1 * z2 - z1 * y2, ny = z1 * x2 - x1 * z2, nz = x1 * y2 - y1 * x2;
                float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (length < 1e-10) nx = ny = nz = 0;
                else {
                    nx /= length;
                    ny /= length;
                    nz /= length;
                }
                normals[index++] = nx;
                normals[index++] = ny;
                normals[index++] = nz;
            }
        }
        void draw(PoseStack pose,VertexConsumer out,int light,int overlay,float red,float green,float blue,float alpha) {
            var matrix = pose.last();
            var batch = DragonVertexBatch.target(out);
            int color = DragonVertexBatch.color(red, green, blue, alpha);
            for (int w = 0; w < 2; w++) {
                float[] p = positions[w], draw = drawPositions[w];
                // One transform per shared point, including points reused by both UV faces.
                for (int i = 0; i < p.length; i += 3) {
                    matrix.pose().transform(drawPosition.set(p[i], p[i + 1], p[i + 2], 1));
                    draw[i] = drawPosition.x;
                    draw[i + 1] = drawPosition.y;
                    draw[i + 2] = drawPosition.z;
                }
                float[] normals = faceNormals[w];
                int normalIndex = 0;
                for (var face : mesh.wings[w].faces) {
                    int a = face.vertices[0] * 3, b = face.vertices[1] * 3, c = face.vertices[2] * 3;
                    float nx = normals[normalIndex++], ny = normals[normalIndex++], nz = normals[normalIndex++];
                    if (nx == 0 && ny == 0 && nz == 0) continue;
                    matrix.normal().transform(temp.set(nx, ny, nz));
                    nx = temp.x; ny = temp.y; nz = temp.z;
                    // Source CCW side is south/back. Reverse front winding and normal together.
                    if (batch != null) {
                        int back = DragonVertexBatch.normal(nx, ny, nz);
                        int front = DragonVertexBatch.normal(-nx, -ny, -nz);
                        emitBatch(batch, draw, a, face.back, 0, color, overlay, light, back);
                        emitBatch(batch, draw, b, face.back, 2, color, overlay, light, back);
                        emitBatch(batch, draw, c, face.back, 4, color, overlay, light, back);
                        emitBatch(batch, draw, c, face.back, 4, color, overlay, light, back);
                        emitBatch(batch, draw, a, face.front, 0, color, overlay, light, front);
                        emitBatch(batch, draw, c, face.front, 4, color, overlay, light, front);
                        emitBatch(batch, draw, b, face.front, 2, color, overlay, light, front);
                        emitBatch(batch, draw, b, face.front, 2, color, overlay, light, front);
                        continue;
                    }
                    emit(out, draw, a, face.back, 0, nx, ny, nz, light, overlay, red, green, blue, alpha);
                    emit(out, draw, b, face.back, 2, nx, ny, nz, light, overlay, red, green, blue, alpha);
                    emit(out, draw, c, face.back, 4, nx, ny, nz, light, overlay, red, green, blue, alpha);
                    emit(out, draw, c, face.back, 4, nx, ny, nz, light, overlay, red, green, blue, alpha);
                    emit(out, draw, a, face.front, 0, -nx, -ny, -nz, light, overlay, red, green, blue, alpha);
                    emit(out, draw, c, face.front, 4, -nx, -ny, -nz, light, overlay, red, green, blue, alpha);
                    emit(out, draw, b, face.front, 2, -nx, -ny, -nz, light, overlay, red, green, blue, alpha);
                    emit(out, draw, b, face.front, 2, -nx, -ny, -nz, light, overlay, red, green, blue, alpha);
                }
            }
            if (batch != null) DragonVertexBatch.flush(batch);
        }
        private static void emitBatch(BufferBuilder batch, float[] p, int index, float[] uv, int corner,
                int color, int overlay, int light, int normal) {
            DragonVertexBatch.vertex(batch, p[index], p[index + 1], p[index + 2], uv[corner], uv[corner + 1],
                    color, overlay, light, normal);
        }
        private static void emit(VertexConsumer out, float[] p, int index, float[] uv, int corner,
                                 float nx, float ny, float nz, int light, int overlay, float r, float g, float b, float alpha) {
            out.vertex(p[index], p[index + 1], p[index + 2], r, g, b, alpha,
                    uv[corner], uv[corner + 1], overlay, light, nx, ny, nz);
        }
    }
}
