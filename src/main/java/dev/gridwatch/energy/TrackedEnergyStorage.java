package dev.gridwatch.energy;

import com.google.common.collect.MapMaker;
import it.unimi.dsi.fastutil.longs.Long2ObjectArrayMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.energy.EmptyEnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.concurrent.ConcurrentMap;

/** Transparent proxy around every block FE capability so that real transfers of all mods can be counted. */
public final class TrackedEnergyStorage implements IEnergyStorage {
    private static final ConcurrentMap<IEnergyStorage, Long2ObjectArrayMap<TrackedEnergyStorage>> CACHE =
            new MapMaker().weakKeys().concurrencyLevel(2).makeMap();
    public static volatile boolean enabled = true;

    private final IEnergyStorage delegate;
    private final ResourceKey<Level> dim;
    private final long pos;

    private TrackedEnergyStorage(IEnergyStorage delegate, ResourceKey<Level> dim, long pos) {
        this.delegate = delegate;
        this.dim = dim;
        this.pos = pos;
    }

    public static IEnergyStorage wrap(IEnergyStorage storage, Level level, BlockPos pos) {
        if (!enabled || storage instanceof TrackedEnergyStorage || storage == EmptyEnergyStorage.INSTANCE) return storage;
        Long2ObjectArrayMap<TrackedEnergyStorage> perPos = CACHE.computeIfAbsent(storage, k -> new Long2ObjectArrayMap<>(1));
        synchronized (perPos) {
            long key = pos.asLong();
            TrackedEnergyStorage w = perPos.get(key);
            if (w == null || w.dim != level.dimension()) {
                w = new TrackedEnergyStorage(storage, level.dimension(), key);
                if (perPos.size() < 16) perPos.put(key, w);
                if (perPos.size() > 1 && perPos.size() <= 8) SharedStorageLinks.report(storage, level.dimension(), perPos.keySet());
            }
            return w;
        }
    }

    public IEnergyStorage delegate() {
        return delegate;
    }

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        int r = delegate.receiveEnergy(toReceive, simulate);
        if (!simulate && r > 0) FlowTracker.onReceive(dim, pos, r);
        return r;
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        int r = delegate.extractEnergy(toExtract, simulate);
        if (!simulate && r > 0) FlowTracker.onExtract(dim, pos, r);
        return r;
    }

    @Override
    public int getEnergyStored() {
        return delegate.getEnergyStored();
    }

    @Override
    public int getMaxEnergyStored() {
        return delegate.getMaxEnergyStored();
    }

    @Override
    public boolean canExtract() {
        return delegate.canExtract();
    }

    @Override
    public boolean canReceive() {
        return delegate.canReceive();
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof TrackedEnergyStorage t && t.delegate.equals(delegate) && t.pos == pos);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }
}
