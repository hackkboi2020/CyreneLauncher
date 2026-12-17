package orbis.launcher;

import java.util.Arrays;

/**
 * The launcher's mark: a block built from eight smaller blocks, one of them (bright, at the front corner) ready to
 * launch away. It is lit and projected here and drawn as flat triangles, so it can spin, assemble and launch on a
 * renderer that only knows 2D shapes.
 */
final class Logo3D {
    static final int PIECES = 8, LAUNCH_PIECE = 7;
    private static final float[][] CORNERS = {{-1, -1, -1}, {1, -1, -1}, {1, 1, -1}, {-1, 1, -1},
            {-1, -1, 1}, {1, -1, 1}, {1, 1, 1}, {-1, 1, 1}};
    private static final int[][] FACES = {{4, 5, 6, 7}, {1, 0, 3, 2}, {0, 4, 7, 3}, {5, 1, 2, 6}, {3, 7, 6, 2}, {0, 1, 5, 4}};
    private static final float[][] NORMALS = {{0, 0, 1}, {0, 0, -1}, {-1, 0, 0}, {1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
    private static final float[] LIGHT = normalize(-0.35f, 0.8f, 0.5f);
    private static final float SPACING = 1.07f;

    /** Camera turn around the vertical axis and downward tilt, in radians. */
    float yaw = 0.7854f, pitch = 0.5f;
    /** 0..1 per piece: 0 far away and spinning, 1 in its place. */
    final float[] arrive = new float[PIECES];
    /** 0..1: how far the bright piece has launched away from the corner. */
    float launch;
    /** Overall size multiplier, for the landing pulse. */
    float pulse = 1;
    /** 0..1 brightness boost on every face, for the impact flash. */
    float flash;

    Logo3D() { settle(); }

    /** Everything in place, bright piece at home: the logo at rest. */
    Logo3D settle() {
        Arrays.fill(arrive, 1f);
        launch = 0;
        pulse = 1;
        flash = 0;
        return this;
    }

    private static float[] normalize(float x, float y, float z) {
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[]{x / length, y / length, z / length};
    }

    private static float[] rotate(float[] v, float[] axis, float angle) {
        float c = (float) Math.cos(angle), sn = (float) Math.sin(angle);
        float dot = v[0] * axis[0] + v[1] * axis[1] + v[2] * axis[2];
        return new float[]{
                v[0] * c + (axis[1] * v[2] - axis[2] * v[1]) * sn + axis[0] * dot * (1 - c),
                v[1] * c + (axis[2] * v[0] - axis[0] * v[2]) * sn + axis[1] * dot * (1 - c),
                v[2] * c + (axis[0] * v[1] - axis[1] * v[0]) * sn + axis[2] * dot * (1 - c)};
    }

    /** The camera: turn by yaw, then tilt by pitch. */
    private float[] view(float[] v) {
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw), cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        float x = v[0] * cy + v[2] * sy, z = -v[0] * sy + v[2] * cy;
        return new float[]{x, v[1] * cp - z * sp, v[1] * sp + z * cp};
    }

    private float[] home(int piece) {
        return new float[]{((piece & 1) - 0.5f) * SPACING, (((piece >> 1) & 1) - 0.5f) * SPACING, (((piece >> 2) & 1) - 0.5f) * SPACING};
    }

    private static int baseColor(int piece) {
        if (piece == LAUNCH_PIECE) return Renderer.SPARK;
        float height = ((piece >> 1) & 1) * 0.55f + (piece & 1) * 0.2f + ((piece >> 2) & 1) * 0.25f;
        return Motion.mix(Motion.mix(Renderer.ACCENT_DARK, Renderer.ACCENT, 0.6f), Renderer.ACCENT_HI, height);
    }

    /** Draws the mark centred on (cx, cy) so that it fits roughly in a square of {@code size}. */
    void draw(Renderer r, float cx, float cy, float size) {
        float scale = size / 3.7f * pulse;
        float[][] centers = new float[PIECES][];
        float[][] spinAxis = new float[PIECES][];
        float[] spinAngle = new float[PIECES];
        Integer[] order = new Integer[PIECES];
        for (int p = 0; p < PIECES; p++) {
            order[p] = p;
            float[] home = home(p);
            float e = Motion.outExpo(arrive[p]), away = 1 - arrive[p];
            // Each piece comes in from its own direction, tumbling as it arrives.
            float[] from = {home[0] * 6.5f + (float) Math.sin(p * 2.3f) * 3, home[1] * 6.5f + 3 + p * 0.4f, home[2] * 6.5f + (float) Math.cos(p * 1.7f) * 3};
            float[] c = {Motion.lerp(from[0], home[0], e), Motion.lerp(from[1], home[1], e), Motion.lerp(from[2], home[2], e)};
            if (p == LAUNCH_PIECE) {
                float out = Motion.outCubic(launch) * 0.95f;
                c[0] += out; c[1] += out * 1.1f; c[2] += out;
            }
            centers[p] = c;
            spinAxis[p] = normalize((float) Math.sin(p + 1), 1f, (float) Math.cos(p * 1.3f + 0.4f));
            spinAngle[p] = away * away * (3.2f + p * 0.5f);
        }
        float[] depth = new float[PIECES];
        for (int p = 0; p < PIECES; p++) depth[p] = view(centers[p])[2];
        Arrays.sort(order, (a, b) -> Float.compare(depth[a], depth[b]));

        for (int p : order) {
            if (arrive[p] <= 0.001f) continue;
            float cutIn = Motion.clamp(arrive[p] * 4);
            float half = 0.5f * (0.4f + 0.6f * cutIn);
            // Faces of this block that look towards the camera, far to near.
            float[][][] pts = new float[6][4][];
            float[] faceDepth = new float[6], shade = new float[6];
            Integer[] faces = new Integer[6];
            int count = 0;
            for (int f = 0; f < 6; f++) {
                float[] n = view(rotate(NORMALS[f], spinAxis[p], spinAngle[p]));
                if (n[2] <= 0.02f) continue;
                float lit = Math.max(0, n[0] * LIGHT[0] + n[1] * LIGHT[1] + n[2] * LIGHT[2]);
                shade[f] = 0.34f + 0.66f * lit;
                float zs = 0;
                for (int k = 0; k < 4; k++) {
                    float[] corner = CORNERS[FACES[f][k]];
                    float[] local = rotate(new float[]{corner[0] * half, corner[1] * half, corner[2] * half}, spinAxis[p], spinAngle[p]);
                    float[] v = view(new float[]{local[0] + centers[p][0], local[1] + centers[p][1], local[2] + centers[p][2]});
                    float perspective = 1 / (1 - v[2] * 0.045f);
                    pts[f][k] = new float[]{cx + v[0] * scale * perspective, cy - v[1] * scale * perspective};
                    zs += v[2];
                }
                faceDepth[f] = zs;
                faces[count++] = f;
            }
            Arrays.sort(faces, 0, count, (a, b) -> Float.compare(faceDepth[a], faceDepth[b]));
            boolean bright = p == LAUNCH_PIECE;
            for (int i = 0; i < count; i++) {
                int f = faces[i];
                float lightLevel = bright ? 0.72f + 0.28f * shade[f] : shade[f];
                int color = Motion.mix(0xff060b1f, baseColor(p), lightLevel);
                if (lightLevel > 0.85f) color = Motion.mix(color, 0xffffffff, (lightLevel - 0.85f) * 1.2f);
                if (flash > 0) color = Motion.mix(color, 0xffbfe0ff, flash * 0.6f);
                float[][] q = pts[f];
                r.triangle(q[0][0], q[0][1], q[1][0], q[1][1], q[2][0], q[2][1], color);
                r.triangle(q[0][0], q[0][1], q[2][0], q[2][1], q[3][0], q[3][1], color);
                float edge = Math.max(1f, size / 150f);
                int edgeColor = Motion.alpha(0xffffffff, 0.10f + 0.20f * lightLevel);
                for (int k = 0; k < 4; k++) {
                    float[] a = q[k], b = q[(k + 1) % 4];
                    r.line(a[0], a[1], b[0], b[1], edge, edgeColor);
                }
            }
        }
    }
}
