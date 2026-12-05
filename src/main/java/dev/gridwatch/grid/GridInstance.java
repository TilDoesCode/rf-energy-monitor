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

    public boolean contains(GlobalPos pos) {
        return pos.equals(anchor) || topo.contains(pos);
    }

    void tick(long now) {
        if (forceRescan || now - lastScan >= Config.rescanTicks()) {
            rescan(now);
        }
        if ((now + created) % SAMPLE_TICKS == 0) sample(now);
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
        for (Segment s : topo.segments) {
            if (s.partition == null) continue;
            PartitionBlockEntity pbe = partition(s.partition);
            if (pbe != null) pbe.setUpstreamFace(s.upstreamFace);
        }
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
        for (Segment s : topo.segments) {
            if (s.partition == null) continue;
            PartitionBlockEntity pbe = partition(s.partition);
            if (pbe == null || s.upstreamFace == null) continue;
            long down = pbe.passedFrom(s.upstreamFace), up = pbe.passedFrom(s.upstreamFace.getOpposite());
            long[] base = partitionBase.get(s.partition);
            if (base != null && down >= base[0] && up >= base[1]) {
                s.flowIn = (down - base[0]) / (double) SAMPLE_TICKS;
                s.flowOut = (up - base[1]) / (double) SAMPLE_TICKS;
            }
            partitionBase.put(s.partition, new long[]{down, up});
        }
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
            return;
        }
        Segment root = topo.root();
        double fill = root.subFill();
        balanceMode = Double.isNaN(fill);
        controllerEnabled = cbe.isSheddingEnabled();
        shedFrom = cbe.updateShedding(fill, root.subProduction, root.subConsumption);
        cbe.markControlling(now);
        int realMinute = LocalTime.now().getHour() * 60 + LocalTime.now().getMinute();
        int controllerRedstone = cbe.getLevel() == null ? 0 : cbe.getLevel().getBestNeighborSignal(cbe.getBlockPos());
        for (Segment s : topo.segments) {
            if (s.partition == null) continue;
            PartitionBlockEntity pbe = partition(s.partition);
            if (pbe == null) continue;
            long dayTime = pbe.getLevel() == null ? 0 : pbe.getLevel().getDayTime();
            boolean ruleOk = pbe.rule().evaluate(controllerRedstone, dayTime, realMinute, fill);
            boolean shed = pbe.priority() >= shedFrom;
            pbe.applyController(ruleOk, shed, now);
        }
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
        if (s.partition != null) {
            st.partitionPos = s.partition.pos();
            PartitionBlockEntity pbe = partition(s.partition);
            if (pbe != null) {
                st.name = pbe.name();
                st.priority = pbe.priority();
                st.color = pbe.color();
                st.state = pbe.stateCode();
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
