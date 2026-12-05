package dev.gridwatch.logic;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Decides which priority levels are switched off. Levels >= {@link #shedFrom()} are shed.
 * Storage mode uses fill-level thresholds with hysteresis, balance mode (no storage) sheds on deficit.
 */
public final class LoadShedder {
    public static final int LEVELS = 5;
    public static final int NONE_SHED = LEVELS;

    private final boolean[] shed = new boolean[LEVELS];
    private int shedFrom = NONE_SHED;
    private int deficitSeconds;
    private int surplusSeconds;
    private int holdSeconds;
    private final Deque<Double> shedLoads = new ArrayDeque<>();

    public int shedFrom() {
        return shedFrom;
    }

    public void reset() {
        java.util.Arrays.fill(shed, false);
        shedFrom = NONE_SHED;
        shedLoads.clear();
        deficitSeconds = surplusSeconds = holdSeconds = 0;
    }

    /**
     * @param thresholds shed-below percentages per level (index = level, 0 disables the level)
     * @param fillPercent storage fill 0..100 or NaN when the grid has no storage
     */
    public int update(int[] thresholds, int hysteresis, double fillPercent, double production, double consumption) {
        if (!Double.isNaN(fillPercent)) {
            shedLoads.clear();
            int from = NONE_SHED;
            for (int level = LEVELS - 1; level >= 0; level--) {
                int t = thresholds[level];
                if (t <= 0) {
                    shed[level] = false;
                } else if (shed[level]) {
                    if (fillPercent > Math.min(100, t + hysteresis)) shed[level] = false;
                } else if (fillPercent < t) {
                    shed[level] = true;
                }
                if (shed[level]) from = level;
            }
            shedFrom = from;
            return shedFrom;
        }
        if (holdSeconds > 0) holdSeconds--;
        boolean deficit = consumption > production + 0.5;
        deficitSeconds = deficit ? deficitSeconds + 1 : 0;
        int lowestSheddable = lowestEnabledLevel(thresholds);
        if (deficitSeconds >= 3 && holdSeconds == 0 && shedFrom > lowestSheddable) {
            shedFrom--;
            shedLoads.push(consumption);
            holdSeconds = 5;
            deficitSeconds = 0;
            surplusSeconds = 0;
        } else if (!deficit && shedFrom < NONE_SHED && !shedLoads.isEmpty()) {
            double needed = shedLoads.peek();
            surplusSeconds = production >= needed * 1.05 ? surplusSeconds + 1 : 0;
            if (surplusSeconds >= 10 && holdSeconds == 0) {
                shedLoads.pop();
                shedFrom++;
                surplusSeconds = 0;
                holdSeconds = 5;
            }
        }
        if (shedLoads.isEmpty()) shedFrom = NONE_SHED;
        return shedFrom;
    }

    private static int lowestEnabledLevel(int[] thresholds) {
        for (int level = 0; level < LEVELS; level++) if (thresholds[level] > 0) return level;
        return NONE_SHED;
    }
}
