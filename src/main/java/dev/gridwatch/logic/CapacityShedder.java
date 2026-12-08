package dev.gridwatch.logic;

/**
 * Load shedding by generation capacity: level L may run while the expected demand of everything that runs with levels 0..L
 * stays within thresholds[L] % of the generation capacity of those networks. Levels >= {@link #shedFrom()} are shed.
 * Shedding happens at once; a level comes back only below the threshold minus hysteresis and after a minimum hold time.
 */
public final class CapacityShedder {
    public static final int LEVELS = LoadShedder.LEVELS;
    public static final int NONE_SHED = LoadShedder.NONE_SHED;
    public static final int HOLD_SECONDS = 30;

    private int shedFrom = NONE_SHED;
    private long lastChange = Long.MIN_VALUE / 2;

    public int shedFrom() {
        return shedFrom;
    }

    public void reset() {
        shedFrom = NONE_SHED;
        lastChange = Long.MIN_VALUE / 2;
    }

    /**
     * @param thresholds max load in % of capacity per level (0 = never shed this level)
     * @param demand     expected demand (FE/t) with levels 0..L running, per L
     * @param capacity   generation capacity (FE/t) of the networks running with levels 0..L, per L
     * @param seconds    monotonic time in seconds
     */
    public int update(int[] thresholds, int hysteresis, double[] demand, double[] capacity, long seconds) {
        if (capacity[LEVELS - 1] <= 0) {
            shedFrom = NONE_SHED;
            return shedFrom;
        }
        int over = NONE_SHED;
        for (int level = 0; level < LEVELS; level++) {
            if (thresholds[level] > 0 && demand[level] > capacity[level] * thresholds[level] / 100.0) {
                over = level;
                break;
            }
        }
        if (over < shedFrom) {
            shedFrom = over;
            lastChange = seconds;
        } else if (shedFrom < NONE_SHED && seconds - lastChange >= HOLD_SECONDS) {
            int level = shedFrom;
            int t = thresholds[level];
            boolean fits = t <= 0 || demand[level] <= capacity[level] * Math.max(0, t - hysteresis) / 100.0;
            if (fits && over > level) {
                shedFrom = level + 1;
                while (shedFrom < NONE_SHED && thresholds[shedFrom] <= 0) shedFrom++;
                lastChange = seconds;
            }
        }
        return shedFrom;
    }
}
