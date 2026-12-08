package dev.gridwatch.data;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/** Live numbers of one segment; "sub" values include all nested subnets. */
public final class SegmentStat {
    public static final byte ON = 0, MANUAL_OFF = 1, RULE_OFF = 2, SHED = 3, ROOT = 4, REDSTONE_OFF = 5, LIMITED = 6,
            BYPASSED = 7, PEER_OFF = 8, UNFED = 9, FORCED_ON = 10, FORCED_OFF = 11;

    /** Pseudo segment "whole grid": all segments summed up. */
    public static final long ALL_ID = Long.MIN_VALUE + 1;

    public long id;
    public long parentId;
    public String name = "";
    public int priority;
    public int color;
    public BlockPos partitionPos;
    public byte state = ROOT;
    public int producers, consumers, storages, cables, others;
    public long stored, capacity;
    public float production, consumption, flowIn, flowOut;
    public int subProducers, subConsumers, subStorages;
    public long subStored, subCapacity;
    public float subProduction, subConsumption;
    public int ruleMode, ruleA, ruleB;
    public boolean ruleInvert;
    public int redstone;
    public int redstoneMode;
    public int maxRate;
    /** Controller override: 0 auto, 1 forced on, 2 forced off. */
    public int override;
    public int depth;
    /** Number of parallel partitions feeding this subnet. */
    public int feeders;
    /** Partitions inside this segment that are bypassed. */
    public int bypassed;
    /** True when the subnet can currently draw energy from the main network. */
    public boolean fed = true;
    /** Buffer breakdown of stored/capacity. */
    public long storageStored, storageCapacity, genStored, genCapacity, cableStored, cableCapacity;
    /** Generation capacity of the own producers (FE/t) and producer counts per source: unknown, measured, mod, manual. */
    public float genRate;
    /** Own consumers Σ Ø / Σ max (24 h of operation), own producers Σ Ø generation; sub* include nested subnets. */
    public float demandAvg, demandPeak, genAvg, subDemandAvg, subDemandPeak;
    public final int[] capSources = new int[4];

    public int capKnown() {
        return capSources[1] + capSources[2] + capSources[3];
    }

    /** Share of the known generation capacity in use (0-100), NaN without any known capacity. */
    public float utilisation() {
        return genRate <= 0 ? Float.NaN : Math.min(999, production * 100f / genRate);
    }
    /** Measured transfers with another segment (FE/t into this one, out of it). */
    public record Exchange(long other, float in, float out) {
    }

    public final java.util.List<Exchange> exchanges = new java.util.ArrayList<>();
    public final java.util.List<Long> crossIds = new java.util.ArrayList<>();
    public final java.util.List<Boolean> crossOpen = new java.util.ArrayList<>();

    public boolean isRoot() {
        return partitionPos == null;
    }

    /** Fill of this segment's own buffers (storage blocks, generators, cables) in percent, NaN without any. */
    public float fill() {
        return capacity <= 0 ? Float.NaN : (float) (stored * 100.0 / capacity);
    }

    /** Own balance including transfers: what this segment adds to (or takes from) its own buffers. */
    public float net() {
        return production + flowIn - consumption - flowOut;
    }

    public boolean isAll() {
        return id == ALL_ID;
    }

