package dev.gridwatch.net;

import dev.gridwatch.GridWatch;
import dev.gridwatch.data.DisplaySettings;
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

    public record Subscribe(BlockPos pos, long focus, int range, boolean devices, int sort) implements CustomPacketPayload {
        public static final Type<Subscribe> TYPE = typeOf("subscribe");
        public static final StreamCodec<FriendlyByteBuf, Subscribe> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.pos);
                    b.writeLong(p.focus);
                    b.writeByte(p.range);
                    b.writeBoolean(p.devices);
                    b.writeByte(p.sort);
                },
                b -> new Subscribe(b.readBlockPos(), b.readLong(), b.readByte(), b.readBoolean(), b.readUnsignedByte()));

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

    public record SegmentOverride(BlockPos controller, BlockPos partition, int mode) implements CustomPacketPayload {
        public static final Type<SegmentOverride> TYPE = typeOf("segment_override");
        public static final StreamCodec<FriendlyByteBuf, SegmentOverride> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.controller);
                    b.writeBlockPos(p.partition);
                    b.writeByte(p.mode);
                },
                b -> new SegmentOverride(b.readBlockPos(), b.readBlockPos(), b.readByte()));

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

    public record ControllerConfig(BlockPos pos, boolean enabled, int[] thresholds, int hysteresis, String name, int mode,
                                   int[] capThresholds) implements CustomPacketPayload {
        public static final Type<ControllerConfig> TYPE = typeOf("controller_config");
        public static final StreamCodec<FriendlyByteBuf, ControllerConfig> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.pos);
                    b.writeBoolean(p.enabled);
                    b.writeVarIntArray(p.thresholds);
                    b.writeByte(p.hysteresis);
                    b.writeUtf(p.name, 32);
                    b.writeByte(p.mode);
                    b.writeVarIntArray(p.capThresholds);
                },
                b -> new ControllerConfig(b.readBlockPos(), b.readBoolean(), b.readVarIntArray(8), b.readByte(), b.readUtf(32), b.readByte(),
                        b.readVarIntArray(8)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record DisplayConfig(BlockPos pos, DisplaySettings settings) implements CustomPacketPayload {
        public static final Type<DisplayConfig> TYPE = typeOf("display_config");
        public static final StreamCodec<FriendlyByteBuf, DisplayConfig> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBlockPos(p.pos);
                    p.settings.write(b);
                },
                b -> new DisplayConfig(b.readBlockPos(), DisplaySettings.read(b)));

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
                               int devices, int subnets, java.util.List<String> notes, java.util.List<BlockPos> path) implements CustomPacketPayload {
        public AnalyzerInfo(BlockPos pos, boolean energy, String blockId, int role, int stored, int capacity, float in, float out,
                            boolean inGrid, boolean root, String segment, int color, int priority, int state, int channel, int devices, int subnets) {
            this(pos, energy, blockId, role, stored, capacity, in, out, inGrid, root, segment, color, priority, state, channel, devices, subnets,
                    java.util.List.of(), java.util.List.of());
        }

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
                    b.writeVarInt(p.notes.size());
                    for (String n : p.notes) b.writeUtf(n, 256);
                    b.writeVarInt(Math.min(p.path.size(), 512));
                    for (int i = 0; i < Math.min(p.path.size(), 512); i++) b.writeBlockPos(p.path.get(i));
                },
                b -> new AnalyzerInfo(b.readBlockPos(), b.readBoolean(), b.readUtf(), b.readByte(), b.readVarInt(), b.readVarInt(),
                        b.readFloat(), b.readFloat(), b.readBoolean(), b.readBoolean(), b.readUtf(64), b.readInt(), b.readByte(),
                        b.readByte(), b.readVarInt(), b.readVarInt(), b.readVarInt(), readNotes(b), readPath(b)));

        private static java.util.List<String> readNotes(FriendlyByteBuf b) {
            int n = Math.min(b.readVarInt(), 16);
            java.util.List<String> out = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) out.add(b.readUtf(256));
            return out;
        }

        private static java.util.List<BlockPos> readPath(FriendlyByteBuf b) {
            int n = Math.min(b.readVarInt(), 512);
            java.util.List<BlockPos> out = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) out.add(b.readBlockPos());
            return out;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record XrayRequest(boolean on) implements CustomPacketPayload {
        public static final Type<XrayRequest> TYPE = typeOf("xray_request");
        public static final StreamCodec<FriendlyByteBuf, XrayRequest> CODEC = StreamCodec.of((b, p) -> b.writeBoolean(p.on), b -> new XrayRequest(b.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record XrayResult(BlockPos center, int radius, java.util.List<dev.gridwatch.grid.XrayScanner.Net> nets,
                             java.util.List<dev.gridwatch.grid.XrayScanner.Entry> entries) implements CustomPacketPayload {
        public static final Type<XrayResult> TYPE = typeOf("xray_result");
        public static final StreamCodec<FriendlyByteBuf, XrayResult> CODEC = StreamCodec.of((b, p) -> {
            b.writeBlockPos(p.center);
            b.writeByte(p.radius);
            b.writeVarInt(p.nets.size());
            for (var n : p.nets) {
                b.writeInt(n.color());
                b.writeUtf(n.name(), 64);
                b.writeBoolean(n.off());
                b.writeBoolean(n.untracked());
            }
            b.writeVarInt(p.entries.size());
            for (var e : p.entries) {
                b.writeByte(e.pos().getX() - p.center.getX());
                b.writeByte(e.pos().getY() - p.center.getY());
                b.writeByte(e.pos().getZ() - p.center.getZ());
                b.writeByte(e.kind() | e.flags() << 4);
                b.writeVarInt(e.net());
            }
        }, b -> {
            BlockPos c = b.readBlockPos();
            int r = b.readByte();
            int nn = Math.min(b.readVarInt(), 512);
            java.util.List<dev.gridwatch.grid.XrayScanner.Net> nets = new java.util.ArrayList<>();
            for (int i = 0; i < nn; i++) nets.add(new dev.gridwatch.grid.XrayScanner.Net(b.readInt(), b.readUtf(64), b.readBoolean(), b.readBoolean()));
            int ne = Math.min(b.readVarInt(), 8192);
            java.util.List<dev.gridwatch.grid.XrayScanner.Entry> entries = new java.util.ArrayList<>();
            for (int i = 0; i < ne; i++) {
                BlockPos p = c.offset(b.readByte(), b.readByte(), b.readByte());
                int kf = b.readByte() & 0xFF;
                entries.add(new dev.gridwatch.grid.XrayScanner.Entry(p, (byte) (kf & 15), (byte) (kf >> 4), b.readVarInt()));
            }
            return new XrayResult(c, r, nets, entries);
        });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Details of one FE block for the analyzer's block screen; {@code via} is the monitor/controller whose screen opened it, or null. */
    public record BlockQuery(BlockPos pos, @org.jetbrains.annotations.Nullable BlockPos via) implements CustomPacketPayload {
        public static final Type<BlockQuery> TYPE = typeOf("block_query");
        public static final StreamCodec<FriendlyByteBuf, BlockQuery> CODEC = StreamCodec.of((b, p) -> {
            b.writeBlockPos(p.pos);
            b.writeBoolean(p.via != null);
            if (p.via != null) b.writeBlockPos(p.via);
        }, b -> new BlockQuery(b.readBlockPos(), b.readBoolean() ? b.readBlockPos() : null));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record BlockInfo(BlockPos pos, boolean energy, String blockId, int role, float in, float out, int stored, int capacity,
                            String segment, int color, int channel, float generation, float peak, float nominal, float manual,
                            float effective, int source, float avg, float max) implements CustomPacketPayload {
        public static final Type<BlockInfo> TYPE = typeOf("block_info");
        public static final StreamCodec<FriendlyByteBuf, BlockInfo> CODEC = StreamCodec.of((b, p) -> {
            b.writeBlockPos(p.pos);
            b.writeBoolean(p.energy);
            b.writeUtf(p.blockId, 128);
            b.writeByte(p.role);
            b.writeFloat(p.in);
            b.writeFloat(p.out);
            b.writeVarInt(Math.max(0, p.stored));
            b.writeVarInt(Math.max(0, p.capacity));
            b.writeUtf(p.segment, 64);
            b.writeInt(p.color);
            b.writeVarInt(p.channel);
            b.writeFloat(p.generation);
            b.writeFloat(p.peak);
            b.writeFloat(p.nominal);
            b.writeFloat(p.manual);
            b.writeFloat(p.effective);
            b.writeByte(p.source);
            b.writeFloat(p.avg);
            b.writeFloat(p.max);
        }, b -> new BlockInfo(b.readBlockPos(), b.readBoolean(), b.readUtf(128), b.readByte(), b.readFloat(), b.readFloat(), b.readVarInt(),
                b.readVarInt(), b.readUtf(64), b.readInt(), b.readVarInt(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(),
                b.readFloat(), b.readByte(), b.readFloat(), b.readFloat()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** action: 0 = set manual value, 1 = clear manual value, 2 = reset measured peak, 3 = toggle wireless channel of the held analyzer. */
    public record BlockAction(BlockPos pos, @org.jetbrains.annotations.Nullable BlockPos via, int action, float value) implements CustomPacketPayload {
        public static final int SET = 0, CLEAR = 1, RESET_PEAK = 2, TOGGLE_CHANNEL = 3, RESET_STATS = 4;
        public static final Type<BlockAction> TYPE = typeOf("block_action");
        public static final StreamCodec<FriendlyByteBuf, BlockAction> CODEC = StreamCodec.of((b, p) -> {
            b.writeBlockPos(p.pos);
            b.writeBoolean(p.via != null);
            if (p.via != null) b.writeBlockPos(p.via);
            b.writeByte(p.action);
            b.writeFloat(p.value);
        }, b -> new BlockAction(b.readBlockPos(), b.readBoolean() ? b.readBlockPos() : null, b.readByte(), b.readFloat()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
