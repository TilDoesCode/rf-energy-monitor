package dev.gridwatch.grid;

import dev.gridwatch.block.GridControllerBlock;
import dev.gridwatch.block.GridDisplayBlock;
import dev.gridwatch.block.GridMonitorBlock;
import dev.gridwatch.block.NetworkPartitionBlock;
import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.logic.Role;
import dev.gridwatch.logic.RoleHeuristics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Finds every FE block around a player and tags it with role and network for the analyzer's X-ray view. */
public final class XrayScanner {
    public static final byte CABLE = 0, PRODUCER = 1, CONSUMER = 2, STORAGE = 3, PARTITION = 4, GRIDWATCH = 5, OTHER = 6;
    public static final byte FLAG_OFF = 1, FLAG_BYPASSED = 2;
    public static final int UNTRACKED_COLOR = 0xFFB0B8C4, ROOT_COLOR = 0xFFE8892B, CROSS_COLOR = 0xFFF2F4F7;

    /** One network shown in the legend; {@code off} when it is switched off or has no open supply route. */
    public record Net(int color, String name, boolean off, boolean untracked) {
    }

    public record Entry(BlockPos pos, byte kind, byte flags, int net) {
    }

    public record Result(List<Net> nets, List<Entry> entries) {
    }

    private XrayScanner() {
    }

    public static Result scan(ServerLevel level, BlockPos center, int radius, int max) {
        long r2 = (long) radius * radius;
        Map<BlockPos, BlockEntity> candidates = new HashMap<>();
        ChunkPos c0 = new ChunkPos(center.offset(-radius, 0, -radius)), c1 = new ChunkPos(center.offset(radius, 0, radius));
        for (int cx = c0.x; cx <= c1.x; cx++) {
            for (int cz = c0.z; cz <= c1.z; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                LevelChunk chunk = level.getChunk(cx, cz);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be.getBlockPos().distSqr(center) <= r2) candidates.put(be.getBlockPos().immutable(), be);
                }
            }
        }
        List<GridInstance> grids = new ArrayList<>();
        for (GridInstance g : GridManager.all()) {
            if (!g.isAlive()) continue;
            grids.add(g);
            for (GlobalPos p : g.topology().nodes.keySet()) {
                if (p.dimension() == level.dimension() && p.pos().distSqr(center) <= r2) candidates.putIfAbsent(p.pos(), null);
            }
            for (GlobalPos p : g.topology().partitions.keySet()) {
                if (p.dimension() == level.dimension() && p.pos().distSqr(center) <= r2) candidates.putIfAbsent(p.pos(), null);
            }
        }
        Map<String, Integer> netIndex = new LinkedHashMap<>();
        List<Net> nets = new ArrayList<>();
        List<Entry> entries = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockEntity> e : candidates.entrySet()) {
            BlockPos pos = e.getKey();
            GlobalPos gp = GlobalPos.of(level.dimension(), pos);
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();
            GridInstance grid = null;
            for (GridInstance g : grids) {
                if (g.contains(gp)) {
                    grid = g;
                    break;
                }
            }
            byte kind;
            byte flags = 0;
            int net;
            if (block instanceof NetworkPartitionBlock) {
                kind = PARTITION;
                PartitionLink link = grid == null ? null : grid.topology().links.get(gp);
                if (link == null) {
                    net = untracked(netIndex, nets);
                } else if (link.kind == PartitionLink.Kind.CROSS) {
                    net = net(netIndex, nets, CROSS_COLOR, "\u0001cross", false, false);
                } else {
                    Segment seg = grid.topology().segments.get(link.kind == PartitionLink.Kind.FEED ? link.segB : link.segA);
                    net = segmentNet(netIndex, nets, grid, seg);
                    if (link.kind == PartitionLink.Kind.BYPASSED) flags |= FLAG_BYPASSED;
                }
                if (level.getBlockEntity(pos) instanceof PartitionBlockEntity pbe && !pbe.isPassing()) flags |= FLAG_OFF;
            } else if (block instanceof GridMonitorBlock || block instanceof GridControllerBlock || block instanceof GridDisplayBlock) {
                if (block instanceof GridDisplayBlock) continue;
                kind = GRIDWATCH;
                Segment seg = grid == null ? null : grid.topology().segmentOf(gp);
                net = seg == null ? untracked(netIndex, nets) : segmentNet(netIndex, nets, grid, seg);
            } else {
                DeviceNode node = grid == null ? null : grid.topology().nodes.get(gp);
                Role role;
                if (node != null) {
                    role = node.role;
                    Segment seg = grid.topology().segments.get(node.segment);
                    net = segmentNet(netIndex, nets, grid, seg);
                    if (!active(seg)) flags |= FLAG_OFF;
                } else {
                    role = unmanagedRole(level, pos, state, e.getValue());
                    if (role == null) continue;
                    net = untracked(netIndex, nets);
                }
                kind = switch (role) {
                    case CABLE, WIRELESS -> CABLE;
                    case PRODUCER -> PRODUCER;
                    case CONSUMER -> CONSUMER;
                    case STORAGE -> STORAGE;
                    case GRIDWATCH -> GRIDWATCH;
                    default -> OTHER;
                };
            }
            entries.add(new Entry(pos, kind, flags, net));
        }
        entries.sort(Comparator.comparingDouble(en -> en.pos().distSqr(center)));
        if (entries.size() > max) entries = new ArrayList<>(entries.subList(0, max));
        return new Result(nets, entries);
    }

    /** Role of an FE block that is not part of any monitored grid, or null when it carries no energy. */
    private static Role unmanagedRole(ServerLevel level, BlockPos pos, BlockState state, BlockEntity be) {
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        IEnergyStorage cap = null;
        for (Direction d : new Direction[]{null, Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            try {
                cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, state, be, d);
            } catch (RuntimeException ex) {
                cap = null;
            }
            if (cap != null) break;
        }
        if (cap == null) return RoleHeuristics.isPassiveConduit(path) ? Role.CABLE : null;
        return RoleHeuristics.classify(path, cap.canReceive(), cap.canExtract(), cap.getMaxEnergyStored(), 0, 0);
    }

    private static boolean active(Segment s) {
        return s.isRoot() || s.on && s.fed;
    }

    private static int segmentNet(Map<String, Integer> idx, List<Net> nets, GridInstance grid, Segment seg) {
        String key = grid.anchor + "|" + seg.id();
        Integer i = idx.get(key);
        if (i != null) return i;
        int color = seg.isRoot() ? ROOT_COLOR : grid.segmentColor(seg);
        String name = grid.segmentName(seg);
        nets.add(new Net(color, name.isEmpty() && seg.isRoot() ? "\u0001root" : name, !active(seg), false));
        idx.put(key, nets.size() - 1);
        return nets.size() - 1;
    }

    private static int untracked(Map<String, Integer> idx, List<Net> nets) {
        return net(idx, nets, UNTRACKED_COLOR, "\u0001untracked", false, true);
    }

    private static int net(Map<String, Integer> idx, List<Net> nets, int color, String name, boolean off, boolean untracked) {
        Integer i = idx.get(name);
        if (i != null) return i;
        nets.add(new Net(color, name, off, untracked));
        idx.put(name, nets.size() - 1);
        return nets.size() - 1;
    }
}
