package app.pochette.tv.ui;

import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Two-colour gradients kept for the next frames: the screens are redrawn many times a second with the same
 * gradients, and building one each time made garbage (small stutters on slow TV boxes). Shaders are never
 * changed after they are made, so one can be shared. Used on the UI thread only.
 */
public final class Shaders {
    private Shaders() {}

    private static final int MAX = 160;
    private static final Map<Long, Shader> CACHE = new LinkedHashMap<Long, Shader>(MAX * 2, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, Shader> e) { return size() > MAX; }
    };

    /** new LinearGradient(x0, y0, x1, y1, c0, c1, CLAMP), shared. */
    public static Shader lin(float x0, float y0, float x1, float y1, int c0, int c1) {
        long k = key(1, x0, y0, x1, y1, 0, c0, c1);
        Shader s = CACHE.get(k);
        if (s == null) { s = new LinearGradient(x0, y0, x1, y1, c0, c1, Shader.TileMode.CLAMP); CACHE.put(k, s); }
        return s;
    }

    /** new RadialGradient(cx, cy, r, c0, c1, CLAMP), shared. */
    public static Shader rad(float cx, float cy, float r, int c0, int c1) {
        long k = key(2, cx, cy, r, 0, 0, c0, c1);
        Shader s = CACHE.get(k);
        if (s == null) { s = new RadialGradient(cx, cy, Math.max(0.01f, r), c0, c1, Shader.TileMode.CLAMP); CACHE.put(k, s); }
        return s;
    }

    /** 64-bit FNV-1a over the arguments, rounded to a tenth of a pixel. */
    private static long key(int kind, float a, float b, float c, float d, float e, int c0, int c1) {
        long h = 0xcbf29ce484222325L;
        h = mix(h, kind);
        h = mix(h, Math.round(a * 10)); h = mix(h, Math.round(b * 10)); h = mix(h, Math.round(c * 10));
        h = mix(h, Math.round(d * 10)); h = mix(h, Math.round(e * 10));
        h = mix(h, c0); h = mix(h, c1);
        return h;
    }

    private static long mix(long h, int v) {
        for (int i = 0; i < 4; i++) { h ^= (v >>> (i * 8)) & 0xFF; h *= 0x100000001b3L; }
        return h;
    }
}
