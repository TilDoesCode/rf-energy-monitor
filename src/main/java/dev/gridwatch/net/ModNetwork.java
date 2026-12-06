package dev.gridwatch.net;

import dev.gridwatch.block.entity.ControllerBlockEntity;
import dev.gridwatch.block.entity.DisplayBlockEntity;
import dev.gridwatch.block.entity.MonitorBlockEntity;
import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.client.ClientHooks;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.energy.FlowTracker;
import dev.gridwatch.grid.DeviceNode;
import dev.gridwatch.grid.GridInstance;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.grid.Segment;
import dev.gridwatch.grid.WirelessLinks;
import dev.gridwatch.logic.Role;
import dev.gridwatch.logic.ScheduleRule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.jetbrains.annotations.Nullable;

public final class ModNetwork {
    private static final double MAX_DIST_SQ = 64 * 64;

    private ModNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("2");
        r.playToServer(Payloads.Subscribe.TYPE, Payloads.Subscribe.CODEC, ModNetwork::onSubscribe);
        r.playToServer(Payloads.XrayRequest.TYPE, Payloads.XrayRequest.CODEC, ModNetwork::onXray);
        r.playToClient(Payloads.XrayResult.TYPE, Payloads.XrayResult.CODEC, (p, ctx) -> ClientHooks.onXray(p));
        r.playToServer(Payloads.PartitionConfig.TYPE, Payloads.PartitionConfig.CODEC, ModNetwork::onPartitionConfig);
        r.playToServer(Payloads.PartitionRule.TYPE, Payloads.PartitionRule.CODEC, ModNetwork::onPartitionRule);
        r.playToServer(Payloads.SegmentOverride.TYPE, Payloads.SegmentOverride.CODEC, ModNetwork::onSegmentOverride);
        r.playToServer(Payloads.ControllerConfig.TYPE, Payloads.ControllerConfig.CODEC, ModNetwork::onControllerConfig);
        r.playToServer(Payloads.DisplayConfig.TYPE, Payloads.DisplayConfig.CODEC, ModNetwork::onDisplayConfig);
        r.playToServer(Payloads.AnalyzerQuery.TYPE, Payloads.AnalyzerQuery.CODEC, ModNetwork::onAnalyzerQuery);
        r.playToClient(Payloads.Snapshot.TYPE, Payloads.Snapshot.CODEC, (p, ctx) -> ClientHooks.onSnapshot(p));
        r.playToClient(Payloads.AnalyzerInfo.TYPE, Payloads.AnalyzerInfo.CODEC, (p, ctx) -> ClientHooks.onAnalyzerInfo(p));
    }

    @Nullable
    private static final java.util.Map<java.util.UUID, Long> LAST_XRAY = new java.util.HashMap<>();
    private static final int XRAY_MAX = 3000;

    private static void onXray(Payloads.XrayRequest p, IPayloadContext ctx) {
        if (!p.on() || !(ctx.player() instanceof ServerPlayer sp)) return;
        boolean holding = sp.getMainHandItem().getItem() instanceof dev.gridwatch.item.GridAnalyzerItem
                || sp.getOffhandItem().getItem() instanceof dev.gridwatch.item.GridAnalyzerItem;
        if (!holding) return;
        long now = sp.serverLevel().getGameTime();
        Long last = LAST_XRAY.get(sp.getUUID());
        if (last != null && now - last < 8 && now >= last) return;
        LAST_XRAY.put(sp.getUUID(), now);
        int radius = dev.gridwatch.Config.xrayRadius();
        BlockPos center = sp.blockPosition();
        var result = dev.gridwatch.grid.XrayScanner.scan(sp.serverLevel(), center, radius, XRAY_MAX);
        ctx.reply(new Payloads.XrayResult(center, radius, result.nets(), result.entries()));
    }

    private static ServerLevel near(IPayloadContext ctx, BlockPos pos) {
        if (!(ctx.player() instanceof ServerPlayer sp)) return null;
        ServerLevel level = sp.serverLevel();
        if (level.isLoaded(pos) && sp.distanceToSqr(pos.getCenter()) <= MAX_DIST_SQ) return level;
        return null;
    }

    /** Near the block, or holding a Grid Analyzer paired with it (remote, any dimension). */
    @Nullable
    private static ServerLevel nearOrLinked(IPayloadContext ctx, BlockPos pos) {
        ServerLevel near = near(ctx, pos);
        if (near != null || !(ctx.player() instanceof ServerPlayer sp)) return near;
        for (var hand : net.minecraft.world.InteractionHand.values()) {
            var stack = sp.getItemInHand(hand);
            if (!(stack.getItem() instanceof dev.gridwatch.item.GridAnalyzerItem)) continue;
            GlobalPos link = stack.get(dev.gridwatch.registry.ModRegistry.LINKED_GRID.get());
            if (link != null && link.pos().equals(pos)) {
                ServerLevel level = sp.server.getLevel(link.dimension());
                if (level != null && level.isLoaded(pos)) return level;
            }
        }
        return null;
    }

    /** Resolves monitor, controller or display to the grid it shows. */
    @Nullable
    public static GridInstance resolveGrid(ServerLevel level, BlockPos pos) {
        var be = level.getBlockEntity(pos);
        if (be instanceof MonitorBlockEntity || be instanceof ControllerBlockEntity) return GridManager.get(level, pos);
        if (be instanceof DisplayBlockEntity d && level.getBlockEntity(d.masterPos()) instanceof DisplayBlockEntity m && m.link() != null) {
            ServerLevel target = level.getServer().getLevel(m.link().dimension());
            if (target != null && target.isLoaded(m.link().pos())) {
                var tbe = target.getBlockEntity(m.link().pos());
                if (tbe instanceof MonitorBlockEntity || tbe instanceof ControllerBlockEntity) return GridManager.get(target, m.link().pos());
            }
        }
        return null;
    }

    private static void onSubscribe(Payloads.Subscribe p, IPayloadContext ctx) {
        ServerLevel level = nearOrLinked(ctx, p.pos());
        GridInstance grid = level == null ? null : resolveGrid(level, p.pos());
        GridSnapshot snap = grid == null ? new GridSnapshot() : grid.snapshot(p.focus(), p.range(), p.devices());
        if (level == null) snap.warnings.add("gridwatch.warning.not_loaded");
        ctx.reply(new Payloads.Snapshot(p.pos(), snap));
    }

    private static void onPartitionConfig(Payloads.PartitionConfig p, IPayloadContext ctx) {
        ServerLevel level = near(ctx, p.pos());
        if (level != null && level.getBlockEntity(p.pos()) instanceof PartitionBlockEntity be) {
            be.configure(p.name(), p.priority(), p.color(), p.on(), p.direction(), p.redstoneMode());
        }
    }

    private static void onSegmentOverride(Payloads.SegmentOverride p, IPayloadContext ctx) {
        ServerLevel level = nearOrLinked(ctx, p.controller());
        if (level == null || !(level.getBlockEntity(p.controller()) instanceof ControllerBlockEntity)) return;
        GridInstance grid = GridManager.get(level, p.controller());
        GlobalPos part = GlobalPos.of(level.dimension(), p.partition());
        if (!grid.topology().partitions.containsKey(part)) return;
        PartitionBlockEntity pbe = grid.partition(part);
        if (pbe != null) pbe.setOverride(p.mode());
    }

    private static void onPartitionRule(Payloads.PartitionRule p, IPayloadContext ctx) {
        ServerLevel level = nearOrLinked(ctx, p.controller());
        if (level == null || !(level.getBlockEntity(p.controller()) instanceof ControllerBlockEntity)) return;
        GridInstance grid = GridManager.get(level, p.controller());
        GlobalPos part = GlobalPos.of(level.dimension(), p.partition());
        if (!grid.topology().partitions.containsKey(part)) return;
        PartitionBlockEntity pbe = grid.partition(part);
        if (pbe != null) {
            pbe.setControl(new ScheduleRule(ScheduleRule.Mode.byId(p.mode()), p.a(), p.b(), p.invert()), p.maxRate());
        }
    }

    private static void onControllerConfig(Payloads.ControllerConfig p, IPayloadContext ctx) {
        ServerLevel level = nearOrLinked(ctx, p.pos());
        if (level != null && level.getBlockEntity(p.pos()) instanceof ControllerBlockEntity be) {
            be.configure(p.enabled(), p.thresholds(), p.hysteresis(), p.name());
        }
    }

    private static void onDisplayConfig(Payloads.DisplayConfig p, IPayloadContext ctx) {
        ServerLevel level = near(ctx, p.pos());
        if (level != null && level.getBlockEntity(p.pos()) instanceof DisplayBlockEntity be
                && level.getBlockEntity(be.masterPos()) instanceof DisplayBlockEntity master) {
            master.configure(p.settings());
        }
    }

    private static void onAnalyzerQuery(Payloads.AnalyzerQuery p, IPayloadContext ctx) {
        ServerLevel level = near(ctx, p.pos());
        if (level == null) return;
        BlockPos pos = p.pos();
        GlobalPos gp = GlobalPos.of(level.dimension(), pos);
        String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
        IEnergyStorage cap = null;
        for (var d : net.minecraft.core.Direction.values()) {
            cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, d);
            if (cap != null) break;
        }
        if (cap == null) cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, null);
        boolean partition = level.getBlockEntity(pos) instanceof PartitionBlockEntity;
        if (cap == null && !partition && !(level.getBlockEntity(pos) instanceof MonitorBlockEntity)
                && !(level.getBlockEntity(pos) instanceof ControllerBlockEntity)) {
            ctx.reply(new Payloads.AnalyzerInfo(pos, false, id, Role.UNKNOWN.ordinal(), 0, 0, 0, 0, false, false, "", 0, 0, 0, 0, 0, 0));
            return;
        }
        GridInstance grid = GridManager.find(gp);
        if (grid == null) grid = GridManager.get(level, pos);
        grid.touch();
        DeviceNode node = grid.topology().nodes.get(gp);
        Segment seg = grid.topology().segmentOf(gp);
        int role = node != null ? node.role.ordinal() : partition ? Role.GRIDWATCH.ordinal() : Role.UNKNOWN.ordinal();
        float in = node != null ? node.rateIn : 0, out = node != null ? node.rateOut : 0;
        if (node == null) {
            FlowTracker.Counter c = FlowTracker.get(level.dimension(), pos);
            if (c != null && partition && level.getBlockEntity(pos) instanceof PartitionBlockEntity pbe) {
                in = pbe.rateDown();
                out = pbe.rateUp();
            }
        }
        String segName = "";
        int color = 0xFFE8892B, priority = 0, state = SegmentStat.ROOT;
        boolean root = true;
        if (seg != null && seg.partition != null) {
            root = false;
            PartitionBlockEntity pbe = grid.partition(seg.partition);
            if (pbe != null) {
                segName = grid.segmentName(seg);
                color = pbe.color();
                priority = pbe.priority();
                state = grid.isManaged() ? seg.state : pbe.stateCode();
            }
        } else if (grid.controller() != null) {
            segName = grid.controller().gridName();
        }
        java.util.List<String> notes = new java.util.ArrayList<>();
        java.util.List<BlockPos> path = new java.util.ArrayList<>();
        dev.gridwatch.grid.PartitionLink link = grid.topology().links.get(gp);
        if (partition && level.getBlockEntity(pos) instanceof PartitionBlockEntity self) {
            if (!grid.isManaged() || link == null) {
                notes.add("gridwatch.analyzer.standalone");
            } else {
                Segment a = grid.topology().segments.get(link.segA), b = grid.topology().segments.get(link.segB);
                switch (link.kind) {
                    case FEED -> notes.add(b.feeders.size() > 1
                            ? "gridwatch.analyzer.feed_group|" + (b.feeders.indexOf(gp) + 1) + "|" + b.feeders.size() + "|" + grid.segmentName(b)
                            : "gridwatch.analyzer.feed|" + grid.segmentName(b));
                    case CROSS -> {
                        notes.add("gridwatch.analyzer.cross|" + grid.segmentName(a) + "|" + grid.segmentName(b));
                        priority = -1;
                    }
                    case BYPASSED -> {
                        notes.add("gridwatch.analyzer.bypassed|" + Math.max(0, link.bypassPath.size() - 2));
                        priority = -1;
                        for (GlobalPos g : link.bypassPath) path.add(g.pos());
                    }
                    default -> notes.add("gridwatch.analyzer.standalone");
                }
                state = self.stateCode();
            }
        }
        if (node != null && node.alsoIn >= 0) notes.add("gridwatch.analyzer.also_in|" + grid.segmentName(grid.topology().segments.get(node.alsoIn)));
        if (!partition && path.isEmpty()) {
            for (dev.gridwatch.grid.PartitionLink l : grid.topology().links.values()) {
                if (l.kind != dev.gridwatch.grid.PartitionLink.Kind.BYPASSED || !l.bypassPath.contains(gp)) continue;
                PartitionBlockEntity bp = grid.partition(l.pos);
                String name = bp == null || bp.name().isEmpty() ? "@" + l.pos.pos().toShortString() : bp.name();
                notes.add("gridwatch.analyzer.on_bypass|" + name + "|" + l.pos.pos().toShortString());
                for (GlobalPos g : l.bypassPath) path.add(g.pos());
                path.add(l.pos.pos());
                break;
            }
        }
        if (seg != null && grid.isManaged() && seg.on && !seg.fed) notes.add("gridwatch.analyzer.unfed");
        int channel = WirelessLinks.get(level.getServer()).channelOf(gp);
        int stored = cap != null ? cap.getEnergyStored() : 0, capacity = cap != null ? cap.getMaxEnergyStored() : 0;
        if (partition) capacity = 0;
        ctx.reply(new Payloads.AnalyzerInfo(pos, true, id, role, stored, capacity, in, out, seg != null, root, segName, color,
                priority, state, channel, grid.topology().nodes.size(), grid.topology().segments.size(), notes, path));
    }
}
