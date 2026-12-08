package dev.gridwatch.logic;

/**
 * Average and maximum of a rate over the last ~24 hours of operation: four buckets of six hours (one sample per second).
 * Only samples that are fed in count, so time a device spent switched off does not move the window.
 */
public final class DemandStats {
    public static final int BUCKETS = 4;
    public static final int SAMPLES_PER_BUCKET = 6 * 3600;

    private final float[] max = new float[BUCKETS];
    private final double[] sum = new double[BUCKETS];
    private final int[] count = new int[BUCKETS];
    private int current;
    public long lastSeen;

    public void add(float value) {
        if (count[current] >= SAMPLES_PER_BUCKET) {
            current = (current + 1) % BUCKETS;
            max[current] = 0;
            sum[current] = 0;
            count[current] = 0;
        }
        float v = Math.max(0, value);
        sum[current] += v;
        count[current]++;
        if (v > max[current]) max[current] = v;
    }

    public int samples() {
        int n = 0;
        for (int c : count) n += c;
        return n;
    }

    /** Average over the window, or -1 without samples. */
    public float average() {
        double s = 0;
        int n = 0;
        for (int i = 0; i < BUCKETS; i++) {
            s += sum[i];
            n += count[i];
        }
        return n == 0 ? -1 : (float) (s / n);
    }

    /** Highest sample in the window, or -1 without samples. */
    public float max() {
        if (samples() == 0) return -1;
        float m = 0;
        for (float v : max) m = Math.max(m, v);
        return m;
    }

    public void clear() {
        java.util.Arrays.fill(max, 0);
        java.util.Arrays.fill(sum, 0);
        java.util.Arrays.fill(count, 0);
        current = 0;
    }

    public int[] encode() {
        int[] out = new int[1 + BUCKETS * 4];
        out[0] = current;
        for (int i = 0; i < BUCKETS; i++) {
            long bits = Double.doubleToLongBits(sum[i]);
            out[1 + i * 4] = Float.floatToIntBits(max[i]);
            out[2 + i * 4] = (int) (bits >>> 32);
            out[3 + i * 4] = (int) bits;
            out[4 + i * 4] = count[i];
        }
        return out;
    }

    public static DemandStats decode(int[] data) {
        DemandStats d = new DemandStats();
        if (data.length != 1 + BUCKETS * 4) return d;
        d.current = Math.floorMod(data[0], BUCKETS);
        for (int i = 0; i < BUCKETS; i++) {
            d.max[i] = Math.max(0, Float.intBitsToFloat(data[1 + i * 4]));
            d.sum[i] = Math.max(0, Double.longBitsToDouble(((long) data[2 + i * 4] << 32) | (data[3 + i * 4] & 0xFFFFFFFFL)));
            d.count[i] = Math.max(0, Math.min(SAMPLES_PER_BUCKET, data[4 + i * 4]));
        }
        return d;
    }
}
