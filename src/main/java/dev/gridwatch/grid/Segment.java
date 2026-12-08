package dev.gridwatch.grid;

import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;

import java.util.ArrayList;
import java.util.List;

/** Connected FE blocks between partitions. */
public final class Segment {
    public static final long ROOT_ID = 0L;

    public final int index;
    public int parent = -1;
    public GlobalPos partition;
    public Direction upstreamFace;
    public final List<DeviceNode> devices = new ArrayList<>();
    public final List<Integer> children = new ArrayList<>();
    public int depth;
    /** All partitions between this subnet and its parent (parallel feeds); {@link #partition} is the lowest of them. */
    public final List<GlobalPos> feeders = new ArrayList<>();
    /** Partitions linking this subnet to segments other than its parent. */
    public final List<GlobalPos> crossLinks = new ArrayList<>();
    /** Partitions inside this segment that are bypassed by a parallel connection. */
    public final List<GlobalPos> bypassed = new ArrayList<>();
    /** Devices of other segments that also touch this one (terminals do not conduct). */
    public int sharedTerminals;

    // control state of the last evaluation
    public boolean on = true;
    public boolean fed = true;
    public byte state;
    public final Budget budget = new Budget();

    // own metrics of the last sample
    public int producers, consumers, storages, cables, others;
    public long stored, capacity;
    public double production, consumption, flowIn, flowOut;
    // including nested subnets
    public int subProducers, subConsumers, subStorages;
    public long subStored, subCapacity;
    public double subProduction, subConsumption;
    // buffer breakdown of stored/capacity: storage blocks, generator buffers, cable buffers
    public long storageStored, storageCapacity, genStored, genCapacity, cableStored, cableCapacity;
    public long subStorageStored, subStorageCapacity;
    /** Summed generator capacity (FE/t) and how many producers got it from which source: unknown, measured, mod, manual. */
    public double genRate;
    /** Own consumers: Σ Ø and Σ max consumption (all at once); own producers: Σ Ø generation. With nested subnets: sub*. */
    public double demandAvg, demandPeak, genAvg, subDemandAvg, subDemandPeak, subGenAvg;
    /** Consumption smoothed over ~10 s, used by capacity-based load shedding. */
    public double demandNow = -1;
    /** On/off decision before load shedding was applied (manual, redstone, rules, override). */
    public boolean wantOn = true;
    /** Override in the controller: immune to load shedding. */
    public boolean forced;
    /** Generation capacity for planning: known capacities plus the current generation of producers without one. */
    public double planCap;
    public final int[] capSources = new int[4];
    /** Measured transfers with other segments: counterpart index -> {into this segment, out of it} in FE/t. */
    public final java.util.Map<Integer, double[]> exchange = new java.util.HashMap<>();

    void copyMetrics(Segment o) {
        producers = o.producers;
        consumers = o.consumers;
        storages = o.storages;
        cables = o.cables;
        others = o.others;
        stored = o.stored;
        capacity = o.capacity;
        production = o.production;
        consumption = o.consumption;
        flowIn = o.flowIn;
        flowOut = o.flowOut;
        subProducers = o.subProducers;
        subConsumers = o.subConsumers;
        subStorages = o.subStorages;
        subStored = o.subStored;
        subCapacity = o.subCapacity;
        subProduction = o.subProduction;
        subConsumption = o.subConsumption;
        storageStored = o.storageStored;
        storageCapacity = o.storageCapacity;
        genStored = o.genStored;
        genCapacity = o.genCapacity;
        cableStored = o.cableStored;
        cableCapacity = o.cableCapacity;
        subStorageStored = o.subStorageStored;
        genRate = o.genRate;
        demandAvg = o.demandAvg;
        demandPeak = o.demandPeak;
        genAvg = o.genAvg;
        subDemandAvg = o.subDemandAvg;
        subDemandPeak = o.subDemandPeak;
        subGenAvg = o.subGenAvg;
        demandNow = o.demandNow;
        System.arraycopy(o.capSources, 0, capSources, 0, 4);
        subStorageCapacity = o.subStorageCapacity;
    }

    Segment(int index) {
        this.index = index;
    }

    public long id() {
        if (partition == null) return ROOT_ID;
        long h = partition.pos().asLong() * 31 + partition.dimension().location().hashCode();
        return h == ROOT_ID ? 1 : h;
    }

    public boolean isRoot() {
        return parent < 0;
    }

    public double subFill() {
        return subCapacity <= 0 ? Double.NaN : subStored * 100.0 / subCapacity;
    }
}
