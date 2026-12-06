package dev.gridwatch.test;

import dev.gridwatch.GridWatch;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.grid.GridInstance;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.grid.PartitionLink;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.gridwatch.test.GridWatchGameTests.partition;
import static dev.gridwatch.test.GridWatchGameTests.pbe;
import static dev.gridwatch.test.GridWatchGameTests.te;
import static dev.gridwatch.test.MixedModGameTests.mods;
import static dev.gridwatch.test.MixedModGameTests.set;
import static dev.gridwatch.test.MultiRouteGameTests.edit;
import static dev.gridwatch.test.MultiRouteGameTests.gp;
import static dev.gridwatch.test.MultiRouteGameTests.link;

/** Multiple routes with real mod cables: Mekanism feeds in parallel, a Powah cable as accidental bypass. */
@GameTestHolder(GridWatch.MODID)
@PrefixGameTestTemplate(false)
public class MultiRouteModGameTests {
    private static final String T = "empty16";

    @GameTest(template = T, timeoutTicks = 800)
    public static void realCablesParallelFeedsAndBypass(GameTestHelper h) {
        if (!mods("mekanism", "powah")) {
            h.succeed();
            return;
        }
        String mek = "mekanism:basic_universal_cable", powah = "powah:energy_cable_basic";
        h.setBlock(new BlockPos(1, 1, 5), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 5).rate = 400;
        for (int x = 2; x <= 4; x++) set(h, x, 1, 5, mek);
        for (int z = 3; z <= 7; z++) set(h, 4, 1, z, mek);
        h.setBlock(new BlockPos(2, 2, 5), ModRegistry.GRID_MONITOR.get());
        partition(h, 5, 1, 3, Direction.Axis.X);
        partition(h, 5, 1, 7, Direction.Axis.X);
        set(h, 6, 1, 3, powah);
        set(h, 6, 1, 7, powah);
        for (int z = 3; z <= 7; z++) set(h, 7, 1, z, powah);
        h.setBlock(new BlockPos(8, 1, 5), TestBlocks.CONSUMER.get());
        edit(h, 5, 1, 3, "Ore", 3, true);
        h.runAfterDelay(100, () -> {
            GridInstance g = GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(2, 2, 5)));
            GridSnapshot s = g.snapshot(0, 0, false);
            SegmentStat ore = MultiRouteGameTests.byName(s, "Ore");
            h.assertTrue(ore != null && ore.feeders == 2, "feeders=" + (ore == null ? -1 : ore.feeders) + " segments=" + s.segments.size());
            long p1 = pbe(h, 5, 1, 3).passedFrom(Direction.WEST), p2 = pbe(h, 5, 1, 7).passedFrom(Direction.WEST);
            h.assertTrue(p1 + p2 > 3_000, "Mekanism -> Powah through both feeds: " + p1 + " + " + p2);
            h.assertTrue(te(h, 8, 1, 5).consumed > 3_000, "consumer starving: " + te(h, 8, 1, 5).consumed);
            edit(h, 5, 1, 7, "Ore", 3, false);
            h.runAfterDelay(150, () -> {
                long c0 = te(h, 8, 1, 5).consumed;
                h.runAfterDelay(60, () -> {
                    h.assertTrue(te(h, 8, 1, 5).consumed - c0 < 200, "switching one feed did not cut the subnet: " + (te(h, 8, 1, 5).consumed - c0));
                    set(h, 5, 1, 4, powah);
                    set(h, 4, 1, 4, mek);
                    set(h, 6, 1, 4, powah);
                    GridManager.invalidate(gp(h, 4, 1, 4));
                    h.runAfterDelay(40, () -> {
                        GridInstance g2 = GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(2, 2, 5)));
                        PartitionLink l = link(h, g2, 5, 1, 3);
                        GridWatch.LOG.info("[GridWatch-IT] real cables bypass: kind={} route={} blocks, warnings={}", l == null ? null : l.kind,
                                l == null ? 0 : l.bypassPath.size(), g2.snapshot(0, 0, false).warnings);
                        h.assertTrue(l != null && l.kind == PartitionLink.Kind.BYPASSED, "Powah bypass not detected: " + (l == null ? null : l.kind));
                        h.assertTrue(l.bypassPath.contains(gp(h, 5, 1, 4)), "route misses the bypass cable");
                        h.succeed();
                    });
                });
            });
        });
    }
}
