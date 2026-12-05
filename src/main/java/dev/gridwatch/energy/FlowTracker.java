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

    public record TickerState(ResourceKey<Level> dim, long pos, boolean active) {
    }

    public static TickerState pushTicker(ResourceKey<Level> dim, BlockPos pos) {
        TickerState prev = new TickerState(tickerDim, tickerPos, hasTicker);
        tickerDim = dim;
        tickerPos = pos.asLong();
        hasTicker = true;
        return prev;
    }

    public static void popTicker(TickerState prev) {
        tickerDim = prev.dim();
        tickerPos = prev.pos();
        hasTicker = prev.active();
    }

    public static void beginTicker(ResourceKey<Level> dim, BlockPos pos) {
        if (!onServerThread()) return;
        tickerDim = dim;
        tickerPos = pos.asLong();
        hasTicker = true;
    }

    public static void endTicker() {
        if (!onServerThread()) return;
        hasTicker = false;
    }

    public static void onReceive(ResourceKey<Level> dim, long pos, long amount) {
        if (!onServerThread()) return;
        counter(dim, pos).in += amount;
        if (hasTicker && tickerDim == dim && tickerPos != pos) counter(dim, tickerPos).out += amount;
    }

    public static void onExtract(ResourceKey<Level> dim, long pos, long amount) {
        if (!onServerThread()) return;
        counter(dim, pos).out += amount;
        if (hasTicker && tickerDim == dim && tickerPos != pos) counter(dim, tickerPos).in += amount;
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
