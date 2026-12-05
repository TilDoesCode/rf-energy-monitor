package dev.gridwatch.logic;

/** Multi-resolution history fed with one sample per second. */
public final class MetricHistory {
    private final RingBuffer[] tiers = new RingBuffer[HistoryRange.values().length];
    private final double[] acc = new double[tiers.length];
    private final int[] accCount = new int[tiers.length];

    public MetricHistory() {
        for (HistoryRange r : HistoryRange.values()) tiers[r.ordinal()] = new RingBuffer(r.points);
    }

    public void add(float value) {
        for (HistoryRange r : HistoryRange.values()) {
            int i = r.ordinal();
            acc[i] += value;
            if (++accCount[i] >= r.secondsPerPoint) {
                tiers[i].push((float) (acc[i] / accCount[i]));
                acc[i] = 0;
                accCount[i] = 0;
            }
        }
    }

    public float[] get(HistoryRange range) {
        return tiers[range.ordinal()].toArray();
    }

    public float latest() {
        return tiers[0].latest();
    }
}
