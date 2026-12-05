package dev.gridwatch.data;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

public record DeviceStat(String blockId, BlockPos pos, byte role, float in, float out, int stored, int capacity) {
    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(blockId, 128);
        buf.writeBlockPos(pos);
        buf.writeByte(role);
        buf.writeFloat(in);
        buf.writeFloat(out);
        buf.writeVarInt(Math.max(0, stored));
        buf.writeVarInt(Math.max(0, capacity));
    }

    public static DeviceStat read(FriendlyByteBuf buf) {
        return new DeviceStat(buf.readUtf(128), buf.readBlockPos(), buf.readByte(), buf.readFloat(), buf.readFloat(),
                buf.readVarInt(), buf.readVarInt());
    }
}
