package dev.gridwatch.grid;

import dev.gridwatch.Config;
import dev.gridwatch.block.entity.ControllerBlockEntity;
import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.data.DeviceStat;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.energy.FlowTracker;
import dev.gridwatch.logic.HistoryRange;
import dev.gridwatch.logic.LoadShedder;
import dev.gridwatch.logic.MetricHistory;
import dev.gridwatch.logic.Role;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One live grid: topology, per-second sampling, history and controller logic. */
public final class GridInstance {
    public static final int SAMPLE_TICKS = 20;

    private static final class SegmentHistory {
        final MetricHistory production = new MetricHistory();
        final MetricHistory consumption = new MetricHistory();
        final MetricHistory fill = new MetricHistory();
        final MetricHistory flow = new MetricHistory();
        long lastSeen;
    }

    private final MinecraftServer server;
    public final GlobalPos anchor;
    public final long created;
    private GridTopology topo = new GridTopology();
    private long lastScan = Long.MIN_VALUE;
    private long lastTouched;
    private boolean alive = true;
    private final Map<Long, SegmentHistory> histories = new HashMap<>();
    private final Map<GlobalPos, long[]> partitionBase = new HashMap<>();
    private int shedFrom = LoadShedder.NONE_SHED;
    private boolean balanceMode;
    private boolean controllerEnabled;
    private boolean forceRescan;
    private boolean controlDirty;
    public int samples, scans;

    GridInstance(MinecraftServer server, GlobalPos anchor, long now) {
        this.server = server;
        this.anchor = anchor;
        this.created = now;
        this.lastTouched = now;
    }

    public GridTopology topology() {
        return topo;
    }

    public boolean isAlive() {
        return alive;
    }

    void kill() {
        alive = false;
    }

    public void touch() {
        lastTouched = GridManager.now();
    }

    long lastTouched() {
        return lastTouched;
    }

    public void requestRescan() {
        forceRescan = true;
    }

    void markControlDirty() {
        controlDirty = true;
    }

    /** Monitors and controllers give the grid a defined main network; without them every partition works on its own. */
    public boolean isManaged() {
        return !topo.controllers.isEmpty() || !topo.monitors.isEmpty();
    }

    public boolean contains(GlobalPos pos) {
        return pos.equals(anchor) || topo.contains(pos);
    }

    void tick(long now) {
        if (forceRescan || now - lastScan >= Config.rescanTicks()) {
            rescan(now);
        }
        if ((now + created) % SAMPLE_TICKS == 0) sample(now);
        else if (controlDirty) runControl(now);
    }

    void rescan(long now) {
        forceRescan = false;
        lastScan = now;
        scans++;
        GridTopology old = topo;
        topo = GridScanner.scan(server, anchor, Config.maxScanBlocks(), old.nodes);
        for (Segment s : topo.segments) {
            Segment prev = old.byId(s.id());
            if (prev != null) s.copyMetrics(prev);
        }
        if (isManaged()) {
            for (PartitionLink l : topo.links.values()) {
                PartitionBlockEntity pbe = partition(l.pos);
                if (pbe != null && (l.kind == PartitionLink.Kind.FEED || l.kind == PartitionLink.Kind.CROSS)) pbe.setUpstreamFace(l.faceA);
            }
            for (Segment s : topo.segments) syncGroup(s, null);
        } else {
            for (PartitionLink l : old.links.values()) {
                PartitionBlockEntity pbe = partition(l.pos);
                if (pbe != null) pbe.releaseGrid();
            }
        }
        runControl(now);
    }

    /** Makes all parallel feeds of a subnet share one configuration: the given one, else the most recently edited. */
    private void syncGroup(Segment s, @Nullable GlobalPos preferred) {
        if (s.feeders.size() < 2) return;
        PartitionBlockEntity lead = preferred != null ? partition(preferred) : null;
        if (lead == null) {
            for (GlobalPos p : s.feeders) {
                PartitionBlockEntity pbe = partition(p);
                if (pbe != null && (lead == null || pbe.configStamp() > lead.configStamp())) lead = pbe;
            }
        }
        if (lead == null) return;
        for (GlobalPos p : s.feeders) {
            PartitionBlockEntity pbe = partition(p);
            if (pbe != null && pbe != lead && !pbe.sameConfig(lead)) pbe.copyConfigFrom(lead);
        }
    }

