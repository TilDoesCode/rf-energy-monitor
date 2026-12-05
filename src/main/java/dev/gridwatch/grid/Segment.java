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

    // own metrics of the last sample
    public int producers, consumers, storages, cables, others;
    public long stored, capacity;
    public double production, consumption, flowIn, flowOut;
    // including nested subnets
    public int subProducers, subConsumers, subStorages;
    public long subStored, subCapacity;
    public double subProduction, subConsumption;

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
