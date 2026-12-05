package dev.gridwatch.grid;

import dev.gridwatch.block.GridControllerBlock;
import dev.gridwatch.block.GridMonitorBlock;
import dev.gridwatch.block.NetworkPartitionBlock;
import dev.gridwatch.logic.Role;
import dev.gridwatch.logic.RoleHeuristics;
import dev.gridwatch.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Breadth-first discovery of an FE grid purely through the NeoForge energy capability. */
public final class GridScanner {
    private record Seed(GlobalPos pos, @Nullable Direction from) {
    }

    private record Pending(Seed seed, int parent, GlobalPos partition, Direction upstreamFace) {
    }

    private record PartitionVisit(int segment, Direction face) {
    }

    private final MinecraftServer server;
    private final int maxNodes;
    private final Map<GlobalPos, DeviceNode> previous;
    private final GridTopology topo = new GridTopology();
    private final Map<GlobalPos, Integer> visited = new HashMap<>();
    private final Map<GlobalPos, PartitionVisit> partitionVisits = new HashMap<>();
    private final Deque<Pending> pending = new ArrayDeque<>();
    private final WirelessLinks links;

    private GridScanner(MinecraftServer server, int maxNodes, Map<GlobalPos, DeviceNode> previous) {
        this.server = server;
        this.maxNodes = maxNodes;
        this.previous = previous;
        this.links = WirelessLinks.get(server);
    }

    public static GridTopology scan(MinecraftServer server, GlobalPos anchor, int maxNodes, Map<GlobalPos, DeviceNode> previous) {
        GridScanner s = new GridScanner(server, maxNodes, previous);
        s.run(anchor);
        return s.topo;
    }

