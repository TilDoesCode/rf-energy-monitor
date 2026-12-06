package dev.gridwatch.grid;

/** Shared per-tick inflow limit of one subnet, used by all partitions that lead into it. */
public final class Budget {
    public int max;
    private long tick = -1;
    private long used;
    public long hitTick = -1000;

    /** Returns how much of {@code amount} may still enter this tick. */
    public int allow(int amount, long now) {
        if (max <= 0) return amount;
        if (tick != now) {
            tick = now;
            used = 0;
        }
        long left = max - used;
        if (left < amount) hitTick = now;
        return (int) Math.max(0, Math.min(amount, left));
    }

    public void consume(int amount, long now) {
        if (max <= 0) return;
        if (tick != now) {
            tick = now;
            used = 0;
        }
        used += amount;
    }

    public boolean recentlyHit(long now) {
        return max > 0 && now - hitTick < 40;
    }
}
