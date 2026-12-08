package dev.gridwatch.energy;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;

/**
 * Cumulative FE counters per block, fed by {@link TrackedEnergyStorage}. "in" counts energy a block received
 * (or pulled while ticking), "out" counts energy extracted from it (or pushed by it while ticking).
 */
public final class FlowTracker {
    public static final class Counter {
        public long in;
        public long out;
        long lastTouched;
    }

    private static final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<Counter>> COUNTERS = new HashMap<>();
    private static volatile Thread serverThread;
    private static long now;

    private static ResourceKey<Level> tickerDim;
    private static long tickerPos;
    private static boolean hasTicker;

    private FlowTracker() {
    }

    public static void setServerThread(Thread t) {
        serverThread = t;
        if (t == null) COUNTERS.clear();
    }

    public static boolean onServerThread() {
        return Thread.currentThread() == serverThread;
    }

    public static void setTime(long gameTime) {
        now = gameTime;
        if (gameTime % 6000 == 0) {
            for (Long2ObjectOpenHashMap<Counter> map : COUNTERS.values()) {
                map.long2ObjectEntrySet().removeIf(e -> now - e.getValue().lastTouched > 12000);
            }
        }
    }

    public record TickerState(ResourceKey<Level> dim, long pos, boolean active, long[] pending) {
    }

    public static TickerState pushTicker(ResourceKey<Level> dim, BlockPos pos) {
        TickerState prev = new TickerState(tickerDim, tickerPos, hasTicker, new long[]{selfOut, selfIn, pushedOut, pulledIn});
        tickerDim = dim;
        tickerPos = pos.asLong();
        hasTicker = true;
        selfOut = selfIn = pushedOut = pulledIn = 0;
        return prev;
    }

    public static void popTicker(TickerState prev) {
        tickerDim = prev.dim();
        tickerPos = prev.pos();
        hasTicker = prev.active();
        selfOut = prev.pending()[0];
        selfIn = prev.pending()[1];
        pushedOut = prev.pending()[2];
        pulledIn = prev.pending()[3];
    }

    // A ticking block that moves energy through its own (tracked) capability and the neighbour's reports the same energy twice,
    // in either order; these pools of the current tick let the second report cancel against the first.
    private static long selfOut, selfIn, pushedOut, pulledIn;

    public static void beginTicker(ResourceKey<Level> dim, BlockPos pos) {
        if (!onServerThread()) return;
        tickerDim = dim;
        tickerPos = pos.asLong();
        hasTicker = true;
        selfOut = selfIn = pushedOut = pulledIn = 0;
    }

    public static void endTicker() {
        if (!onServerThread()) return;
        hasTicker = false;
    }

    public static void onReceive(ResourceKey<Level> dim, long pos, long amount) {
        if (!onServerThread()) return;
        boolean ticker = hasTicker && tickerDim == dim;
        if (ticker && tickerPos == pos) {
            long fresh = amount - Math.min(amount, pulledIn);
            pulledIn -= amount - fresh;
            counter(dim, pos).in += fresh;
            selfIn += fresh;
            return;
        }
        counter(dim, pos).in += amount;
        if (!ticker) return;
        long fresh = amount - Math.min(amount, selfOut);
        selfOut -= amount - fresh;
        counter(dim, tickerPos).out += fresh;
        pushedOut += fresh;
    }

    public static void onExtract(ResourceKey<Level> dim, long pos, long amount) {
        if (!onServerThread()) return;
        boolean ticker = hasTicker && tickerDim == dim;
        if (ticker && tickerPos == pos) {
            long fresh = amount - Math.min(amount, pushedOut);
            pushedOut -= amount - fresh;
            counter(dim, pos).out += fresh;
            selfOut += fresh;
            return;
        }
        counter(dim, pos).out += amount;
        if (!ticker) return;
        long fresh = amount - Math.min(amount, selfIn);
        selfIn -= amount - fresh;
        counter(dim, tickerPos).in += fresh;
        pulledIn += fresh;
    }

    private static Counter counter(ResourceKey<Level> dim, long pos) {
        Long2ObjectOpenHashMap<Counter> map = COUNTERS.computeIfAbsent(dim, k -> new Long2ObjectOpenHashMap<>());
        Counter c = map.get(pos);
        if (c == null) {
            c = new Counter();
            map.put(pos, c);
        }
        c.lastTouched = now;
        return c;
    }

    /** Returns the live counter or null if nothing was transferred at that block yet. */
    public static Counter get(ResourceKey<Level> dim, BlockPos pos) {
        Long2ObjectMap<Counter> map = COUNTERS.get(dim);
        if (map == null) return null;
        Counter c = map.get(pos.asLong());
        if (c != null) c.lastTouched = now;
        return c;
    }
}
