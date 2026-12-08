package dev.gridwatch.data;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;

/** Everything a screen or display needs to draw a grid, built on the server once per second. */
public final class GridSnapshot {
    public static final StreamCodec<FriendlyByteBuf, GridSnapshot> STREAM_CODEC = StreamCodec.of((b, s) -> s.write(b), GridSnapshot::read);

    public long gameTime;
    public boolean hasController;
    public boolean controllerEnabled;
    public int shedFrom = 5;
    public boolean balanceMode;
    public int totalNodes;
    public int[] thresholds = new int[5];
    public int hysteresis = 10;
    /** Load shedding mode (0 storage, 1 capacity, 2 both), capacity thresholds and what each decider wants on its own. */
    public int shedMode;
    public int[] capThresholds = new int[5];
    public int storageFrom = 5, capacityFrom = 5;
    /** Restart plan per level L (levels 0..L running): expected demand, Ø, peak and generation capacity in FE/t. */
    public float[] planDemand = new float[5], planAvg = new float[5], planPeak = new float[5], planCap = new float[5];
    public String gridName = "";
    public boolean truncated;
    public final List<SegmentStat> segments = new ArrayList<>();
    public long focusId;
    public int range;
    public float[] production = new float[0];
    public float[] consumption = new float[0];
    public float[] fill = new float[0];
    public float[] flow = new float[0];
    public float[] inflow = new float[0];
    public float[] outflow = new float[0];
    /** Storage-block fill of the whole grid used by load shedding and storage rules (NaN = none). */
    public float controlFill = Float.NaN;
    public final List<DeviceStat> devices = new ArrayList<>();
    public final List<String> warnings = new ArrayList<>();

    public SegmentStat root() {
        return segments.isEmpty() ? null : segments.get(0);
    }

    public SegmentStat segment(long id) {
        if (id == SegmentStat.ALL_ID) return whole();
        for (SegmentStat s : segments) if (s.id == id) return s;
        return root();
    }

    private SegmentStat whole;

    /** All segments summed up (own values add up to the whole grid); internal transfers count as in- and outflow alike. */
    public SegmentStat whole() {
        if (whole != null || segments.isEmpty()) return whole;
        SegmentStat w = new SegmentStat();
        SegmentStat r = root();
        w.id = SegmentStat.ALL_ID;
        w.parentId = -1;
        w.name = gridName;
        w.state = SegmentStat.ROOT;
        w.color = r.color;
        for (SegmentStat s : segments) {
            w.producers += s.producers;
            w.consumers += s.consumers;
            w.storages += s.storages;
            w.cables += s.cables;
            w.others += s.others;
            w.stored += s.stored;
            w.capacity += s.capacity;
            w.production += s.production;
            w.consumption += s.consumption;
            w.flowIn += s.flowIn;
            w.storageStored += s.storageStored;
            w.storageCapacity += s.storageCapacity;
            w.genStored += s.genStored;
            w.genCapacity += s.genCapacity;
            w.cableStored += s.cableStored;
            w.cableCapacity += s.cableCapacity;
            w.genRate += s.genRate;
            w.demandAvg += s.demandAvg;
            w.demandPeak += s.demandPeak;
            w.genAvg += s.genAvg;
            for (int i = 0; i < 4; i++) w.capSources[i] += s.capSources[i];
        }
        w.flowOut = w.flowIn;
        w.subProducers = w.producers;
        w.subConsumers = w.consumers;
        w.subStorages = w.storages;
        w.subStored = w.stored;
        w.subCapacity = w.capacity;
        w.subProduction = w.production;
        w.subConsumption = w.consumption;
        w.subDemandAvg = w.demandAvg;
        w.subDemandPeak = w.demandPeak;
        whole = w;
        return w;
    }