    void syncGroupFrom(GlobalPos pos) {
        PartitionLink l = topo.links.get(pos);
        if (isManaged() && l != null && l.kind == PartitionLink.Kind.FEED) syncGroup(topo.segments.get(l.segB), pos);
        controlDirty = true;
    }

    private void sample(long now) {
        samples++;
        for (Segment s : topo.segments) {
            s.producers = s.consumers = s.storages = s.cables = s.others = 0;
            s.stored = s.capacity = 0;
            s.production = s.consumption = s.flowIn = s.flowOut = 0;
        }
        for (DeviceNode node : topo.nodes.values()) {
            if (node.role == Role.GRIDWATCH) continue;
            Segment seg = topo.segments.get(node.segment);
            ServerLevel level = server.getLevel(node.pos.dimension());
            if (level == null || !level.isLoaded(node.pos.pos())) continue;
            FlowTracker.Counter c = FlowTracker.get(node.pos.dimension(), node.pos.pos());
            long in = c == null ? 0 : c.in, out = c == null ? 0 : c.out;
            long dIn = 0, dOut = 0;
            if (node.baseIn >= 0 && in >= node.baseIn && out >= node.baseOut) {
                dIn = in - node.baseIn;
                dOut = out - node.baseOut;
            }
            node.baseIn = in;
            node.baseOut = out;
            node.totalIn += dIn;
            node.totalOut += dOut;
            node.rateIn = dIn / (float) SAMPLE_TICKS;
            node.rateOut = dOut / (float) SAMPLE_TICKS;
            IEnergyStorage cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, node.pos.pos(), node.side);
            if (cap != null) {
                node.stored = cap.getEnergyStored();
                node.capacity = cap.getMaxEnergyStored();
            }
            switch (node.role) {
                case PRODUCER -> {
                    seg.producers++;
                    seg.production += node.rateOut;
                }
                case CONSUMER -> {
                    seg.consumers++;
                    seg.consumption += node.rateIn;
                }
                case STORAGE -> {
                    seg.storages++;
                    seg.stored += Math.max(0, node.stored);
                    seg.capacity += Math.max(0, node.capacity);
                }
                case CABLE -> seg.cables++;
                default -> {
                    seg.others++;
                    seg.consumption += Math.max(0, node.rateIn - node.rateOut);
                }
            }
        }
        for (PartitionLink l : topo.links.values()) {
            if (l.faceA == null || l.segA == l.segB) continue;
            PartitionBlockEntity pbe = partition(l.pos);
            if (pbe == null) continue;
            long towardB = pbe.passedFrom(l.faceA), towardA = pbe.passedFrom(l.faceA.getOpposite());
            long[] base = partitionBase.get(l.pos);
            if (base != null && towardB >= base[0] && towardA >= base[1]) {
                double toB = (towardB - base[0]) / (double) SAMPLE_TICKS, toA = (towardA - base[1]) / (double) SAMPLE_TICKS;
                Segment a = topo.segments.get(l.segA), b = topo.segments.get(l.segB);
                b.flowIn += toB;
                a.flowOut += toB;
                a.flowIn += toA;
                b.flowOut += toA;
            }
            partitionBase.put(l.pos, new long[]{towardB, towardA});
        }
        partitionBase.keySet().retainAll(topo.links.keySet());
        if (!topo.segments.isEmpty()) aggregate(topo.root());
        for (Segment s : topo.segments) {
            SegmentHistory h = histories.computeIfAbsent(s.id(), k -> new SegmentHistory());
            h.lastSeen = now;
            h.production.add((float) s.subProduction);
            h.consumption.add((float) s.subConsumption);
            double fill = s.subFill();
            h.fill.add(Double.isNaN(fill) ? -1f : (float) fill);
            h.flow.add((float) (s.flowIn - s.flowOut));
        }
        histories.values().removeIf(h -> now - h.lastSeen > 72000);
        runController(now);
    }

    private void aggregate(Segment s) {
        s.subProducers = s.producers;
        s.subConsumers = s.consumers;
        s.subStorages = s.storages;
        s.subStored = s.stored;
        s.subCapacity = s.capacity;
        s.subProduction = s.production;
        s.subConsumption = s.consumption;
        for (int c : s.children) {
            Segment ch = topo.segments.get(c);
            aggregate(ch);
            s.subProducers += ch.subProducers;
            s.subConsumers += ch.subConsumers;
            s.subStorages += ch.subStorages;
            s.subStored += ch.subStored;
            s.subCapacity += ch.subCapacity;
            s.subProduction += ch.subProduction;
            s.subConsumption += ch.subConsumption;
        }
    }

    private void runController(long now) {
        ControllerBlockEntity cbe = controller();
        if (cbe == null) {
            shedFrom = LoadShedder.NONE_SHED;
            controllerEnabled = false;
        } else {
            Segment root = topo.root();
            double fill = root.subFill();
            balanceMode = Double.isNaN(fill);
            controllerEnabled = cbe.isSheddingEnabled();
            shedFrom = cbe.updateShedding(fill, root.subProduction, root.subConsumption);
            cbe.markControlling(now);
        }
        runControl(now);
    }

    /**
     * Decides every subnet's on/off state from its (shared) settings, then opens a partition only if the segments on
     * both of its sides are on, so a switched-off subnet is cut on every side, including cross links and back-feeding.
     */
    private void runControl(long now) {
        controlDirty = false;
        if (!isManaged() || topo.segments.isEmpty()) return;
        ControllerBlockEntity cbe = controller();
        double fill = topo.root().subFill();
        int realMinute = LocalTime.now().getHour() * 60 + LocalTime.now().getMinute();
        int controllerRedstone = cbe == null || cbe.getLevel() == null ? 0 : cbe.getLevel().getBestNeighborSignal(cbe.getBlockPos());
        for (Segment s : topo.segments) {
            s.budget.max = 0;
            if (s.isRoot() || s.partition == null) {
                s.on = true;
                s.state = s.isRoot() ? SegmentStat.ROOT : SegmentStat.ON;
                continue;
            }
            PartitionBlockEntity lead = partition(s.partition);
            if (lead == null) {
                s.on = true;
                s.state = SegmentStat.ON;
                continue;
            }
            int signal = 0;
            for (GlobalPos p : s.feeders) {
                PartitionBlockEntity f = partition(p);
                if (f != null) signal = Math.max(signal, f.redstone());
            }
            boolean rsOk = lead.redstoneAllows(signal);
            long dayTime = lead.getLevel() == null ? 0 : lead.getLevel().getDayTime();
            boolean ruleOk = cbe == null || lead.rule().evaluate(controllerRedstone, dayTime, realMinute, fill);
            boolean shed = cbe != null && lead.priority() >= shedFrom;
            s.on = lead.manualOn() && rsOk && ruleOk && !shed;
            s.state = !lead.manualOn() ? SegmentStat.MANUAL_OFF : !rsOk ? SegmentStat.REDSTONE_OFF : !ruleOk ? SegmentStat.RULE_OFF
                    : shed ? SegmentStat.SHED : SegmentStat.ON;
            if (cbe != null) s.budget.max = lead.maxRate();
        }
        Map<GlobalPos, Boolean> pass = new HashMap<>();
        for (PartitionLink l : topo.links.values()) {
            Segment a = topo.segments.get(l.segA), b = topo.segments.get(l.segB);
            boolean open = switch (l.kind) {
                case FEED -> a.on && b.on;
                case CROSS -> {
                    PartitionBlockEntity pbe = partition(l.pos);
                    yield a.on && b.on && pbe != null && pbe.locallyOn();
                }
                default -> {
                    PartitionBlockEntity pbe = partition(l.pos);
                    yield pbe != null && pbe.locallyOn();
                }
            };
            pass.put(l.pos, open);
        }
        markFed(pass);
        for (Segment s : topo.segments) {
            if (s.on && !s.isRoot() && s.budget.recentlyHit(now)) s.state = SegmentStat.LIMITED;
            if (s.on && !s.fed) s.state = SegmentStat.UNFED;
        }
        for (PartitionLink l : topo.links.values()) {
            PartitionBlockEntity pbe = partition(l.pos);
            if (pbe == null) continue;
            Segment a = topo.segments.get(l.segA), b = topo.segments.get(l.segB);
            boolean open = pass.get(l.pos);
            byte state;
            int size = 1, index = 0;
            switch (l.kind) {
                case FEED -> {
                    state = !b.on ? b.state : !a.on ? SegmentStat.PEER_OFF : b.state == SegmentStat.UNFED ? SegmentStat.ON : b.state;
                    size = b.feeders.size();
                    index = b.feeders.indexOf(l.pos);
                }
                case CROSS -> state = !pbe.manualOn() ? SegmentStat.MANUAL_OFF : !pbe.redstoneAllows() ? SegmentStat.REDSTONE_OFF
                        : !open ? SegmentStat.PEER_OFF : SegmentStat.ON;
                case BYPASSED -> state = SegmentStat.BYPASSED;
                default -> state = pbe.locallyOn() ? SegmentStat.ON : SegmentStat.MANUAL_OFF;
            }
            Budget ba = a.isRoot() || l.kind == PartitionLink.Kind.BYPASSED ? null : a.budget;
            Budget bb = l.kind == PartitionLink.Kind.BYPASSED ? null : b.budget;
            pbe.applyGrid(l, open, state, ba, bb, size, index, segmentName(a), segmentName(b), now);
        }
    }

    /** Marks segments that can draw energy from the main network over currently open partitions. */
    private void markFed(Map<GlobalPos, Boolean> pass) {
        for (Segment s : topo.segments) s.fed = false;
        java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
        topo.root().fed = true;
        q.add(topo.root);
        while (!q.isEmpty()) {
            int r = q.poll();
            for (PartitionLink l : topo.links.values()) {
                if (l.segA == l.segB || !pass.getOrDefault(l.pos, false) || (l.segA != r && l.segB != r)) continue;
                Segment o = topo.segments.get(l.segA == r ? l.segB : l.segA);
                if (!o.fed) {
                    o.fed = true;
                    q.add(o.index);
                }
            }
        }
    }

    public String segmentName(Segment s) {
        if (s.isRoot()) {
            ControllerBlockEntity c = controller();
            return c != null ? c.gridName() : "";
        }
        PartitionBlockEntity pbe = s.partition == null ? null : partition(s.partition);
        return pbe == null ? "" : pbe.name().isEmpty() ? "@" + s.partition.pos().toShortString() : pbe.name();
    }

    @Nullable
    public ControllerBlockEntity controller() {
        for (GlobalPos p : topo.controllers) {
            ServerLevel level = server.getLevel(p.dimension());
            if (level != null && level.isLoaded(p.pos()) && level.getBlockEntity(p.pos()) instanceof ControllerBlockEntity c) return c;
        }
        return null;
    }

    @Nullable
    public PartitionBlockEntity partition(GlobalPos p) {
        ServerLevel level = server.getLevel(p.dimension());
        if (level == null || !level.isLoaded(p.pos())) return null;
        return level.getBlockEntity(p.pos()) instanceof PartitionBlockEntity pbe ? pbe : null;
    }

    public GridSnapshot snapshot(long focusId, int rangeId, boolean withDevices) {
        GridSnapshot snap = new GridSnapshot();
        snap.gameTime = GridManager.now();
        snap.hasController = !topo.controllers.isEmpty();
        snap.shedFrom = shedFrom;
        snap.balanceMode = balanceMode;
        snap.totalNodes = topo.nodes.size();
        ControllerBlockEntity ctrl = controller();
        if (ctrl != null) {
            snap.thresholds = ctrl.thresholds().clone();
            snap.hysteresis = ctrl.hysteresis();
            snap.gridName = ctrl.gridName();
            snap.controllerEnabled = ctrl.isSheddingEnabled();
        }
        snap.truncated = topo.truncated;
        snap.warnings.addAll(topo.warnings);
        for (Segment s : topo.ordered()) snap.segments.add(stat(s));
        Segment focus = topo.byId(focusId);
        if (focus == null && !topo.segments.isEmpty()) focus = topo.root();
        HistoryRange range = HistoryRange.byId(rangeId);
        snap.range = range.ordinal();
        if (focus != null) {
            snap.focusId = focus.id();
            SegmentHistory h = histories.get(focus.id());
            if (h != null) {
                snap.production = h.production.get(range);
                snap.consumption = h.consumption.get(range);
                snap.fill = h.fill.get(range);
                snap.flow = h.flow.get(range);
            }
            if (withDevices) {
                List<DeviceNode> list = new ArrayList<>();
                for (DeviceNode n : focus.devices) if (n.role != Role.CABLE && n.role != Role.GRIDWATCH) list.add(n);
                list.sort(Comparator.comparingDouble((DeviceNode n) -> -(n.rateIn + n.rateOut)).thenComparingInt(n -> -n.capacity));
                for (int i = 0; i < Math.min(256, list.size()); i++) {
                    DeviceNode n = list.get(i);
                    snap.devices.add(new DeviceStat(BuiltInRegistries.BLOCK.getKey(n.block).toString(), n.pos.pos(),
                            (byte) n.role.ordinal(), n.rateIn, n.rateOut, n.stored, n.capacity));
                }
            }
        }
        return snap;
    }

    /** Adds the n biggest consumers of the focused subtree (small payload for wall displays). */
    public void addTopConsumers(GridSnapshot snap, int n) {
        Segment focus = topo.byId(snap.focusId);
        if (focus == null) return;
        int fi = topo.segments.indexOf(focus);
        List<DeviceNode> list = new ArrayList<>();
        for (DeviceNode node : topo.nodes.values()) {
            if (node.rateIn <= 0 || node.role == Role.CABLE || node.role == Role.GRIDWATCH || node.role == Role.STORAGE) continue;
            int s = node.segment;
            while (s >= 0 && s != fi) s = topo.segments.get(s).parent;
            if (s == fi) list.add(node);
        }
        list.sort(Comparator.comparingDouble((DeviceNode d) -> -d.rateIn));
        for (int i = 0; i < Math.min(n, list.size()); i++) {
            DeviceNode d = list.get(i);
            snap.devices.add(new DeviceStat(BuiltInRegistries.BLOCK.getKey(d.block).toString(), d.pos.pos(), (byte) d.role.ordinal(), d.rateIn, d.rateOut, d.stored, d.capacity));
        }
    }

    private SegmentStat stat(Segment s) {
        SegmentStat st = new SegmentStat();
        st.id = s.id();
        st.parentId = s.parent >= 0 ? topo.segments.get(s.parent).id() : -1;
        st.depth = s.depth;
        st.producers = s.producers;
        st.consumers = s.consumers;
        st.storages = s.storages;
        st.cables = s.cables;
        st.others = s.others;
        st.stored = s.stored;
        st.capacity = s.capacity;
        st.production = (float) s.production;
        st.consumption = (float) s.consumption;
        st.flowIn = (float) s.flowIn;
        st.flowOut = (float) s.flowOut;
        st.subProducers = s.subProducers;
        st.subConsumers = s.subConsumers;
        st.subStorages = s.subStorages;
        st.subStored = s.subStored;
        st.subCapacity = s.subCapacity;
        st.subProduction = (float) s.subProduction;
        st.subConsumption = (float) s.subConsumption;
        st.feeders = s.feeders.size();
        st.bypassed = s.bypassed.size();
        st.fed = s.fed;
        for (GlobalPos p : s.crossLinks) {
            PartitionLink l = topo.links.get(p);
            if (l == null) continue;
            int other = l.segA == s.index ? l.segB : l.segA;
            st.crossIds.add(topo.segments.get(other).id());
            st.crossOpen.add(partition(p) != null && partition(p).isPassing());
        }
        if (s.partition != null) {
            st.partitionPos = s.partition.pos();
            PartitionBlockEntity pbe = partition(s.partition);
            if (pbe != null) {
                st.name = pbe.name();
                st.priority = pbe.priority();
                st.color = pbe.color();
                st.state = isManaged() ? s.state : pbe.stateCode();
                st.ruleMode = pbe.rule().mode().ordinal();
                st.ruleA = pbe.rule().a();
                st.ruleB = pbe.rule().b();
                st.ruleInvert = pbe.rule().invert();
                st.redstone = pbe.redstone();
                st.redstoneMode = pbe.redstoneMode();
                st.maxRate = pbe.maxRate();
            } else {
                st.state = SegmentStat.ON;
            }
        } else {
            ControllerBlockEntity c = controller();
            st.name = c != null ? c.gridName() : "";
            st.color = 0xFFE8892B;
        }
        return st;
    }

    public float rateIn(GlobalPos pos) {
        DeviceNode n = topo.nodes.get(pos);
        return n == null ? 0 : n.rateIn;
    }
}
