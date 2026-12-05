package dev.gridwatch.logic;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Splits a set of 2D cells (u = right, v = up) into rectangles deterministically:
 * scanning top row first, left to right, each free cell starts a rectangle grown right then down.
 */
public final class RectFormation {
    public record Rect(int u0, int v0, int width, int height) {
        /** Top-left cell as seen by the viewer. */
        public long masterKey() {
            return key(u0, v0 + height - 1);
        }

        public boolean contains(int u, int v) {
            return u >= u0 && u < u0 + width && v >= v0 && v < v0 + height;
        }
    }

    public static long key(int u, int v) {
        return ((long) u << 32) | (v & 0xffffffffL);
    }

    public static int u(long key) {
        return (int) (key >> 32);
    }

    public static int v(long key) {
        return (int) key;
    }

    public static Map<Long, Rect> partition(Set<Long> cells, int maxSize) {
        Map<Long, Rect> result = new HashMap<>();
        java.util.List<Long> order = new java.util.ArrayList<>(cells);
        order.sort((x, y) -> v(x) != v(y) ? Integer.compare(v(y), v(x)) : Integer.compare(u(x), u(y)));
        for (long start : order) {
            if (result.containsKey(start)) continue;
            int u0 = u(start), top = v(start);
            int w = 1;
            while (w < maxSize && free(cells, result, u0 + w, top)) w++;
            int h = 1;
            outer:
            while (h < maxSize) {
                for (int i = 0; i < w; i++) if (!free(cells, result, u0 + i, top - h)) break outer;
                h++;
            }
            Rect r = new Rect(u0, top - h + 1, w, h);
            for (int i = 0; i < w; i++) for (int j = 0; j < h; j++) result.put(key(u0 + i, top - j), r);
        }
        return result;
    }

    private static boolean free(Set<Long> cells, Map<Long, Rect> taken, int u, int v) {
        long k = key(u, v);
        return cells.contains(k) && !taken.containsKey(k);
    }
}
