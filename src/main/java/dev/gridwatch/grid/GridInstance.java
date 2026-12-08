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
        final MetricHistory inflow = new MetricHistory();
        final MetricHistory outflow = new MetricHistory();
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
    private final SegmentHistory wholeHistory = new SegmentHistory();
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
        groupSharedBuffers();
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

    /** Connected cables of a shared-buffer cable network (same segment) get one group id, so their buffer counts once. */
    private void groupSharedBuffers() {
        int next = 0;
        for (DeviceNode n : topo.nodes.values()) n.bufferGroup = -1;
        for (DeviceNode start : topo.nodes.values()) {
            if (start.bufferGroup >= 0 || !sharedBuffer(start)) continue;
            int id = next++;
            java.util.ArrayDeque<DeviceNode> q = new java.util.ArrayDeque<>();
            start.bufferGroup = id;
            q.add(start);
            while (!q.isEmpty()) {
                DeviceNode c = q.poll();
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                    DeviceNode n = topo.nodes.get(GlobalPos.of(c.pos.dimension(), c.pos.pos().relative(d)));
                    if (n != null && n.bufferGroup < 0 && n.segment == c.segment && sharedBuffer(n)) {
                        n.bufferGroup = id;
                        q.add(n);
                    }
                }
            }
        }
    }

    private static boolean sharedBuffer(DeviceNode n) {
        return n.role == Role.CABLE && n.block.builtInRegistryHolder().is(dev.gridwatch.registry.ModTags.SHARED_BUFFER_CABLES);
    }

    private void sample(long now) {
        samples++;
        double lastFill = controlFill();
        boolean starved = !Double.isNaN(lastFill) && lastFill < 1;
        for (Segment s : topo.segments) {
            s.demandAvg = s.demandPeak = s.genAvg = s.planCap = 0;
            s.producers = s.consumers = s.storages = s.cables = s.others = 0;
            s.stored = s.capacity = 0;
            s.storageStored = s.storageCapacity = s.genStored = s.genCapacity = s.cableStored = s.cableCapacity = 0;
            s.production = s.consumption = s.flowIn = s.flowOut = 0;
            s.exchange.clear();
            s.genRate = 0;
            java.util.Arrays.fill(s.capSources, 0);
        }
        dev.gridwatch.energy.GeneratorCapacity caps = dev.gridwatch.energy.GeneratorCapacity.get(server);
        dev.gridwatch.energy.DemandData demandData = dev.gridwatch.energy.DemandData.get(server);
        demandData.touched(now);
        java.util.Set<Integer> countedGroups = new java.util.HashSet<>();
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
                    seg.production += Math.max(0, node.rateOut - node.rateIn);
                    updateCapacity(node, level, caps);
                    trackDemand(node, seg, demandData, now, starved, node.generation);
                    seg.genAvg += node.avg >= 0 ? node.avg : node.generation;
                    seg.planCap += node.genCapacity > 0 ? node.genCapacity : node.generation;
                    seg.capSources[node.capSource]++;
                    if (node.genCapacity > 0) seg.genRate += node.genCapacity;
                    seg.genStored += Math.max(0, node.stored);
                    seg.genCapacity += Math.max(0, node.capacity);
                }
                case CONSUMER -> {
                    seg.consumers++;
                    float use = Math.max(0, node.rateIn - node.rateOut);
                    seg.consumption += use;
                    trackDemand(node, seg, demandData, now, starved, use);
                    seg.demandAvg += node.avg >= 0 ? node.avg : use;
                    seg.demandPeak += Math.max(node.max, use);
                }
                case STORAGE -> {
                    seg.storages++;
                    seg.storageStored += Math.max(0, node.stored);
                    seg.storageCapacity += Math.max(0, node.capacity);
                }
                case CABLE -> {
                    seg.cables++;
                    if (node.bufferGroup < 0 || countedGroups.add(node.bufferGroup)) {
                        seg.cableStored += Math.max(0, node.stored);
                        seg.cableCapacity += Math.max(0, node.capacity);
                    }
                }
                default -> {
                    seg.others++;
                    float use = Math.max(0, node.rateIn - node.rateOut);
                    seg.consumption += use;
                    trackDemand(node, seg, demandData, now, starved, use);
                    seg.demandAvg += node.avg >= 0 ? node.avg : use;
                    seg.demandPeak += Math.max(node.max, use);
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
                double[] ea = a.exchange.computeIfAbsent(b.index, k -> new double[2]), eb = b.exchange.computeIfAbsent(a.index, k -> new double[2]);
                ea[0] += toA;
                ea[1] += toB;
                eb[0] += toB;
                eb[1] += toA;
            }
            partitionBase.put(l.pos, new long[]{towardB, towardA});
        }
        partitionBase.keySet().retainAll(topo.links.keySet());
        for (Segment s : topo.segments) netExchanges(s);
        for (Segment s : topo.segments) {
            s.stored = s.storageStored + s.genStored + s.cableStored;
            s.capacity = s.storageCapacity + s.genCapacity + s.cableCapacity;
        }
        if (!topo.segments.isEmpty()) aggregate(topo.root());
        for (Segment s : topo.segments) {
            SegmentHistory h = histories.computeIfAbsent(s.id(), k -> new SegmentHistory());
            h.lastSeen = now;
            h.production.add((float) s.production);
            h.consumption.add((float) s.consumption);
            h.fill.add(s.capacity > 0 ? (float) (s.stored * 100.0 / s.capacity) : -1f);
            h.flow.add((float) (s.flowIn - s.flowOut));
            h.inflow.add((float) s.flowIn);
            h.outflow.add((float) s.flowOut);
        }
        recordWhole();
        histories.values().removeIf(h -> now - h.lastSeen > 72000);
        runController(now);
    }

    /** Nets the transfers per counterpart, so energy sloshing back and forth over parallel paths is not shown as in- and outflow. */
    private static void netExchanges(Segment s) {
        s.flowIn = s.flowOut = 0;
        for (double[] e : s.exchange.values()) {
            double net = e[0] - e[1];
            e[0] = Math.max(0, net);
            e[1] = Math.max(0, -net);
            s.flowIn += e[0];
            s.flowOut += e[1];
        }
    }

    /**
     * Generation in the last second is what left the generator plus what it added to its own buffer (minus what it received), so a
     * generator emptying a full buffer faster than it generates does not inflate the measured peak.
     */
    /** Adds a sample to the device's Ø/max window, but only while its network is supplied (not off, shed or with empty storage). */
    private void trackDemand(DeviceNode node, Segment seg, dev.gridwatch.energy.DemandData data, long now, boolean starved, float value) {
        if (node.demand == null) node.demand = data.stats(node.pos, BuiltInRegistries.BLOCK.getKey(node.block).toString(), now);
        node.demand.lastSeen = now;
        boolean supplied = !starved && (seg.isRoot() || !isManaged() || seg.on && seg.fed);
        if (supplied) node.demand.add(value);
        node.avg = node.demand.average();
        node.max = node.demand.max();
    }

    private static void updateCapacity(DeviceNode node, ServerLevel level, dev.gridwatch.energy.GeneratorCapacity caps) {
        String block = BuiltInRegistries.BLOCK.getKey(node.block).toString();
        long stored = Math.max(0, node.stored);
        if (node.prevStored >= 0) {
            node.generation = Math.max(0, node.rateOut - node.rateIn + (stored - node.prevStored) / (float) SAMPLE_TICKS);
            boolean passThrough = node.rateIn > 0.5f && node.rateIn > node.rateOut * 0.02f;
            if (!passThrough) caps.notePeak(node.pos, block, node.generation);
        }
        node.prevStored = stored;
        resolveCapacity(node, level, caps, block);
    }

    /** Picks the effective capacity: entered value, else the mod's nominal value, else the measured peak. */
    public static void resolveCapacity(DeviceNode node, ServerLevel level, dev.gridwatch.energy.GeneratorCapacity caps, String block) {
        node.peak = caps.peak(node.pos, block);
        node.manual = caps.manual(node.pos, block);
        node.nominal = (float) dev.gridwatch.compat.ModCapacity.nominal(level.getBlockEntity(node.pos.pos()));
        if (node.manual >= 0) {
            node.genCapacity = node.manual;
            node.capSource = dev.gridwatch.energy.GeneratorCapacity.SRC_MANUAL;
        } else if (node.nominal >= 0) {
            node.genCapacity = node.nominal;
            node.capSource = dev.gridwatch.energy.GeneratorCapacity.SRC_MOD;
        } else if (node.peak > 0.05f) {
            node.genCapacity = node.peak;
            node.capSource = dev.gridwatch.energy.GeneratorCapacity.SRC_MEASURED;
        } else {
            node.genCapacity = -1;
            node.capSource = dev.gridwatch.energy.GeneratorCapacity.SRC_UNKNOWN;
        }
    }

    /** History of the whole grid: summed own values, storage of all segments and the energy moved between them. */
    private void recordWhole() {
        double prod = 0, cons = 0, moved = 0;
        long stored = 0, cap = 0;
        for (Segment s : topo.segments) {
            prod += s.production;
            cons += s.consumption;
            moved += s.flowIn;
            stored += s.stored;
            cap += s.capacity;
        }
        wholeHistory.production.add((float) prod);
        wholeHistory.consumption.add((float) cons);
        wholeHistory.fill.add(cap > 0 ? (float) (stored * 100.0 / cap) : -1f);
        wholeHistory.flow.add(0f);
        wholeHistory.inflow.add((float) moved);
        wholeHistory.outflow.add((float) moved);
    }

    private void aggregate(Segment s) {
        s.subProducers = s.producers;
        s.subConsumers = s.consumers;
        s.subStorages = s.storages;
        s.subStored = s.stored;
        s.subCapacity = s.capacity;
        s.subProduction = s.production;
        s.subConsumption = s.consumption;
        s.subStorageStored = s.storageStored;
        s.subStorageCapacity = s.storageCapacity;
        s.subDemandAvg = s.demandAvg;
        s.subDemandPeak = s.demandPeak;
        s.subGenAvg = s.genAvg;
        s.demandNow = s.demandNow < 0 ? s.consumption : s.demandNow * 0.8 + s.consumption * 0.2;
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
            s.subStorageStored += ch.subStorageStored;
            s.subStorageCapacity += ch.subStorageCapacity;
            s.subDemandAvg += ch.subDemandAvg;
            s.subDemandPeak += ch.subDemandPeak;
            s.subGenAvg += ch.subGenAvg;
        }
    }

    // restart plan per priority level L: what runs with levels 0..L (expected demand, Ø, peak, generation capacity)
    public final double[] planDemand = new double[LoadShedder.LEVELS], planAvg = new double[LoadShedder.LEVELS],
            planPeak = new double[LoadShedder.LEVELS], planCap = new double[LoadShedder.LEVELS];

    /**
     * For every level L, sums the networks that would run if levels 0..L are on: the main grid, forced-on subnets, and subnets that
     * want to run with priority <= L whose whole parent chain runs too. Running networks count with max(Ø, current), others with Ø.
     */
    void computePlan() {
        java.util.Arrays.fill(planDemand, 0);
        java.util.Arrays.fill(planAvg, 0);
        java.util.Arrays.fill(planPeak, 0);
        java.util.Arrays.fill(planCap, 0);
        if (topo.segments.isEmpty()) return;
        for (int level = 0; level < LoadShedder.LEVELS; level++) {
            for (Segment s : topo.segments) {
                if (!runsAt(s, level)) continue;
                boolean runningNow = s.isRoot() || s.on && s.fed;
                double now = Math.max(0, s.demandNow);
                planDemand[level] += runningNow ? Math.max(s.demandAvg, now) : s.demandAvg;
                planAvg[level] += s.demandAvg;
                planPeak[level] += s.demandPeak;
                planCap[level] += s.planCap;
            }
        }
    }

    private boolean runsAt(Segment s, int level) {
        for (Segment c = s; c != null; c = c.parent >= 0 ? topo.segments.get(c.parent) : null) {
            if (c.isRoot()) return true;
            if (!c.wantOn) return false;
            if (c.forced) continue;
            PartitionBlockEntity lead = c.partition == null ? null : partition(c.partition);
            if (lead != null && lead.priority() > level) return false;
        }
        return true;
    }

    private void runController(long now) {
        ControllerBlockEntity cbe = controller();
        if (cbe == null) {
            shedFrom = LoadShedder.NONE_SHED;
            controllerEnabled = false;
        } else {
            Segment root = topo.root();
            double fill = controlFill();
            balanceMode = Double.isNaN(fill);
            controllerEnabled = cbe.isSheddingEnabled();
            computePlan();
            shedFrom = cbe.updateShedding(fill, root.subProduction, root.subConsumption, planDemand, planCap, now / 20);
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
        double fill = controlFill();
        int realMinute = LocalTime.now().getHour() * 60 + LocalTime.now().getMinute();
        int controllerRedstone = cbe == null || cbe.getLevel() == null ? 0 : cbe.getLevel().getBestNeighborSignal(cbe.getBlockPos());
        for (Segment s : topo.segments) {
            s.budget.max = 0;
            if (s.isRoot() || s.partition == null) {
                s.wantOn = true;
                s.forced = false;
                s.on = true;
                s.state = s.isRoot() ? SegmentStat.ROOT : SegmentStat.ON;
                continue;
            }
            PartitionBlockEntity lead = partition(s.partition);
            if (lead == null) {
                s.wantOn = true;
                s.forced = false;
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
            s.wantOn = lead.manualOn() && rsOk && ruleOk;
            s.forced = cbe != null && lead.override() != 0;
            if (s.forced) s.wantOn = lead.override() == 1;
            s.on = lead.manualOn() && rsOk && ruleOk && !shed;
            s.state = !lead.manualOn() ? SegmentStat.MANUAL_OFF : !rsOk ? SegmentStat.REDSTONE_OFF : !ruleOk ? SegmentStat.RULE_OFF
                    : shed ? SegmentStat.SHED : SegmentStat.ON;
            if (cbe != null && lead.override() != 0) {
                s.on = lead.override() == 1;
                s.state = s.on ? SegmentStat.FORCED_ON : SegmentStat.FORCED_OFF;
            }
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

    public int segmentColor(Segment s) {
        if (s.isRoot()) return 0xFFE8892B;
        PartitionBlockEntity pbe = s.partition == null ? null : partition(s.partition);
        return pbe == null ? 0xFFB0B8C4 : pbe.color();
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

    /** Fill of the storage blocks of the whole grid; cable and generator buffers swing too fast for switching decisions. */
    public double controlFill() {
        if (topo.segments.isEmpty()) return Double.NaN;
        Segment r = topo.root();
        return r.subStorageCapacity <= 0 ? Double.NaN : r.subStorageStored * 100.0 / r.subStorageCapacity;
    }

    @Nullable
    public PartitionBlockEntity partition(GlobalPos p) {
        ServerLevel level = server.getLevel(p.dimension());
        if (level == null || !level.isLoaded(p.pos())) return null;
        return level.getBlockEntity(p.pos()) instanceof PartitionBlockEntity pbe ? pbe : null;
    }

    public GridSnapshot snapshot(long focusId, int rangeId, boolean withDevices) {
        return snapshot(focusId, rangeId, withDevices, 0);
    }

    /** Current rate in the device's main direction: generation for producers, charge/discharge for storage, else consumption. */
    public static float nowRate(DeviceNode n) {
        return switch (n.role) {
            case PRODUCER -> Math.max(0, n.rateOut - n.rateIn);
            case STORAGE -> Math.abs(n.rateIn - n.rateOut);
            default -> Math.max(0, n.rateIn - n.rateOut);
        };
    }

    static Comparator<DeviceNode> deviceOrder(int sort) {
        dev.gridwatch.data.DeviceSort key = dev.gridwatch.data.DeviceSort.byId(sort & 0x7F);
        boolean desc = (sort & 0x80) != 0;
        Comparator<DeviceNode> c = switch (key) {
            case NAME -> Comparator.comparing((DeviceNode n) -> BuiltInRegistries.BLOCK.getKey(n.block).getPath());
            case ROLE -> Comparator.comparingInt((DeviceNode n) -> n.role.ordinal());
            case NOW -> Comparator.comparingDouble(GridInstance::nowRate);
            case AVG -> Comparator.comparingDouble((DeviceNode n) -> n.avg);
            case MAX -> Comparator.comparingDouble((DeviceNode n) -> n.max);
            case STORED -> Comparator.comparingLong((DeviceNode n) -> n.stored);
            case CAPACITY -> Comparator.comparingDouble((DeviceNode n) -> n.genCapacity);
            case ACTIVITY -> Comparator.comparingDouble((DeviceNode n) -> n.rateIn + n.rateOut);
        };
        if (desc) c = c.reversed();
        return c.thenComparingDouble((DeviceNode n) -> -(n.rateIn + n.rateOut)).thenComparingLong(n -> n.pos.pos().asLong());
    }

    private static boolean hasDemand(DeviceNode n) {
        return n.role != Role.STORAGE && n.role != Role.CABLE && n.role != Role.GRIDWATCH;
    }

    public GridSnapshot snapshot(long focusId, int rangeId, boolean withDevices, int sort) {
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
            snap.shedMode = ctrl.mode();
            snap.capThresholds = ctrl.capThresholds().clone();
            snap.storageFrom = ctrl.storageFrom();
            snap.capacityFrom = ctrl.capacityFrom();
            for (int i = 0; i < 5; i++) {
                snap.planDemand[i] = (float) planDemand[i];
                snap.planAvg[i] = (float) planAvg[i];
                snap.planPeak[i] = (float) planPeak[i];
                snap.planCap[i] = (float) planCap[i];
            }
        }
        snap.truncated = topo.truncated;
        snap.controlFill = (float) controlFill();
        snap.warnings.addAll(topo.warnings);
        for (Segment s : topo.ordered()) snap.segments.add(stat(s));
        boolean all = focusId == SegmentStat.ALL_ID && !topo.segments.isEmpty();
        Segment focus = all ? topo.root() : topo.byId(focusId);
        if (focus == null && !topo.segments.isEmpty()) focus = topo.root();
        HistoryRange range = HistoryRange.byId(rangeId);
        snap.range = range.ordinal();
        if (focus != null) {
            snap.focusId = all ? SegmentStat.ALL_ID : focus.id();
            SegmentHistory h = all ? wholeHistory : histories.get(focus.id());
            if (h != null) {
                snap.production = h.production.get(range);
                snap.consumption = h.consumption.get(range);
                snap.fill = h.fill.get(range);
                snap.flow = h.flow.get(range);
                snap.inflow = h.inflow.get(range);
                snap.outflow = h.outflow.get(range);
            }
            if (withDevices) {
                List<DeviceNode> list = new ArrayList<>();
                for (DeviceNode n : all ? topo.nodes.values() : focus.devices) if (n.role != Role.CABLE && n.role != Role.GRIDWATCH) list.add(n);
                list.sort(deviceOrder(sort));
                for (int i = 0; i < Math.min(256, list.size()); i++) {
                    DeviceNode n = list.get(i);
                    snap.devices.add(new DeviceStat(BuiltInRegistries.BLOCK.getKey(n.block).toString(), n.pos.pos(),
                            (byte) n.role.ordinal(), n.rateIn, n.rateOut, n.stored, n.capacity, n.role == Role.PRODUCER ? n.genCapacity : -1, n.capSource,
                            hasDemand(n) ? n.avg : -1, hasDemand(n) ? n.max : -1));
                }
            }
        }
        return snap;
    }

    /** Adds the n biggest consumers of the focused subtree (small payload for wall displays). */
    public void addTopConsumers(GridSnapshot snap, int n) {
        Segment focus = snap.focusId == SegmentStat.ALL_ID && !topo.segments.isEmpty() ? topo.root() : topo.byId(snap.focusId);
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
        st.storageStored = s.storageStored;
        st.genRate = (float) s.genRate;
        st.demandAvg = (float) s.demandAvg;
        st.demandPeak = (float) s.demandPeak;
        st.genAvg = (float) s.genAvg;
        st.subDemandAvg = (float) s.subDemandAvg;
        st.subDemandPeak = (float) s.subDemandPeak;
        System.arraycopy(s.capSources, 0, st.capSources, 0, 4);
        st.storageCapacity = s.storageCapacity;
        st.genStored = s.genStored;
        st.genCapacity = s.genCapacity;
        st.cableStored = s.cableStored;
        st.cableCapacity = s.cableCapacity;
        for (Map.Entry<Integer, double[]> e : s.exchange.entrySet()) {
            if (e.getKey() < 0 || e.getKey() >= topo.segments.size()) continue;
            st.exchanges.add(new SegmentStat.Exchange(topo.segments.get(e.getKey()).id(), (float) e.getValue()[0], (float) e.getValue()[1]));
        }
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
                st.override = pbe.override();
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
