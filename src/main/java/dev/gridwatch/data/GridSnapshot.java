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
        for (SegmentStat s : segments) if (s.id == id) return s;
        return root();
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
