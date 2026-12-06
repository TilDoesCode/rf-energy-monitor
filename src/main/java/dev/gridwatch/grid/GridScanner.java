package dev.gridwatch.grid;

import dev.gridwatch.block.GridControllerBlock;
import dev.gridwatch.block.GridMonitorBlock;
import dev.gridwatch.block.NetworkPartitionBlock;
import dev.gridwatch.block.entity.PartitionBlockEntity;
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
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Discovers an FE grid through the NeoForge energy capability in two steps: first it floods the regions that are
 * electrically connected without crossing a partition, then it classifies every partition as feed, cross link or bypassed.
 */
public final class GridScanner {
    private record Seed(GlobalPos pos, @Nullable Direction from) {
    }

    /** A region to flood, optionally reached through the given partition face. */
    private record Pending(Seed seed, @Nullable GlobalPos partition, @Nullable Direction face) {
    }

    private record Edge(GlobalPos partition, int a, Direction faceA, int b, long stamp) {
        int other(int r) {
            return r == a ? b : a;
        }
    }

    private final MinecraftServer server;
    private final int maxNodes;
    private final Map<GlobalPos, DeviceNode> previous;
    private final GridTopology topo = new GridTopology();
    private final Map<GlobalPos, Integer> visited = new HashMap<>();
    private final Map<GlobalPos, EnumMap<Direction, Integer>> partitionFaces = new LinkedHashMap<>();
    private final Map<GlobalPos, List<GlobalPos>> adjacency = new HashMap<>();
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
            pending.add(new Pending(new Seed(GlobalPos.of(anchor.dimension(), anchor.pos().relative(d)), d.getOpposite()), anchor, d));
        } else {
            pending.add(new Pending(new Seed(anchor, null), null, null));
        }
        while (!pending.isEmpty()) {
            Pending p = pending.poll();
            Integer existing = visited.get(p.seed.pos);
            int region;
            if (existing != null) {
                region = existing;
            } else {
                Segment seg = new Segment(topo.segments.size());
                topo.segments.add(seg);
                region = seg.index;
                flood(seg, p.seed);
            }
            if (p.partition != null) contact(p.partition, p.face, region);
        }
        if (topo.segments.isEmpty()) topo.segments.add(new Segment(0));
        int root = chooseRoot();
        buildTree(root);
        topo.ordered();
        if (topo.controllers.size() > 1) topo.warnings.add("gridwatch.warning.multiple_controllers");
    }

    private void flood(Segment seg, Seed start) {
        Deque<Seed> queue = new ArrayDeque<>();
        queue.add(start);
        while (!queue.isEmpty()) {
            Seed s = queue.poll();
            ServerLevel level = server.getLevel(s.pos.dimension());
            BlockPos pos = s.pos.pos();
            if (level == null || !level.isLoaded(pos)) continue;
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();
            if (block instanceof NetworkPartitionBlock) {
                handlePartition(seg, s, state);
                continue;
            }
            Integer seen = visited.get(s.pos);
            if (seen != null) {
                DeviceNode n = topo.nodes.get(s.pos);
                if (seen != seg.index && n != null && !n.role.conducts() && n.role != Role.GRIDWATCH && n.alsoIn < 0) {
                    n.alsoIn = seg.index;
                    seg.sharedTerminals++;
                }
                continue;
            }
            if (topo.nodes.size() >= maxNodes) {
                topo.truncated = true;
                return;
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

            if (own || s.from == null || node.role.conducts()) {
                for (Direction d : Direction.values()) {
                    if (!own && !passive && lookup(level, pos, state, be, d) == null) continue;
                    GlobalPos n = GlobalPos.of(s.pos.dimension(), pos.relative(d));
                    link(s.pos, n);
                    queue.add(new Seed(n, d.getOpposite()));
                }
                if (!own) {
                    for (GlobalPos linked : links.linkedTo(s.pos)) {
                        link(s.pos, linked);
                        queue.add(new Seed(linked, null));
                    }
                }
            }
        }
    }

    private void link(GlobalPos a, GlobalPos b) {
        adjacency.computeIfAbsent(a, k -> new ArrayList<>()).add(b);
        adjacency.computeIfAbsent(b, k -> new ArrayList<>()).add(a);
    }

    private void handlePartition(Segment seg, Seed s, BlockState state) {
        Direction.Axis axis = state.getValue(NetworkPartitionBlock.AXIS);
        if (s.from == null || s.from.getAxis() != axis) return;
        contact(s.pos, s.from, seg.index);
    }

    /** Records that {@code region} touches the partition on {@code face} and queues the opposite side once. */
    private void contact(GlobalPos partition, Direction face, int region) {
        EnumMap<Direction, Integer> faces = partitionFaces.computeIfAbsent(partition, k -> new EnumMap<>(Direction.class));
        if (faces.containsKey(face)) return;
        faces.put(face, region);
        Direction out = face.getOpposite();
        if (!faces.containsKey(out)) {
            pending.add(new Pending(new Seed(GlobalPos.of(partition.dimension(), partition.pos().relative(out)), face), partition, out));
        }
    }

    private int chooseRoot() {
        if (!topo.controllers.isEmpty()) return topo.nodes.get(topo.controllers.get(0)).segment;
        if (!topo.monitors.isEmpty()) return topo.nodes.get(topo.monitors.get(0)).segment;
        int best = 0;
        for (Segment s : topo.segments) if (s.devices.size() > topo.segments.get(best).devices.size()) best = s.index;
        return best;
    }

    /** Classifies partitions and builds the subnet tree: parent = neighbour closest to the root, other links are cross links. */
    private void buildTree(int root) {
        topo.root = root;
        List<Edge> edges = new ArrayList<>();
        for (Map.Entry<GlobalPos, EnumMap<Direction, Integer>> e : partitionFaces.entrySet()) {
            GlobalPos p = e.getKey();
            EnumMap<Direction, Integer> faces = e.getValue();
            if (faces.size() < 2) {
                Map.Entry<Direction, Integer> only = faces.entrySet().iterator().next();
                topo.links.put(p, new PartitionLink(p, PartitionLink.Kind.DANGLING, only.getValue(), only.getValue(), only.getKey(), List.of()));
                topo.partitions.put(p, only.getValue());
                continue;
            }
            Direction fa = faces.keySet().stream().filter(d -> d.getAxisDirection() == Direction.AxisDirection.NEGATIVE).findFirst().orElseThrow();
            int a = faces.get(fa), b = faces.get(fa.getOpposite());
            if (a == b) {
                List<GlobalPos> path = bypassPath(p, fa);
                topo.links.put(p, new PartitionLink(p, PartitionLink.Kind.BYPASSED, a, a, fa, path));
                topo.partitions.put(p, a);
                topo.segments.get(a).bypassed.add(p);
                continue;
            }
            edges.add(new Edge(p, a, fa, b, configStamp(p)));
        }
        edges.sort(Comparator.comparingLong(e -> e.partition.pos().asLong()));
        Map<Integer, List<Edge>> byRegion = new HashMap<>();
        for (Edge e : edges) {
            byRegion.computeIfAbsent(e.a, k -> new ArrayList<>()).add(e);
            byRegion.computeIfAbsent(e.b, k -> new ArrayList<>()).add(e);
        }
        int n = topo.segments.size();
        int[] depth = new int[n];
        java.util.Arrays.fill(depth, -1);
        depth[root] = 0;
        List<Integer> layer = List.of(root);
        while (!layer.isEmpty()) {
            Map<Integer, Edge> best = new LinkedHashMap<>();
            for (int r : layer) {
                for (Edge e : byRegion.getOrDefault(r, List.of())) {
                    int o = e.other(r);
                    if (depth[o] >= 0) continue;
                    Edge cur = best.get(o);
                    if (cur == null || e.stamp > cur.stamp) best.put(o, e);
                }
            }
            List<Integer> next = new ArrayList<>();
            for (Map.Entry<Integer, Edge> be : best.entrySet()) {
                int child = be.getKey();
                Segment seg = topo.segments.get(child);
                seg.parent = be.getValue().other(child);
                depth[child] = depth[seg.parent] + 1;
                next.add(child);
            }
            layer = next;
        }
        for (Segment s : topo.segments) s.children.clear();
        for (Segment s : topo.segments) if (s.parent >= 0) topo.segments.get(s.parent).children.add(s.index);
        for (Edge e : edges) {
            Segment sa = topo.segments.get(e.a), sb = topo.segments.get(e.b);
            if (sb.parent == e.a || sa.parent == e.b) {
                Segment child = sb.parent == e.a ? sb : sa;
                Direction up = child == sb ? e.faceA : e.faceA.getOpposite();
                topo.links.put(e.partition, new PartitionLink(e.partition, PartitionLink.Kind.FEED, child.parent, child.index, up, List.of()));
                topo.partitions.put(e.partition, child.index);
                child.feeders.add(e.partition);
            } else {
                boolean aCloser = depth[e.a] >= 0 && (depth[e.b] < 0 || depth[e.a] <= depth[e.b]);
                int near = aCloser ? e.a : e.b, far = aCloser ? e.b : e.a;
                Direction faceNear = aCloser ? e.faceA : e.faceA.getOpposite();
                topo.links.put(e.partition, new PartitionLink(e.partition, PartitionLink.Kind.CROSS, near, far, faceNear, List.of()));
                topo.partitions.put(e.partition, far);
                topo.segments.get(near).crossLinks.add(e.partition);
                topo.segments.get(far).crossLinks.add(e.partition);
            }
        }
        for (Segment s : topo.segments) {
            if (s.feeders.isEmpty()) continue;
            s.partition = s.feeders.get(0);
            s.upstreamFace = topo.links.get(s.partition).faceA;
        }
        for (PartitionLink l : topo.links.values()) {
            if (l.kind == PartitionLink.Kind.BYPASSED) topo.warnings.add(bypassWarning(l));
        }
    }

    /** Shortest route through conducting blocks from one side of the partition to the other. */
    private List<GlobalPos> bypassPath(GlobalPos partition, Direction faceA) {
        GlobalPos start = GlobalPos.of(partition.dimension(), partition.pos().relative(faceA));
        GlobalPos goal = GlobalPos.of(partition.dimension(), partition.pos().relative(faceA.getOpposite()));
        Map<GlobalPos, GlobalPos> prev = new HashMap<>();
        Deque<GlobalPos> q = new ArrayDeque<>();
        q.add(start);
        prev.put(start, start);
        while (!q.isEmpty()) {
            GlobalPos c = q.poll();
            if (c.equals(goal)) break;
            DeviceNode cn = topo.nodes.get(c);
            if (cn != null && !cn.role.conducts() && cn.role != Role.GRIDWATCH && !c.equals(start)) continue;
            for (GlobalPos nb : adjacency.getOrDefault(c, List.of())) {
                if (prev.containsKey(nb) || nb.equals(partition) || !topo.nodes.containsKey(nb)) continue;
                prev.put(nb, c);
                q.add(nb);
            }
        }
        if (!prev.containsKey(goal)) return List.of(start, goal);
        List<GlobalPos> path = new ArrayList<>();
        for (GlobalPos c = goal; ; c = prev.get(c)) {
            path.add(c);
            if (c.equals(start) || path.size() > 4096) break;
        }
        java.util.Collections.reverse(path);
        return path;
    }

    private String bypassWarning(PartitionLink l) {
        PartitionBlockEntity pbe = partitionAt(l.pos);
        String name = pbe == null || pbe.name().isEmpty() ? "@" + l.pos.pos().toShortString() : pbe.name();
        GlobalPos mid = l.bypassPath.get(l.bypassPath.size() / 2);
        DeviceNode n = topo.nodes.get(mid);
        String block = n == null ? "?" : BuiltInRegistries.BLOCK.getKey(n.block).toString();
        return "gridwatch.warning.bypassed|" + name + "|" + fmt(l.pos) + "|" + Math.max(0, l.bypassPath.size() - 2) + "|" + block + "|" + fmt(mid);
    }

    private long configStamp(GlobalPos p) {
        PartitionBlockEntity pbe = partitionAt(p);
        return pbe == null ? 0 : pbe.configStamp();
    }

    @Nullable
    private PartitionBlockEntity partitionAt(GlobalPos p) {
        ServerLevel level = server.getLevel(p.dimension());
        if (level == null || !level.isLoaded(p.pos())) return null;
        return level.getBlockEntity(p.pos()) instanceof PartitionBlockEntity pbe ? pbe : null;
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

    static String fmt(GlobalPos p) {
        return p.pos().getX() + ", " + p.pos().getY() + ", " + p.pos().getZ();
    }
}
