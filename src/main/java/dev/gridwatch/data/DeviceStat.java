package dev.gridwatch.data;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

public record DeviceStat(String blockId, BlockPos pos, byte role, float in, float out, int stored, int capacity, float genCapacity, byte capSource,
                         float avg, float max) {
    public DeviceStat(String blockId, BlockPos pos, byte role, float in, float out, int stored, int capacity) {
        this(blockId, pos, role, in, out, stored, capacity, -1, (byte) 0, -1, -1);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(blockId, 128);
        buf.writeBlockPos(pos);
        buf.writeByte(role);
        buf.writeFloat(in);
        buf.writeFloat(out);
        buf.writeVarInt(Math.max(0, stored));
        buf.writeVarInt(Math.max(0, capacity));
        buf.writeFloat(genCapacity);
        buf.writeByte(capSource);
        buf.writeFloat(avg);
        buf.writeFloat(max);
    }

    public static DeviceStat read(FriendlyByteBuf buf) {
        return new DeviceStat(buf.readUtf(128), buf.readBlockPos(), buf.readByte(), buf.readFloat(), buf.readFloat(),
                buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readByte(), buf.readFloat(), buf.readFloat());
    }
}