    private void run(GlobalPos anchor) {
        ServerLevel level = server.getLevel(anchor.dimension());
        if (level != null && level.getBlockState(anchor.pos()).getBlock() instanceof NetworkPartitionBlock) {
            Direction.Axis axis = level.getBlockState(anchor.pos()).getValue(NetworkPartitionBlock.AXIS);
            Direction d = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE);
            anchor = GlobalPos.of(anchor.dimension(), anchor.pos().relative(d));
            pending.add(new Pending(new Seed(anchor, d.getOpposite()), -1, null, null));
        } else {
            pending.add(new Pending(new Seed(anchor, null), -1, null, null));
        }
        while (!pending.isEmpty()) {
            Pending p = pending.poll();
            if (visited.containsKey(p.seed.pos)) {
                if (p.partition != null) topo.warnings.add("gridwatch.warning.loop|" + fmt(p.partition));
                continue;
            }
            Segment seg = new Segment(topo.segments.size());
            seg.parent = p.parent;
            seg.partition = p.partition;
            seg.upstreamFace = p.upstreamFace;
            topo.segments.add(seg);
            if (p.partition != null) topo.partitions.put(p.partition, seg.index);
            flood(seg, p.seed);
        }
        if (topo.segments.isEmpty()) {
            Segment seg = new Segment(0);
            topo.segments.add(seg);
        }
        chooseRoot();
        for (Segment s : topo.segments) {
            s.children.clear();
        }
        for (Segment s : topo.segments) if (s.parent >= 0) topo.segments.get(s.parent).children.add(s.index);
        topo.ordered();
        if (topo.controllers.size() > 1) topo.warnings.add("gridwatch.warning.multiple_controllers");
    }

    private void flood(Segment seg, Seed start) {
        Deque<Seed> queue = new ArrayDeque<>();
        queue.add(start);
        while (!queue.isEmpty()) {
            Seed s = queue.poll();
            if (visited.containsKey(s.pos)) continue;
            if (topo.nodes.size() >= maxNodes) {
                topo.truncated = true;
                return;
            }
            ServerLevel level = server.getLevel(s.pos.dimension());
            BlockPos pos = s.pos.pos();
            if (level == null || !level.isLoaded(pos)) continue;
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();

            if (block instanceof NetworkPartitionBlock) {
                handlePartition(seg, s, state);
                continue;
            }
            if (state.is(ModTags.IGNORED)) continue;
            boolean own = block instanceof GridMonitorBlock || block instanceof GridControllerBlock;
            BlockEntity be = level.getBlockEntity(pos);
            Direction side = s.from;
            IEnergyStorage cap = lookup(level, pos, state, be, side);
            if (cap == null && side != null) {
                cap = lookup(level, pos, state, be, null);
                if (cap != null) side = null;
            }
            if (cap == null && side == null && s.from == null) {
                for (Direction d : Direction.values()) {
                    cap = lookup(level, pos, state, be, d);
                    if (cap != null) {
                        side = d;
                        break;
                    }
                }
            }
            boolean passive = cap == null && !own && RoleHeuristics.isPassiveConduit(BuiltInRegistries.BLOCK.getKey(block).getPath());
            if (cap == null && !own && !passive) continue;

            visited.put(s.pos, seg.index);
            DeviceNode node = new DeviceNode(s.pos, block, side);
            node.segment = seg.index;
            DeviceNode old = previous.get(s.pos);
            if (old != null && old.block == block) node.inherit(old);
            if (passive) {
                node.role = Role.CABLE;
            } else if (own) {
                node.role = Role.GRIDWATCH;
                if (block instanceof GridControllerBlock) topo.controllers.add(s.pos);
                else topo.monitors.add(s.pos);
            } else {
                node.canReceive = cap.canReceive();
                node.canExtract = cap.canExtract();
                node.capacity = cap.getMaxEnergyStored();
                node.role = classify(state, node);
            }
            seg.devices.add(node);
            topo.nodes.put(s.pos, node);

            boolean expand = own || s.from == null || node.role.conducts();
            if (expand) {
                for (Direction d : Direction.values()) {
                    if (!own && !passive && lookup(level, pos, state, be, d) == null) continue;
                    queue.add(new Seed(GlobalPos.of(s.pos.dimension(), pos.relative(d)), d.getOpposite()));
                }
            }
            if (!own) {
                for (GlobalPos linked : links.linkedTo(s.pos)) {
                    if (!visited.containsKey(linked)) queue.add(new Seed(linked, null));
                }
            }
        }
    }

    private void handlePartition(Segment seg, Seed s, BlockState state) {
        Direction.Axis axis = state.getValue(NetworkPartitionBlock.AXIS);
        if (s.from == null || s.from.getAxis() != axis) return;
        PartitionVisit pv = partitionVisits.get(s.pos);
        if (pv == null) {
            partitionVisits.put(s.pos, new PartitionVisit(seg.index, s.from));
            Direction out = s.from.getOpposite();
            Seed child = new Seed(GlobalPos.of(s.pos.dimension(), s.pos.pos().relative(out)), s.from);
            pending.add(new Pending(child, seg.index, s.pos, s.from));
        } else if (pv.face != s.from) {
            Integer child = topo.partitions.get(s.pos);
            if (child == null || child != seg.index) topo.warnings.add("gridwatch.warning.loop|" + fmt(s.pos));
        }
    }

    @Nullable
    private static IEnergyStorage lookup(ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity be, @Nullable Direction side) {
        try {
            return level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, state, be, side);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Role classify(BlockState state, DeviceNode node) {
        if (state.is(ModTags.CABLES)) return Role.CABLE;
        if (state.is(ModTags.STORAGE)) return Role.STORAGE;
        if (state.is(ModTags.PRODUCERS)) return Role.PRODUCER;
        if (state.is(ModTags.CONSUMERS)) return Role.CONSUMER;
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return RoleHeuristics.classify(path, node.canReceive, node.canExtract, node.capacity, node.totalIn, node.totalOut);
    }

    private void chooseRoot() {
        int root = 0;
        if (!topo.controllers.isEmpty()) {
            root = topo.nodes.get(topo.controllers.get(0)).segment;
        } else if (!topo.monitors.isEmpty()) {
            root = topo.nodes.get(topo.monitors.get(0)).segment;
        } else {
            int best = -1;
            for (Segment s : topo.segments) {
                if (best < 0 || s.devices.size() > topo.segments.get(best).devices.size()) best = s.index;
            }
            root = Math.max(0, best);
        }
        reroot(root);
        topo.root = root;
    }

    /** Makes {@code newRoot} the tree root by flipping the parent links on its path to the old root. */
    private void reroot(int newRoot) {
        List<Integer> path = new ArrayList<>();
        for (int i = newRoot; i >= 0; i = topo.segments.get(i).parent) path.add(i);
        for (int k = path.size() - 1; k >= 1; k--) {
            Segment parent = topo.segments.get(path.get(k));
            Segment child = topo.segments.get(path.get(k - 1));
            parent.parent = child.index;
            parent.partition = child.partition;
            parent.upstreamFace = child.upstreamFace == null ? null : child.upstreamFace.getOpposite();
            topo.partitions.put(parent.partition, parent.index);
        }
        Segment r = topo.segments.get(newRoot);
        r.parent = -1;
        r.partition = null;
        r.upstreamFace = null;
    }

    private static String fmt(GlobalPos p) {
        return p.pos().getX() + ", " + p.pos().getY() + ", " + p.pos().getZ();
    }
}
