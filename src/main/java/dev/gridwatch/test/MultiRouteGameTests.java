package dev.gridwatch.test;

import dev.gridwatch.GridWatch;
import dev.gridwatch.block.entity.ControllerBlockEntity;
import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.grid.DeviceNode;
import dev.gridwatch.grid.GridInstance;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.grid.PartitionLink;
import dev.gridwatch.grid.WirelessLinks;
import dev.gridwatch.logic.ScheduleRule;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.gridwatch.test.GridWatchGameTests.line;
import static dev.gridwatch.test.GridWatchGameTests.partition;
import static dev.gridwatch.test.GridWatchGameTests.pbe;
import static dev.gridwatch.test.GridWatchGameTests.te;

/** Defined behaviour for several routes into one subnet: parallel feeds, bypasses, cross links, terminals, standalone mode. */
@GameTestHolder(GridWatch.MODID)
@PrefixGameTestTemplate(false)
public class MultiRouteGameTests {
    private static final String T = "empty16";

    static GlobalPos gp(GameTestHelper h, int x, int y, int z) {
        return GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(x, y, z)));
    }

    static GridInstance grid(GameTestHelper h, int x, int y, int z) {
        return GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(x, y, z)));
    }

    /** Edits a partition the way the GUI does (settings packet + group sync). */
    static void edit(GameTestHelper h, int x, int y, int z, String name, int priority, boolean on) {
        PartitionBlockEntity p = pbe(h, x, y, z);
        p.configure(name, priority, p.color(), on, p.directionMode(), p.redstoneMode());
        GridManager.partitionEdited(gp(h, x, y, z));
    }

    static PartitionLink link(GameTestHelper h, GridInstance g, int x, int y, int z) {
        return g.topology().links.get(gp(h, x, y, z));
    }

    static SegmentStat byName(GridSnapshot s, String name) {
        for (SegmentStat st : s.segments) if (st.name.equals(name)) return st;
        return null;
    }

    static boolean hasWarning(GridSnapshot s, String key) {
        for (String w : s.warnings) if (w.startsWith(key)) return true;
        return false;
    }

    /** Generator - bus - two partitions in parallel - subnet bus - consumer. Returns nothing; monitor or controller at (2,2,5). */
    static void parallelLayout(GameTestHelper h, boolean controller) {
        h.setBlock(new BlockPos(1, 1, 5), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 5).rate = 300;
        line(h, 2, 4, 1, 5);
        for (int z = 3; z <= 7; z++) h.setBlock(new BlockPos(4, 1, z), TestBlocks.CABLE.get());
        partition(h, 5, 1, 3, Direction.Axis.X);
        partition(h, 5, 1, 7, Direction.Axis.X);
        h.setBlock(new BlockPos(6, 1, 3), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(6, 1, 7), TestBlocks.CABLE.get());
        for (int z = 3; z <= 7; z++) h.setBlock(new BlockPos(7, 1, z), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(8, 1, 5), TestBlocks.CONSUMER.get());
        h.setBlock(new BlockPos(2, 2, 5), controller ? ModRegistry.GRID_CONTROLLER.get() : ModRegistry.GRID_MONITOR.get());
        if (controller) ((ControllerBlockEntity) h.getBlockEntity(new BlockPos(2, 2, 5))).configure(false, new int[5], 10, "");
    }

    /** Two partitions between the same networks form one subnet with shared settings, shared switch and shared redstone. */
    @GameTest(template = T, timeoutTicks = 900)
    public static void parallelFeedsActAsOne(GameTestHelper h) {
        parallelLayout(h, false);
        edit(h, 5, 1, 3, "Ore", 3, true);
        h.runAfterDelay(60, () -> {
            GridInstance g = grid(h, 2, 2, 5);
            GridSnapshot s = g.snapshot(0, 0, false);
            h.assertTrue(s.segments.size() == 2, "segments=" + s.segments.size());
            SegmentStat sub = byName(s, "Ore");
            h.assertTrue(sub != null && sub.feeders == 2, "feeders=" + (sub == null ? -1 : sub.feeders));
            h.assertTrue(!hasWarning(s, "gridwatch.warning.bypassed"), "parallel feed reported as bypass: " + s.warnings);
            h.assertTrue(link(h, g, 5, 1, 3).kind == PartitionLink.Kind.FEED && link(h, g, 5, 1, 7).kind == PartitionLink.Kind.FEED, "kinds");
            h.assertTrue(pbe(h, 5, 1, 7).name().equals("Ore") && pbe(h, 5, 1, 7).priority() == 3, "settings not shared: " + pbe(h, 5, 1, 7).name());
            h.assertTrue(pbe(h, 5, 1, 3).groupSize() == 2 && pbe(h, 5, 1, 7).groupSize() == 2, "group size");
            h.assertTrue(sub.flowIn > 60, "flowIn=" + sub.flowIn + " (both feeds summed)");
            h.assertTrue(pbe(h, 5, 1, 3).passedFrom(Direction.WEST) > 0 && pbe(h, 5, 1, 7).passedFrom(Direction.WEST) > 0, "both feeds carry energy");
            edit(h, 5, 1, 7, "Ore", 3, false);
            h.runAfterDelay(150, () -> {
                long c0 = te(h, 8, 1, 5).consumed;
                h.runAfterDelay(60, () -> {
                    h.assertTrue(!pbe(h, 5, 1, 3).manualOn(), "switch not shared");
                    h.assertTrue(te(h, 8, 1, 5).consumed - c0 < 200, "energy still flows over the other feed: " + (te(h, 8, 1, 5).consumed - c0));
                    edit(h, 5, 1, 3, "Ore", 3, true);
                    h.setBlock(new BlockPos(5, 2, 7), Blocks.REDSTONE_BLOCK);
                    h.runAfterDelay(150, () -> {
                        long c1 = te(h, 8, 1, 5).consumed;
                        h.runAfterDelay(60, () -> {
                            h.assertTrue(te(h, 8, 1, 5).consumed - c1 < 200, "redstone at one feed did not switch the subnet");
                            h.assertTrue(pbe(h, 5, 1, 3).stateCode() == SegmentStat.REDSTONE_OFF, "state=" + pbe(h, 5, 1, 3).stateCode());
                            h.setBlock(new BlockPos(5, 2, 7), Blocks.AIR);
                            h.runAfterDelay(60, () -> {
                                long c2 = te(h, 8, 1, 5).consumed;
                                h.runAfterDelay(40, () -> {
                                    h.assertTrue(te(h, 8, 1, 5).consumed - c2 > 1_000, "did not come back on");
                                    h.succeed();
                                });
                            });
                        });
                    });
                });
            });
        });
    }

    /** The subnet limit is one budget for all its feeds together. */
    @GameTest(template = T, timeoutTicks = 400)
    public static void parallelFeedsShareLimit(GameTestHelper h) {
        parallelLayout(h, true);
        pbe(h, 5, 1, 3).setControl(ScheduleRule.ALWAYS, 40);
        GridManager.partitionEdited(gp(h, 5, 1, 3));
        h.runAfterDelay(260, () -> {
            GridSnapshot s = grid(h, 2, 2, 5).snapshot(0, 0, false);
            SegmentStat sub = s.segments.get(1);
            h.assertTrue(pbe(h, 5, 1, 7).maxRate() == 40, "limit not shared: " + pbe(h, 5, 1, 7).maxRate());
            h.assertTrue(sub.flowIn > 25 && sub.flowIn <= 41, "flowIn=" + sub.flowIn + " (limit 40 across two feeds)");
            h.assertTrue(sub.state == SegmentStat.LIMITED, "state=" + sub.state);
            h.succeed();
        });
    }

    /** Cable around the partition: reported as bypassed with the route, devices count to the main grid. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void bypassByCableIsReported(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 8, 1, 1);
        h.setBlock(new BlockPos(9, 1, 1), TestBlocks.CONSUMER.get());
        line(h, 4, 6, 1, 2);
        h.setBlock(new BlockPos(2, 2, 1), ModRegistry.GRID_MONITOR.get());
        edit(h, 5, 1, 1, "Mobfarm", 4, true);
        h.runAfterDelay(60, () -> {
            GridInstance g = grid(h, 2, 2, 1);
            GridSnapshot s = g.snapshot(0, 0, false);
            PartitionLink l = link(h, g, 5, 1, 1);
            h.assertTrue(l != null && l.kind == PartitionLink.Kind.BYPASSED, "kind=" + (l == null ? null : l.kind));
            h.assertTrue(l.bypassPath.contains(gp(h, 5, 1, 2)), "route misses the bypass cable: " + l.bypassPath);
            h.assertTrue(l.bypassPath.size() <= 5, "route not shortest: " + l.bypassPath.size());
            h.assertTrue(s.segments.size() == 1 && s.root().bypassed == 1, "segments=" + s.segments.size());
            h.assertTrue(hasWarning(s, "gridwatch.warning.bypassed|Mobfarm"), "warning: " + s.warnings);
            h.assertTrue(pbe(h, 5, 1, 1).stateCode() == SegmentStat.BYPASSED, "state=" + pbe(h, 5, 1, 1).stateCode());
            h.assertTrue(s.root().consumers == 1, "consumer belongs to the main grid");
            h.succeed();
        });
    }

    /** A storage block bridging both sides conducts and is a bypass too. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void bypassByStorageIsReported(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 8, 1, 1);
        h.setBlock(new BlockPos(4, 1, 2), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(5, 1, 2), TestBlocks.BATTERY.get());
        h.setBlock(new BlockPos(6, 1, 2), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(2, 2, 1), ModRegistry.GRID_MONITOR.get());
        h.runAfterDelay(60, () -> {
            GridInstance g = grid(h, 2, 2, 1);
            PartitionLink l = link(h, g, 5, 1, 1);
            h.assertTrue(l != null && l.kind == PartitionLink.Kind.BYPASSED, "kind=" + (l == null ? null : l.kind));
            h.assertTrue(l.bypassPath.contains(gp(h, 5, 1, 2)), "route misses the battery");
            h.succeed();
        });
    }

    /** A machine touching both networks does not join them (consumers and producers do not pass energy on). */
    @GameTest(template = T, timeoutTicks = 200)
    public static void machineOnTwoNetworksIsNoBypass(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 8, 1, 1);
        h.setBlock(new BlockPos(4, 1, 2), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(5, 1, 2), TestBlocks.CONSUMER.get());
        h.setBlock(new BlockPos(6, 1, 2), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(2, 2, 1), ModRegistry.GRID_MONITOR.get());
        h.runAfterDelay(60, () -> {
            GridInstance g = grid(h, 2, 2, 1);
            GridSnapshot s = g.snapshot(0, 0, false);
            PartitionLink l = link(h, g, 5, 1, 1);
            h.assertTrue(l != null && l.kind == PartitionLink.Kind.FEED, "kind=" + (l == null ? null : l.kind));
            h.assertTrue(s.segments.size() == 2, "segments=" + s.segments.size());
            DeviceNode machine = g.topology().nodes.get(gp(h, 5, 1, 2));
            h.assertTrue(machine != null && machine.alsoIn >= 0 && machine.alsoIn != machine.segment, "machine not marked as shared");
            h.assertTrue(machine.segment == g.topology().root, "machine should count to the main grid (closest to root)");
            h.succeed();
        });
    }

    /** A wireless channel into the subnet is a connection like a cable and therefore a bypass. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void wirelessLinkIsBypass(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 8, 1, 1);
        h.setBlock(new BlockPos(3, 1, 2), TestBlocks.BATTERY.get());
        h.setBlock(new BlockPos(8, 1, 2), TestBlocks.BATTERY.get());
        WirelessLinks links = WirelessLinks.get(h.getLevel().getServer());
        links.toggle(gp(h, 3, 1, 2), 31);
        links.toggle(gp(h, 8, 1, 2), 31);
        h.setBlock(new BlockPos(2, 2, 1), ModRegistry.GRID_MONITOR.get());
        h.runAfterDelay(60, () -> {
            GridInstance g = grid(h, 2, 2, 1);
            PartitionLink l = link(h, g, 5, 1, 1);
            links.remove(gp(h, 3, 1, 2));
            links.remove(gp(h, 8, 1, 2));
            h.assertTrue(l != null && l.kind == PartitionLink.Kind.BYPASSED, "kind=" + (l == null ? null : l.kind));
            h.assertTrue(l.bypassPath.contains(gp(h, 3, 1, 2)) && l.bypassPath.contains(gp(h, 8, 1, 2)), "route misses the wireless pair");
            h.succeed();
        });
    }

    /**
     * Main grid feeds A and B, A and B are also linked directly. Switching A off cuts A on every side:
     * no back-feed from B's generator over the cross link, while B keeps running.
     */
    @GameTest(template = T, timeoutTicks = 600)
    public static void crossLinkCutsSwitchedOffSubnet(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 12, 1, 1);
        h.setBlock(new BlockPos(2, 2, 1), ModRegistry.GRID_CONTROLLER.get());
        ((ControllerBlockEntity) h.getBlockEntity(new BlockPos(2, 2, 1))).configure(false, new int[5], 10, "Main");
        partition(h, 4, 1, 2, Direction.Axis.Z);
        for (int z = 3; z <= 5; z++) h.setBlock(new BlockPos(4, 1, z), TestBlocks.CABLE.get());
        line(h, 5, 6, 1, 5);
        h.setBlock(new BlockPos(3, 1, 5), TestBlocks.CONSUMER.get());
        partition(h, 7, 1, 5, Direction.Axis.X);
        line(h, 8, 10, 1, 5);
        for (int z = 3; z <= 4; z++) h.setBlock(new BlockPos(10, 1, z), TestBlocks.CABLE.get());
        partition(h, 10, 1, 2, Direction.Axis.Z);
        h.setBlock(new BlockPos(9, 1, 6), TestBlocks.CONSUMER.get());
        h.setBlock(new BlockPos(11, 1, 5), TestBlocks.GENERATOR.get());
        te(h, 11, 1, 5).rate = 400;
        edit(h, 4, 1, 2, "Lab", 4, true);
        edit(h, 10, 1, 2, "Server", 1, true);
        h.runAfterDelay(60, () -> {
            GridInstance g = grid(h, 2, 2, 1);
            GridSnapshot s = g.snapshot(0, 0, false);
            h.assertTrue(link(h, g, 4, 1, 2).kind == PartitionLink.Kind.FEED, "Lab feed");
            h.assertTrue(link(h, g, 10, 1, 2).kind == PartitionLink.Kind.FEED, "Server feed");
            h.assertTrue(link(h, g, 7, 1, 5).kind == PartitionLink.Kind.CROSS, "cross link kind=" + link(h, g, 7, 1, 5).kind);
            SegmentStat lab = byName(s, "Lab"), server = byName(s, "Server");
            h.assertTrue(lab != null && server != null && lab.crossIds.contains(server.id), "cross link not in snapshot");
            h.assertTrue(lab.depth == 1 && server.depth == 1, "both subnets hang at the main grid");
            edit(h, 4, 1, 2, "Lab", 4, false);
            h.runAfterDelay(150, () -> {
                long a0 = te(h, 3, 1, 5).consumed, b0 = te(h, 9, 1, 6).consumed, x0 = pbe(h, 7, 1, 5).passedFrom(Direction.EAST);
                h.runAfterDelay(80, () -> {
                    h.assertTrue(te(h, 3, 1, 5).consumed - a0 < 200, "Lab still powered (back-feed over cross link): " + (te(h, 3, 1, 5).consumed - a0));
                    h.assertTrue(pbe(h, 7, 1, 5).passedFrom(Direction.EAST) == x0, "cross link still passes energy");
                    h.assertTrue(pbe(h, 7, 1, 5).stateCode() == SegmentStat.PEER_OFF, "cross state=" + pbe(h, 7, 1, 5).stateCode());
                    h.assertTrue(te(h, 9, 1, 6).consumed - b0 > 4_000, "Server should keep running");
                    h.succeed();
                });
            });
        });
    }

    /** Main grid -> A -> C with a generator in C: switching A off must not let C feed A back; C is marked as cut off. */
    @GameTest(template = T, timeoutTicks = 500)
    public static void nestedSubnetCannotBackfeed(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 3, 1, 1);
        h.setBlock(new BlockPos(2, 2, 1), ModRegistry.GRID_MONITOR.get());
        partition(h, 4, 1, 1, Direction.Axis.X);
        line(h, 5, 7, 1, 1);
        h.setBlock(new BlockPos(6, 1, 2), TestBlocks.CONSUMER.get());
        partition(h, 8, 1, 1, Direction.Axis.X);
        line(h, 9, 10, 1, 1);
        h.setBlock(new BlockPos(11, 1, 1), TestBlocks.GENERATOR.get());
        te(h, 11, 1, 1).rate = 300;
        edit(h, 4, 1, 1, "A", 2, true);
        edit(h, 8, 1, 1, "C", 2, true);
        h.runAfterDelay(40, () -> {
            edit(h, 4, 1, 1, "A", 2, false);
            h.runAfterDelay(150, () -> {
                long a0 = te(h, 6, 1, 2).consumed;
                h.runAfterDelay(60, () -> {
                    GridSnapshot s = grid(h, 2, 2, 1).snapshot(0, 0, false);
                    h.assertTrue(te(h, 6, 1, 2).consumed - a0 < 200, "A fed back from C: " + (te(h, 6, 1, 2).consumed - a0));
                    SegmentStat c = byName(s, "C");
                    h.assertTrue(c != null && c.state == SegmentStat.UNFED && !c.fed, "C state=" + (c == null ? -1 : c.state));
                    h.succeed();
                });
            });
        });
    }

    /** Without monitor or controller every partition works on its own: switching one of two parallel feeds leaves the other open. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void standaloneWithoutMonitor(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 5), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 5).rate = 300;
        line(h, 2, 4, 1, 5);
        for (int z = 3; z <= 7; z++) h.setBlock(new BlockPos(4, 1, z), TestBlocks.CABLE.get());
        partition(h, 5, 1, 3, Direction.Axis.X);
        partition(h, 5, 1, 7, Direction.Axis.X);
        h.setBlock(new BlockPos(6, 1, 3), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(6, 1, 7), TestBlocks.CABLE.get());
        for (int z = 3; z <= 7; z++) h.setBlock(new BlockPos(7, 1, z), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(8, 1, 5), TestBlocks.CONSUMER.get());
        edit(h, 5, 1, 3, "", 2, false);
        h.runAfterDelay(20, () -> {
            long c0 = te(h, 8, 1, 5).consumed;
            h.runAfterDelay(60, () -> {
                h.assertTrue(pbe(h, 5, 1, 3).linkKind() == PartitionLink.Kind.STANDALONE, "kind=" + pbe(h, 5, 1, 3).linkKind());
                h.assertTrue(pbe(h, 5, 1, 7).manualOn(), "standalone partitions must not share settings");
                h.assertTrue(te(h, 8, 1, 5).consumed - c0 > 3_000, "open partition should keep feeding");
                h.succeed();
            });
        });
    }

    /** A coupling between two subnets is useful on its own: it carries energy from A to B and its direction can be restricted. */
    @GameTest(template = T, timeoutTicks = 600)
    public static void couplingSharesEnergyBetweenSubnets(GameTestHelper h) {
        line(h, 2, 10, 1, 1);
        h.setBlock(new BlockPos(2, 2, 1), ModRegistry.GRID_MONITOR.get());
        partition(h, 3, 1, 2, Direction.Axis.Z);
        for (int z = 3; z <= 5; z++) h.setBlock(new BlockPos(3, 1, z), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(2, 1, 4), TestBlocks.GENERATOR.get());
        te(h, 2, 1, 4).rate = 200;
        partition(h, 8, 1, 2, Direction.Axis.Z);
        for (int z = 3; z <= 5; z++) h.setBlock(new BlockPos(8, 1, z), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(9, 1, 4), TestBlocks.CONSUMER.get());
        line(h, 4, 5, 1, 5);
        partition(h, 6, 1, 5, Direction.Axis.X);
        h.setBlock(new BlockPos(7, 1, 5), TestBlocks.CABLE.get());
        PartitionBlockEntity pa = pbe(h, 3, 1, 2);
        pa.configure("Solar", 2, pa.color(), true, PartitionBlockEntity.MODE_DOWN, pa.redstoneMode());
        GridManager.partitionEdited(gp(h, 3, 1, 2));
        edit(h, 8, 1, 2, "Workshop", 2, true);
        h.runAfterDelay(120, () -> {
            GridInstance g = grid(h, 2, 2, 1);
            PartitionLink x = link(h, g, 6, 1, 5);
            h.assertTrue(x != null && x.kind == PartitionLink.Kind.CROSS, "coupling kind=" + (x == null ? null : x.kind));
            int solar = g.topology().nodes.get(gp(h, 3, 1, 4)).segment;
            Direction fromSolar = x.segA == solar ? x.faceA : x.faceA.getOpposite();
            long passed = pbe(h, 6, 1, 5).passedFrom(fromSolar);
            h.assertTrue(passed > 2_000, "coupling carried only " + passed + " FE from Solar to Workshop");
            h.assertTrue(te(h, 9, 1, 4).consumed > 2_000, "Workshop not supplied over the coupling");
            PartitionBlockEntity px = pbe(h, 6, 1, 5);
            int blockAtoB = x.segA == solar ? PartitionBlockEntity.MODE_UP : PartitionBlockEntity.MODE_DOWN;
            px.configure(px.name(), px.priority(), px.color(), true, blockAtoB, px.redstoneMode());
            GridManager.partitionEdited(gp(h, 6, 1, 5));
            h.runAfterDelay(150, () -> {
                long c0 = te(h, 9, 1, 4).consumed;
                h.runAfterDelay(60, () -> {
                    h.assertTrue(te(h, 9, 1, 4).consumed - c0 < 200, "direction on the coupling ignored: " + (te(h, 9, 1, 4).consumed - c0));
                    h.succeed();
                });
            });
        });
    }

    /** One subnet with its own feed and two couplings to neighbours: switching it off closes all three. */
    @GameTest(template = T, timeoutTicks = 600)
    public static void subnetWithSeveralCouplings(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 1).rate = 400;
        line(h, 2, 13, 1, 1);
        h.setBlock(new BlockPos(2, 2, 1), ModRegistry.GRID_MONITOR.get());
        int[] xs = {3, 8, 13};
        for (int x : xs) {
            partition(h, x, 1, 2, Direction.Axis.Z);
            for (int z = 3; z <= 6; z++) h.setBlock(new BlockPos(x, 1, z), TestBlocks.CABLE.get());
        }
        h.setBlock(new BlockPos(2, 1, 6), TestBlocks.CONSUMER.get());
        h.setBlock(new BlockPos(9, 1, 6), TestBlocks.CONSUMER.get());
        line(h, 4, 5, 1, 5);
        partition(h, 6, 1, 5, Direction.Axis.X);
        h.setBlock(new BlockPos(7, 1, 5), TestBlocks.CABLE.get());
        line(h, 11, 12, 1, 4);
        partition(h, 10, 1, 4, Direction.Axis.X);
        h.setBlock(new BlockPos(9, 1, 4), TestBlocks.CABLE.get());
        edit(h, 3, 1, 2, "A", 2, true);
        edit(h, 8, 1, 2, "B", 3, true);
        edit(h, 13, 1, 2, "C", 1, true);
        h.runAfterDelay(60, () -> {
            GridInstance g = grid(h, 2, 2, 1);
            GridSnapshot s = g.snapshot(0, 0, false);
            SegmentStat b = byName(s, "B");
            h.assertTrue(b != null && b.crossIds.size() == 2, "B couplings=" + (b == null ? -1 : b.crossIds.size()));
            h.assertTrue(link(h, g, 6, 1, 5).kind == PartitionLink.Kind.CROSS && link(h, g, 10, 1, 4).kind == PartitionLink.Kind.CROSS, "kinds");
            h.assertTrue(pbe(h, 6, 1, 5).isPassing() && pbe(h, 10, 1, 4).isPassing(), "couplings closed while everything is on");
            edit(h, 8, 1, 2, "B", 3, false);
            h.runAfterDelay(150, () -> {
                long b0 = te(h, 9, 1, 6).consumed, a0 = te(h, 2, 1, 6).consumed;
                h.runAfterDelay(60, () -> {
                    h.assertTrue(!pbe(h, 8, 1, 2).isPassing() && !pbe(h, 6, 1, 5).isPassing() && !pbe(h, 10, 1, 4).isPassing(), "a partition of B stayed open");
                    h.assertTrue(te(h, 9, 1, 6).consumed - b0 < 200, "B still powered over a coupling");
                    h.assertTrue(te(h, 2, 1, 6).consumed - a0 > 3_000, "A must keep running");
                    h.succeed();
                });
            });
        });
    }
}
