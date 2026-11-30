package com.example.dragonmaid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;

/** Captures original ModelPart output and cuts at joints, interpolating its existing UVs. */
final class ArticulatedArmorMesh {
    record Vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        Vertex between(Vertex b, float t) {
            return new Vertex(x+(b.x-x)*t, y+(b.y-y)*t, z+(b.z-z)*t, u+(b.u-u)*t, v+(b.v-v)*t, nx,ny,nz);
        }
    }
    final List<Vertex> vertices;
    private ArticulatedArmorMesh(List<Vertex> vertices) { this.vertices = List.copyOf(vertices); }

    static List<Vertex> capture(ModelPart part) {
        // Only owned models are passed here. Child ornaments retain their authored transforms.
        part.x = part.y = part.z = part.xRot = part.yRot = part.zRot = 0;
        var output = new Capture();
        part.render(new PoseStack(), output, 0, OverlayTexture.NO_OVERLAY);
        return List.copyOf(output.vertices);
    }

    static ArticulatedArmorMesh slice(List<Vertex> source, float fromPixels, float toPixels, float originPixels) {
        var result = new ArrayList<Vertex>();
        for (int i=0; i<source.size(); i+=4) {
            List<Vertex> polygon = new ArrayList<>(source.subList(i,i+4));
            polygon = clip(polygon, fromPixels/16, true);
            polygon = clip(polygon, toPixels/16, false);
            if (polygon.size() == 4) {
                // Native QUADS use the same 0-2 diagonal as the triangle fan below.
                for (Vertex v : polygon)
                    result.add(new Vertex(v.x, v.y-originPixels/16, v.z,v.u,v.v,v.nx,v.ny,v.nz));
                continue;
            }
            // RenderType armor uses QUADS: a repeated final vertex encodes each triangle.
            for (int t=1; t+1<polygon.size(); t++) for (int index : new int[]{0,t,t+1,t+1}) {
                Vertex v=polygon.get(index);
                result.add(new Vertex(v.x, v.y-originPixels/16, v.z,v.u,v.v,v.nx,v.ny,v.nz));
            }
        }
        return new ArticulatedArmorMesh(result);
    }

    private static List<Vertex> clip(List<Vertex> polygon, float boundary, boolean lower) {
        var out = new ArrayList<Vertex>();
        if (polygon.isEmpty()) return out;
        Vertex a=polygon.get(polygon.size()-1);
        boolean aIn=lower ? a.y>=boundary : a.y<=boundary;
        for (Vertex b:polygon) {
            boolean bIn=lower ? b.y>=boundary : b.y<=boundary;
            if(aIn!=bIn) out.add(a.between(b,(boundary-a.y)/(b.y-a.y)));
            if(bIn) out.add(b);
            a=b; aIn=bIn;
        }
        return out;
    }

    void render(PoseStack pose, VertexConsumer output, int light) {
        render(pose, output, light, 1, 1, 1);
    }

    void render(PoseStack pose, VertexConsumer output, int light, float red, float green, float blue) {
        var p=new Vector3f(); var n=new Vector3f();
        for(Vertex v:vertices) {
            pose.last().pose().transformPosition(p.set(v.x,v.y,v.z));
            pose.last().normal().transform(n.set(v.nx,v.ny,v.nz)).normalize();
            output.vertex(p.x,p.y,p.z,red,green,blue,1,v.u,v.v,OverlayTexture.NO_OVERLAY,light,n.x,n.y,n.z);
        }
    }

    private static final class Capture implements VertexConsumer {
        final List<Vertex> vertices = new ArrayList<>();
        float x,y,z,u,v,nx,ny,nz;
        public VertexConsumer vertex(double x,double y,double z) {this.x=(float)x;this.y=(float)y;this.z=(float)z;return this;}
        public VertexConsumer uv(float u,float v) {this.u=u;this.v=v;return this;}
        public VertexConsumer normal(float x,float y,float z) {nx=x;ny=y;nz=z;return this;}
        public VertexConsumer color(int r,int g,int b,int a) {return this;}
        public VertexConsumer overlayCoords(int u,int v) {return this;}
        public VertexConsumer uv2(int u,int v) {return this;}
        public void endVertex() {vertices.add(new Vertex(x,y,z,u,v,nx,ny,nz));}
        public void defaultColor(int r,int g,int b,int a) {}
        public void unsetDefaultColor() {}
    }
}