    public float subFill() {
        return subCapacity <= 0 ? Float.NaN : (float) (subStored * 100.0 / subCapacity);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeLong(id);
        buf.writeLong(parentId);
        buf.writeUtf(name, 64);
        buf.writeByte(priority);
        buf.writeInt(color);
        buf.writeBoolean(partitionPos != null);
        if (partitionPos != null) buf.writeBlockPos(partitionPos);
        buf.writeByte(state);
        buf.writeVarInt(producers);
        buf.writeVarInt(consumers);
        buf.writeVarInt(storages);
        buf.writeVarInt(cables);
        buf.writeVarInt(others);
        buf.writeVarLong(stored);
        buf.writeVarLong(capacity);
        buf.writeFloat(production);
        buf.writeFloat(consumption);
        buf.writeFloat(flowIn);
        buf.writeFloat(flowOut);
        buf.writeVarInt(subProducers);
        buf.writeVarInt(subConsumers);
        buf.writeVarInt(subStorages);
        buf.writeVarLong(subStored);
        buf.writeVarLong(subCapacity);
        buf.writeFloat(subProduction);
        buf.writeFloat(subConsumption);
        buf.writeByte(ruleMode);
        buf.writeVarInt(ruleA);
        buf.writeVarInt(ruleB);
        buf.writeBoolean(ruleInvert);
        buf.writeByte(redstone);
        buf.writeByte(redstoneMode);
        buf.writeVarInt(maxRate);
        buf.writeByte(override);
        buf.writeByte(depth);
        buf.writeVarLong(storageStored);
        buf.writeVarLong(storageCapacity);
        buf.writeVarLong(genStored);
        buf.writeVarLong(genCapacity);
        buf.writeVarLong(cableStored);
        buf.writeVarLong(cableCapacity);
        buf.writeFloat(genRate);
        buf.writeFloat(demandAvg);
        buf.writeFloat(demandPeak);
        buf.writeFloat(genAvg);
        buf.writeFloat(subDemandAvg);
        buf.writeFloat(subDemandPeak);
        for (int c : capSources) buf.writeVarInt(c);
        buf.writeVarInt(exchanges.size());
        for (Exchange e : exchanges) {
            buf.writeLong(e.other());
            buf.writeFloat(e.in());
            buf.writeFloat(e.out());
        }
        buf.writeVarInt(feeders);
        buf.writeVarInt(bypassed);
        buf.writeBoolean(fed);
        buf.writeVarInt(crossIds.size());
        for (int i = 0; i < crossIds.size(); i++) {
            buf.writeLong(crossIds.get(i));
            buf.writeBoolean(crossOpen.get(i));
        }
    }

    public static SegmentStat read(FriendlyByteBuf buf) {
        SegmentStat s = new SegmentStat();
        s.id = buf.readLong();
        s.parentId = buf.readLong();
        s.name = buf.readUtf(64);
        s.priority = buf.readByte();
        s.color = buf.readInt();
        if (buf.readBoolean()) s.partitionPos = buf.readBlockPos();
        s.state = buf.readByte();
        s.producers = buf.readVarInt();
        s.consumers = buf.readVarInt();
        s.storages = buf.readVarInt();
        s.cables = buf.readVarInt();
        s.others = buf.readVarInt();
        s.stored = buf.readVarLong();
        s.capacity = buf.readVarLong();
        s.production = buf.readFloat();
        s.consumption = buf.readFloat();
        s.flowIn = buf.readFloat();
        s.flowOut = buf.readFloat();
        s.subProducers = buf.readVarInt();
        s.subConsumers = buf.readVarInt();
        s.subStorages = buf.readVarInt();
        s.subStored = buf.readVarLong();
        s.subCapacity = buf.readVarLong();
        s.subProduction = buf.readFloat();
        s.subConsumption = buf.readFloat();
        s.ruleMode = buf.readByte();
        s.ruleA = buf.readVarInt();
        s.ruleB = buf.readVarInt();
        s.ruleInvert = buf.readBoolean();
        s.redstone = buf.readByte();
        s.redstoneMode = buf.readByte();
        s.maxRate = buf.readVarInt();
        s.override = buf.readByte();
        s.depth = buf.readByte();
        s.storageStored = buf.readVarLong();
        s.storageCapacity = buf.readVarLong();
        s.genStored = buf.readVarLong();
        s.genCapacity = buf.readVarLong();
        s.cableStored = buf.readVarLong();
        s.cableCapacity = buf.readVarLong();
        s.genRate = buf.readFloat();
        s.demandAvg = buf.readFloat();
        s.demandPeak = buf.readFloat();
        s.genAvg = buf.readFloat();
        s.subDemandAvg = buf.readFloat();
        s.subDemandPeak = buf.readFloat();
        for (int i = 0; i < 4; i++) s.capSources[i] = buf.readVarInt();
        int ex = Math.min(buf.readVarInt(), 256);
        for (int i = 0; i < ex; i++) s.exchanges.add(new Exchange(buf.readLong(), buf.readFloat(), buf.readFloat()));
        s.feeders = buf.readVarInt();
        s.bypassed = buf.readVarInt();
        s.fed = buf.readBoolean();
        int n = Math.min(buf.readVarInt(), 256);
        for (int i = 0; i < n; i++) {
            s.crossIds.add(buf.readLong());
            s.crossOpen.add(buf.readBoolean());
        }
        return s;
    }
}
