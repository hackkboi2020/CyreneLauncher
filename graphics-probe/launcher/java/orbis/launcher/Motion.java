package orbis.launcher;

/** Easing curves and colour helpers for the launcher's animations. Every curve maps 0..1 to 0..1. */
final class Motion {
    private Motion() { }

    static float clamp(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }

    /** Progress of a phase that begins at {@code from} seconds and lasts {@code length} seconds. */
    static float phase(float time, float from, float length) { return clamp((time - from) / length); }

    static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    /** Smootherstep: no jerk at either end. */
    static float smooth(float t) {
        t = clamp(t);
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    /** Fast start, long gentle landing. */
    static float outCubic(float t) {
        t = 1 - clamp(t);
        return 1 - t * t * t;
    }

    /** Very fast start, very soft landing (loading bars, sliding panels). */
    static float outExpo(float t) {
        t = clamp(t);
        return t >= 1 ? 1 : 1 - (float) Math.pow(2, -10 * t);
    }

    static float inOutCubic(float t) {
        t = clamp(t);
        return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
    }

    /** The colour with its alpha multiplied by {@code factor} (0..1). */
    static int alpha(int argb, float factor) {
        int a = Math.round(((argb >>> 24) & 255) * clamp(factor));
        return (a << 24) | (argb & 0xffffff);
    }

    /** Linear blend of two ARGB colours. */
    static int mix(int from, int to, float t) {
        t = clamp(t);
        int out = 0;
        for (int shift = 24; shift >= 0; shift -= 8)
            out |= Math.round(lerp((from >>> shift) & 255, (to >>> shift) & 255, t)) << shift;
        return out;
    }
}
