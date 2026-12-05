package dev.gridwatch.net;

import dev.gridwatch.GridWatch;
import dev.gridwatch.data.GridSnapshot;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public final class Payloads {
    private Payloads() {
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(GridWatch.MODID, name));
    }

    public record Subscribe(BlockPos pos, long focus, int range, boolean devices) implements CustomPacketPayload {
        public static final Type<Subscribe> TYPE = typeOf("subscribe");
        public static final StreamCodec<FriendlyByteBuf, Subscribe> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.pos);
                    b.writeLong(p.focus);
                    b.writeByte(p.range);
                    b.writeBoolean(p.devices);
                },
                b -> new Subscribe(b.readBlockPos(), b.readLong(), b.readByte(), b.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Snapshot(BlockPos pos, GridSnapshot snapshot) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = typeOf("snapshot");
        public static final StreamCodec<FriendlyByteBuf, Snapshot> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.pos);
                    p.snapshot.write(b);
                },
                b -> new Snapshot(b.readBlockPos(), GridSnapshot.read(b)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PartitionConfig(BlockPos pos, String name, int priority, int color, boolean on, int direction, int redstoneMode) implements CustomPacketPayload {
        public static final Type<PartitionConfig> TYPE = typeOf("partition_config");
        public static final StreamCodec<FriendlyByteBuf, PartitionConfig> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.pos);
                    b.writeUtf(p.name, 32);
                    b.writeByte(p.priority);
                    b.writeInt(p.color);
                    b.writeBoolean(p.on);
                    b.writeByte(p.direction);
                    b.writeByte(p.redstoneMode);
                },
                b -> new PartitionConfig(b.readBlockPos(), b.readUtf(32), b.readByte(), b.readInt(), b.readBoolean(), b.readByte(), b.readByte()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PartitionRule(BlockPos controller, BlockPos partition, int mode, int a, int b, boolean invert, int maxRate) implements CustomPacketPayload {
        public static final Type<PartitionRule> TYPE = typeOf("partition_rule");
        public static final StreamCodec<FriendlyByteBuf, PartitionRule> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.controller);
                    b.writeBlockPos(p.partition);
                    b.writeByte(p.mode);
                    b.writeVarInt(p.a);
                    b.writeVarInt(p.b);
                    b.writeBoolean(p.invert);
                    b.writeVarInt(p.maxRate);
                },
                b -> new PartitionRule(b.readBlockPos(), b.readBlockPos(), b.readByte(), b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ControllerConfig(BlockPos pos, boolean enabled, int[] thresholds, int hysteresis, String name) implements CustomPacketPayload {
        public static final Type<ControllerConfig> TYPE = typeOf("controller_config");
        public static final StreamCodec<FriendlyByteBuf, ControllerConfig> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.pos);
                    b.writeBoolean(p.enabled);
                    b.writeVarIntArray(p.thresholds);
                    b.writeByte(p.hysteresis);
                    b.writeUtf(p.name, 32);
                },
                b -> new ControllerConfig(b.readBlockPos(), b.readBoolean(), b.readVarIntArray(8), b.readByte(), b.readUtf(32)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record DisplayConfig(BlockPos pos, int view, long focus, int range) implements CustomPacketPayload {
        public static final Type<DisplayConfig> TYPE = typeOf("display_config");
        public static final StreamCodec<FriendlyByteBuf, DisplayConfig> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.pos);
                    b.writeByte(p.view);
                    b.writeLong(p.focus);
                    b.writeByte(p.range);
                },
                b -> new DisplayConfig(b.readBlockPos(), b.readByte(), b.readLong(), b.readByte()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record AnalyzerQuery(BlockPos pos) implements CustomPacketPayload {
        public static final Type<AnalyzerQuery> TYPE = typeOf("analyzer_query");
        public static final StreamCodec<ByteBuf, AnalyzerQuery> CODEC = BlockPos.STREAM_CODEC.map(AnalyzerQuery::new, AnalyzerQuery::pos);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record AnalyzerInfo(BlockPos pos, boolean energy, String blockId, int role, int stored, int capacity, float in, float out,
                               boolean inGrid, boolean root, String segment, int color, int priority, int state, int channel,
                               int devices, int subnets) implements CustomPacketPayload {
        public static final Type<AnalyzerInfo> TYPE = typeOf("analyzer_info");
        public static final StreamCodec<RegistryFriendlyByteBuf, AnalyzerInfo> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.pos);
                    b.writeBoolean(p.energy);
                    b.writeUtf(p.blockId);
                    b.writeByte(p.role);
                    b.writeVarInt(Math.max(0, p.stored));
                    b.writeVarInt(Math.max(0, p.capacity));
                    b.writeFloat(p.in);
                    b.writeFloat(p.out);
                    b.writeBoolean(p.inGrid);
                    b.writeBoolean(p.root);
                    b.writeUtf(p.segment, 64);
                    b.writeInt(p.color);
                    b.writeByte(p.priority);
                    b.writeByte(p.state);
                    b.writeVarInt(p.channel);
                    b.writeVarInt(p.devices);
                    b.writeVarInt(p.subnets);
                },
                b -> new AnalyzerInfo(b.readBlockPos(), b.readBoolean(), b.readUtf(), b.readByte(), b.readVarInt(), b.readVarInt(),
                        b.readFloat(), b.readFloat(), b.readBoolean(), b.readBoolean(), b.readUtf(64), b.readInt(), b.readByte(),
                        b.readByte(), b.readVarInt(), b.readVarInt(), b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
