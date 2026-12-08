package dev.gridwatch.compat.mekanism;

import com.google.common.collect.MapMaker;
import dev.gridwatch.energy.FlowTracker;
import dev.gridwatch.energy.TrackedEnergyStorage;
import it.unimi.dsi.fastutil.longs.Long2ObjectArrayMap;
import mekanism.api.Action;
import mekanism.api.energy.IEnergyConversionHelper;
import mekanism.api.energy.IStrictEnergyHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.concurrent.ConcurrentMap;

/** Counting proxy around Mekanism's own energy handler (Joules); feeds {@link FlowTracker} in FE. */
public final class TrackedStrictEnergyHandler implements IStrictEnergyHandler {
    private static final ConcurrentMap<IStrictEnergyHandler, Long2ObjectArrayMap<TrackedStrictEnergyHandler>> CACHE =
            new MapMaker().weakKeys().concurrencyLevel(2).makeMap();

    private final IStrictEnergyHandler delegate;
    private final ResourceKey<Level> dim;
    private final long pos;
    private double pendingIn, pendingOut;

    private TrackedStrictEnergyHandler(IStrictEnergyHandler delegate, ResourceKey<Level> dim, long pos) {
        this.delegate = delegate;
        this.dim = dim;
        this.pos = pos;
    }

    public static Object wrap(Object handler, Level level, BlockPos pos) {
        if (!TrackedEnergyStorage.enabled || !(handler instanceof IStrictEnergyHandler strict) || handler instanceof TrackedStrictEnergyHandler) return handler;
        Long2ObjectArrayMap<TrackedStrictEnergyHandler> perPos = CACHE.computeIfAbsent(strict, k -> new Long2ObjectArrayMap<>(1));
        synchronized (perPos) {
            long key = pos.asLong();
            TrackedStrictEnergyHandler w = perPos.get(key);
            if (w == null || w.dim != level.dimension()) {
                w = new TrackedStrictEnergyHandler(strict, level.dimension(), key);
                if (perPos.size() < 16) perPos.put(key, w);
            }
            return w;
        }
    }

    public IStrictEnergyHandler delegate() {
        return delegate;
    }

    public static double joulesPerFe() {
        double rate = IEnergyConversionHelper.INSTANCE.feConversion().getConversion();
        return rate > 0 ? rate : 1;
    }

    private void countIn(long joules) {
        if (joules <= 0) return;
        pendingIn += joules / joulesPerFe();
        long fe = (long) pendingIn;
        if (fe > 0) {
            pendingIn -= fe;
            FlowTracker.onReceive(dim, pos, fe);
        }
    }

    private void countOut(long joules) {
        if (joules <= 0) return;
        pendingOut += joules / joulesPerFe();
        long fe = (long) pendingOut;
        if (fe > 0) {
            pendingOut -= fe;
            FlowTracker.onExtract(dim, pos, fe);
        }
    }

    @Override
    public long insertEnergy(int container, long amount, Action action) {
        long remainder = delegate.insertEnergy(container, amount, action);
        if (action.execute()) countIn(amount - remainder);
        return remainder;
    }

    @Override
    public long insertEnergy(long amount, Action action) {
        long remainder = delegate.insertEnergy(amount, action);
        if (action.execute()) countIn(amount - remainder);
        return remainder;
    }

    @Override
    public long extractEnergy(int container, long amount, Action action) {
        long extracted = delegate.extractEnergy(container, amount, action);
        if (action.execute()) countOut(extracted);
        return extracted;
    }

    @Override
    public long extractEnergy(long amount, Action action) {
        long extracted = delegate.extractEnergy(amount, action);
        if (action.execute()) countOut(extracted);
        return extracted;
    }

    @Override
    public int getEnergyContainerCount() {
        return delegate.getEnergyContainerCount();
    }

    @Override
    public long getEnergy(int container) {
        return delegate.getEnergy(container);
    }

    @Override
    public void setEnergy(int container, long energy) {
        delegate.setEnergy(container, energy);
    }

    @Override
    public long getMaxEnergy(int container) {
        return delegate.getMaxEnergy(container);
    }

    @Override
    public long getNeededEnergy(int container) {
        return delegate.getNeededEnergy(container);
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof TrackedStrictEnergyHandler t && t.delegate.equals(delegate) && t.pos == pos);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }
}
