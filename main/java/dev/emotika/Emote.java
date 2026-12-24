package dev.emotika;

import java.util.List;
import java.util.Map;

/** One emote, loaded from JSON. Times are in ticks (20 per second). */
public record Emote(String id, int length, boolean loop, boolean hidden, String sound,
                    List<String> variants, List<Effect> effects, Map<String, List<float[]>> tracks) {

    public record Effect(String type, int from, int to, int every) {}

    /** Returns {rx, ry, rz, px, py, pz} at the given time, or null when the part is not animated. */
    public float[] sample(String part, float time) {
        List<float[]> keys = tracks.get(part);
        if (keys == null || keys.isEmpty()) return null;
        float t = loop ? time % length : Math.min(time, length);
        float[] a = keys.get(0);
        float[] b = keys.get(keys.size() - 1);
        for (float[] key : keys) {
            if (key[0] <= t) a = key;
            if (key[0] >= t) {
                b = key;
                break;
            }
        }
        if (t > b[0]) a = b;
        float span = b[0] - a[0];
        float f = span <= 0 ? 0 : Math.max(0, Math.min(1, (t - a[0]) / span));
        f = f * f * (3 - 2 * f);
        float[] out = new float[6];
        for (int i = 0; i < 6; i++) out[i] = a[i + 1] + (b[i + 1] - a[i + 1]) * f;
        return out;
    }
}
