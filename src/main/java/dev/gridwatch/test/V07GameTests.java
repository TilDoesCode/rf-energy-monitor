package dev.gridwatch.test;

import dev.gridwatch.GridWatch;
import dev.gridwatch.block.entity.ControllerBlockEntity;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.energy.DemandData;
import dev.gridwatch.energy.GeneratorCapacity;
import dev.gridwatch.grid.DeviceNode;
import dev.gridwatch.grid.GridInstance;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.logic.DemandStats;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.gridwatch.test.GridWatchGameTests.line;
import static dev.gridwatch.test.GridWatchGameTests.partition;
import static dev.gridwatch.test.GridWatchGameTests.te;
import static dev.gridwatch.test.MultiRouteGameTests.byName;
import static dev.gridwatch.test.MultiRouteGameTests.edit;
import static dev.gridwatch.test.MultiRouteGameTests.gp;

/** v0.7: Ø/max per device and network over operating time, restart plan and load shedding by generation capacity. */
@GameTestHolder(GridWatch.MODID)
@PrefixGameTestTemplate(false)
public class V07GameTests {
    private static final String T = "empty16";

    static GridInstance grid(GameTestHelper h, int x, int y, int z) {
        return GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(x, y, z)));
    }

    static DeviceNode node(GameTestHelper h, GridInstance g, int x, int y, int z) {
        return g.topology().nodes.get(GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(x, y, z))));
    }

    /** Main grid: generator + consumer 40; subnet "Ovens": consumer 100. Switching the subnet off must not drag its Ø down. */
    @GameTest(template = T, timeoutTicks = 600)
    public static void averageCountsOnlyWhileSupplied(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 1).rate = 400;
        line(h, 2, 4, 1, 1);
        h.setBlock(new BlockPos(3, 2, 1), ModRegistry.GRID_MONITOR.get());
        h.setBlock(new BlockPos(3, 1, 2), TestBlocks.CONSUMER.get());
        te(h, 3, 1, 2).rate = 40;
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 7, 1, 1);
        h.setBlock(new BlockPos(8, 1, 1), TestBlocks.CONSUMER.get());
        te(h, 8, 1, 1).rate = 100;
        edit(h, 5, 1, 1, "Ovens", 2, true);
        h.runAfterDelay(200, () -> {
            GridInstance g = grid(h, 3, 2, 1);
            DeviceNode oven = node(h, g, 8, 1, 1);
            h.assertTrue(oven != null && oven.demand != null, "no stats for the oven");
            float avgOn = oven.avg, maxOn = oven.max;
            int samplesOn = oven.demand.samples();
            h.assertTrue(avgOn > 80 && avgOn <= 130 && maxOn >= 99 && maxOn <= 1000, "oven Ø " + avgOn + " max " + maxOn + " (filling its buffer counts as demand)");
            GridSnapshot s = g.snapshot(SegmentStat.ALL_ID, 0, false);
            SegmentStat ovens = byName(s, "Ovens"), root = s.root();
            h.assertTrue(Math.abs(ovens.demandAvg - avgOn) < 1 && Math.abs(ovens.demandPeak - maxOn) < 1, "subnet sums " + ovens.demandAvg + " / " + ovens.demandPeak);
            h.assertTrue(root.demandAvg > 30 && root.demandAvg < 41, "main grid Ø " + root.demandAvg);
            h.assertTrue(Math.abs(root.subDemandPeak - (root.demandPeak + ovens.demandPeak)) < 1, "sub peak includes the subnet");
            h.assertTrue(Math.abs(s.whole().demandAvg - (root.demandAvg + ovens.demandAvg)) < 1, "whole grid Ø is the sum");
            edit(h, 5, 1, 1, "Ovens", 2, false);
            h.runAfterDelay(160, () -> {
                DeviceNode o2 = node(h, grid(h, 3, 2, 1), 8, 1, 1);
                GridWatch.LOG.info("[GridWatch-IT] demand: on Ø {} max {} ({} samples) -> after 8 s off Ø {} max {} ({} samples)",
                        avgOn, maxOn, samplesOn, o2.avg, o2.max, o2.demand.samples());
                h.assertTrue(o2.demand.samples() <= samplesOn + 1, "samples while switched off were counted: " + samplesOn + " -> " + o2.demand.samples());
                h.assertTrue(o2.avg > avgOn - 2, "Ø fell while the subnet was off: " + avgOn + " -> " + o2.avg);
                h.succeed();
            });
        });
    }

    /** Statistics survive a save/load and are dropped when another block takes the position. */
    @GameTest(template = T, timeoutTicks = 40)
    public static void demandStatsPersist(GameTestHelper h) {
        DemandData data = new DemandData();
        GlobalPos p = gp(h, 1, 1, 1);
        DemandStats st = data.stats(p, "mod:furnace", 100);
        for (int i = 0; i < 50; i++) st.add(i < 25 ? 20 : 60);
        DemandData loaded = DemandData.load(data.save(new CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess());
        DemandStats back = loaded.stats(p, "mod:furnace", 101);
        h.assertTrue(Math.abs(back.average() - 40) < 0.01f && Math.abs(back.max() - 60) < 0.01f, "after load Ø " + back.average() + " max " + back.max());
        h.assertTrue(loaded.stats(p, "mod:crusher", 102).average() < 0, "a replaced block must start fresh");
        h.succeed();
    }

    /**
     * Main grid: generator 300 FE/t (entered), subnet P1 consumer 100, P4 consumer 400, P2 with its own generator 200 FE/t (counts from level 2 on).
     * The test generators cannot feed everything, so demand is measured below supply; with L4 at 50 % only level 4 must go.
     * Everything runs first (to learn Ø), then capacity mode sheds level 4 and keeps it off using its Ø.
     */
    @GameTest(template = T, timeoutTicks = 900)
    public static void capacityModeShedsByExpectedDemand(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 1).rate = 300;
        line(h, 2, 12, 1, 1);
        h.setBlock(new BlockPos(2, 2, 1), ModRegistry.GRID_CONTROLLER.get());
        ControllerBlockEntity c = (ControllerBlockEntity) h.getBlockEntity(new BlockPos(2, 2, 1));
        c.configure(false, new int[5], 10, "Base");
        partition(h, 4, 1, 2, Direction.Axis.Z);
        h.setBlock(new BlockPos(4, 1, 3), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(4, 1, 4), TestBlocks.CONSUMER.get());
        te(h, 4, 1, 4).rate = 100;
        partition(h, 7, 1, 2, Direction.Axis.Z);
        h.setBlock(new BlockPos(7, 1, 3), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(7, 1, 4), TestBlocks.CONSUMER.get());
        te(h, 7, 1, 4).rate = 400;
        partition(h, 10, 1, 2, Direction.Axis.Z);
        h.setBlock(new BlockPos(10, 1, 3), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(10, 1, 4), TestBlocks.GENERATOR.get());
        te(h, 10, 1, 4).rate = 200;
        edit(h, 4, 1, 2, "Lab", 1, true);
        edit(h, 7, 1, 2, "Toys", 4, true);
        edit(h, 10, 1, 2, "Solar", 2, true);
        GeneratorCapacity caps = GeneratorCapacity.get(h.getLevel().getServer());
        String gen = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(TestBlocks.GENERATOR.get()).toString();
        caps.setManual(gp(h, 1, 1, 1), gen, 300);
        caps.setManual(gp(h, 10, 1, 4), gen, 200);
        h.runAfterDelay(160, () -> {
            c.configure(true, new int[5], 10, "Base");
            c.configureCapacity(ControllerBlockEntity.MODE_CAPACITY, new int[]{0, 100, 95, 90, 50});
            h.runAfterDelay(120, () -> {
                GridInstance g = grid(h, 2, 2, 1);
                GridSnapshot s = g.snapshot(SegmentStat.ALL_ID, 0, false);
                GridWatch.LOG.info("[GridWatch-IT] capacity plan: demand {} avg {} peak {} cap {} -> shed from {} (storage {}, capacity {})",
                        java.util.Arrays.toString(s.planDemand), java.util.Arrays.toString(s.planAvg), java.util.Arrays.toString(s.planPeak),
                        java.util.Arrays.toString(s.planCap), s.shedFrom, s.storageFrom, s.capacityFrom);
                h.assertTrue(Math.abs(s.planCap[1] - 300) < 1 && Math.abs(s.planCap[2] - 500) < 1, "capacity per level " + java.util.Arrays.toString(s.planCap));
                h.assertTrue(s.planAvg[4] > s.planAvg[3] + 120, "level 4 demand known from its Ø: " + java.util.Arrays.toString(s.planAvg));
                h.assertTrue(s.shedFrom == 4, "expected shedding from level 4, got " + s.shedFrom);
                h.assertTrue(byName(s, "Toys").state == SegmentStat.SHED && byName(s, "Lab").state == SegmentStat.ON, "states");
                long toys0 = te(h, 7, 1, 4).consumed, lab0 = te(h, 4, 1, 4).consumed;
                h.runAfterDelay(200, () -> {
                    GridSnapshot s2 = grid(h, 2, 2, 1).snapshot(SegmentStat.ALL_ID, 0, false);
                    h.assertTrue(s2.shedFrom == 4, "level 4 came back although its demand does not fit: " + s2.shedFrom);
                    h.assertTrue(te(h, 7, 1, 4).consumed - toys0 < 2_100, "shed subnet still consumes: " + (te(h, 7, 1, 4).consumed - toys0));
                    h.assertTrue(te(h, 4, 1, 4).consumed - lab0 > 1500, "level 1 must keep running");
                    h.succeed();
                });
            });
        });
    }
}
