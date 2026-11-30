package com.example.dragonmaid.client;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.loading.json.raw.FaceUV;
import software.bernie.geckolib.loading.object.BakedModelFactory;

/** Remaps the authored Y-long tail to the native Z-long Tail1..5/Club UV islands. */
final class TailArmorMesh {
    // Native fire/ice female Tabula models, texture size 256 x 128: u, v, width, height, depth.
    private static final int[][] ISLANDS = {
            {75, 35, 4, 5, 6}, {95, 33, 3, 4, 8}, {72, 21, 3, 3, 9},
            {94, 20, 2, 2, 8}, {94, 9, 2, 2, 8}, {42, 17, 4, 2, 8}
    };
    static final float SHELL = 0.12F / 16F;
    private TailArmorMesh() {}

    static int segment(String name) {
        return switch (name) {
            case "tail_1" -> 0; case "tail_2" -> 1; case "tail_3" -> 2;
            case "tail_4" -> 3; case "tail_5" -> 4; case "tail_6" -> 5;
            default -> -1;
        };
    }

    static GeoCube bake(GeoCube source, int segment) {
        Vector3f min = new Vector3f(Float.POSITIVE_INFINITY), max = new Vector3f(Float.NEGATIVE_INFINITY);
        for (GeoQuad quad : source.quads()) if (quad != null) for (GeoVertex vertex : quad.vertices()) {
            min.min(vertex.position()); max.max(vertex.position());
        }
        Vector3f center = new Vector3f(min).add(max).mul(.5F);
        var unit = new BakedModelFactory.VertexSet(Vec3.ZERO, new Vec3(1, 1, 1), 0);
        GeoQuad[] quads = new GeoQuad[source.quads().length];
        for (int q = 0; q < quads.length; q++) {
            GeoQuad original = source.quads()[q];
            if (original == null) continue;
            // A +90-degree X rotation maps authored X/Y/Z to native X/-Z/Y.
            Direction nativeFace = switch (original.direction()) {
                case NORTH -> Direction.UP; case SOUTH -> Direction.DOWN;
                case UP -> Direction.SOUTH; case DOWN -> Direction.NORTH;
                default -> original.direction();
            };
            float[] rect = rectangle(segment, nativeFace);
            GeoQuad reference = GeoQuad.build(unit.verticesForQuad(nativeFace, true, false),
                    rect[0], rect[1], rect[2], rect[3], FaceUV.Rotation.NONE, 256, 128, false, nativeFace);
            GeoVertex[] vertices = new GeoVertex[4];
            for (int i = 0; i < 4; i++) {
                Vector3f p = original.vertices()[i].position();
                int x = p.x > center.x ? 1 : 0, y = p.y > center.y ? 1 : 0, z = p.z > center.z ? 1 : 0;
                GeoVertex uv = corner(reference, x, 1 - z, y);
                vertices[i] = new GeoVertex(new Vector3f(p).add((2*x-1)*SHELL, (2*y-1)*SHELL, (2*z-1)*SHELL), uv.texU(), uv.texV());
            }
            quads[q] = new GeoQuad(vertices, new Vector3f(original.normal()), original.direction());
        }
        return new GeoCube(quads, source.pivot(), source.rotation(), source.size(), source.inflate() + SHELL, source.mirror());
    }

    private static GeoVertex corner(GeoQuad quad, int x, int y, int z) {
        for (GeoVertex vertex : quad.vertices()) {
            Vector3f p = vertex.position();
            if (p.x == x && p.y == y && p.z == z) return vertex;
        }
        throw new IllegalStateException("Tail armor UV corner outside native face");
    }

    private static float[] rectangle(int segment, Direction face) {
        int[] island = ISLANDS[segment];
        int u = island[0], v = island[1], w = island[2], h = island[3], d = island[4];
        return switch (face) {
            case WEST -> new float[]{u+d+w, v+d, d, h};
            case EAST -> new float[]{u, v+d, d, h};
            case NORTH -> new float[]{u+d, v+d, w, h};
            case SOUTH -> new float[]{u+d+w+d, v+d, w, h};
            case UP -> new float[]{u+d, v, w, d};
            case DOWN -> new float[]{u+d+w, v+d, w, -d};
        };
    }
}