    /** Number of subnets that are currently switched off (any reason), and of all subnets. */
    public int[] subnetCounts() {
        int off = 0, all = 0;
        for (SegmentStat s : segments) {
            if (s.isRoot()) continue;
            all++;
            if (!s.fed || s.state == SegmentStat.MANUAL_OFF || s.state == SegmentStat.RULE_OFF || s.state == SegmentStat.SHED
                    || s.state == SegmentStat.REDSTONE_OFF || s.state == SegmentStat.FORCED_OFF) off++;
        }
        return new int[]{off, all};
    }

    public SegmentStat focus() {
        return segment(focusId);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarLong(gameTime);
        buf.writeBoolean(hasController);
        buf.writeBoolean(controllerEnabled);
        buf.writeByte(shedFrom);
        buf.writeBoolean(balanceMode);
        buf.writeVarInt(totalNodes);
        buf.writeVarIntArray(thresholds);
        buf.writeByte(hysteresis);
        buf.writeByte(shedMode);
        buf.writeVarIntArray(capThresholds);
        buf.writeByte(storageFrom);
        buf.writeByte(capacityFrom);
        for (float[] a : new float[][]{planDemand, planAvg, planPeak, planCap}) for (int i = 0; i < 5; i++) buf.writeFloat(a[i]);
        buf.writeUtf(gridName, 64);
        buf.writeBoolean(truncated);
        buf.writeVarInt(segments.size());
        for (SegmentStat s : segments) s.write(buf);
        buf.writeLong(focusId);
        buf.writeByte(range);
        writeArray(buf, production);
        writeArray(buf, consumption);
        writeArray(buf, fill);
        writeArray(buf, flow);
        writeArray(buf, inflow);
        writeArray(buf, outflow);
        buf.writeFloat(controlFill);
        buf.writeVarInt(devices.size());
        for (DeviceStat d : devices) d.write(buf);
        buf.writeVarInt(warnings.size());
        for (String w : warnings) buf.writeUtf(w, 256);
    }

    public static GridSnapshot read(FriendlyByteBuf buf) {
        GridSnapshot s = new GridSnapshot();
        s.gameTime = buf.readVarLong();
        s.hasController = buf.readBoolean();
        s.controllerEnabled = buf.readBoolean();
        s.shedFrom = buf.readByte();
        s.balanceMode = buf.readBoolean();
        s.totalNodes = buf.readVarInt();
        s.thresholds = buf.readVarIntArray(8);
        s.hysteresis = buf.readByte();
        s.shedMode = buf.readByte();
        s.capThresholds = buf.readVarIntArray(8);
        s.storageFrom = buf.readByte();
        s.capacityFrom = buf.readByte();
        for (float[] a : new float[][]{s.planDemand, s.planAvg, s.planPeak, s.planCap}) for (int i = 0; i < 5; i++) a[i] = buf.readFloat();
        s.gridName = buf.readUtf(64);
        s.truncated = buf.readBoolean();
        int n = buf.readVarInt();
        for (int i = 0; i < n; i++) s.segments.add(SegmentStat.read(buf));
        s.focusId = buf.readLong();
        s.range = buf.readByte();
        s.production = readArray(buf);
        s.consumption = readArray(buf);
        s.fill = readArray(buf);
        s.flow = readArray(buf);
        s.inflow = readArray(buf);
        s.outflow = readArray(buf);
        s.controlFill = buf.readFloat();
        int d = buf.readVarInt();
        for (int i = 0; i < d; i++) s.devices.add(DeviceStat.read(buf));
        int w = buf.readVarInt();
        for (int i = 0; i < w; i++) s.warnings.add(buf.readUtf(256));
        return s;
    }

    private static void writeArray(FriendlyByteBuf buf, float[] a) {
        buf.writeVarInt(a.length);
        for (float f : a) buf.writeFloat(f);
    }

    private static float[] readArray(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 4096);
        float[] a = new float[n];
        for (int i = 0; i < n; i++) a[i] = buf.readFloat();
        return a;
    }

    public byte[] toBytes() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        write(buf);
        byte[] out = new byte[buf.readableBytes()];
        buf.readBytes(out);
        buf.release();
        return out;
    }

    public static GridSnapshot fromBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
        try {
            return read(buf);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
