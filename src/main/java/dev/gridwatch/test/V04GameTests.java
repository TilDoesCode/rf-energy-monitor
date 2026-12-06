package dev.gridwatch.test;

import dev.gridwatch.GridWatch;
import dev.gridwatch.block.NetworkPartitionBlock;
import dev.gridwatch.block.entity.ControllerBlockEntity;
import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.grid.GridInstance;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.logic.ScheduleRule;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.gridwatch.test.GridWatchGameTests.line;
import static dev.gridwatch.test.GridWatchGameTests.partition;
import static dev.gridwatch.test.GridWatchGameTests.pbe;
import static dev.gridwatch.test.GridWatchGameTests.te;
import static dev.gridwatch.test.MixedModGameTests.mods;
import static dev.gridwatch.test.MixedModGameTests.set;
import static dev.gridwatch.test.MultiRouteGameTests.edit;
import static dev.gridwatch.test.MultiRouteGameTests.gp;

/** v0.4: own-segment accounting with inflow/outflow, buffer breakdown, controller override, levers on partitions. */
@GameTestHolder(GridWatch.MODID)
@PrefixGameTestTemplate(false)
public class V04GameTests {
    private static final String T = "empty16";

    static GridSnapshot snap(GameTestHelper h, int x, int y, int z) {
        return GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(x, y, z))).snapshot(0, 0, false);
    }

    static SegmentStat byName(GridSnapshot s, String name) {
        for (SegmentStat st : s.segments) if (st.name.equals(name)) return st;
        return null;
    }

    /** Energy passed to a subnet is outflow of the main grid, not consumption; switching the subnet off stops it. */
    @GameTest(template = T, timeoutTicks = 600)
    public static void subnetDrawIsOutflowNotConsumption(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 1).rate = 300;
        line(h, 2, 4, 1, 1);
        h.setBlock(new BlockPos(3, 2, 1), ModRegistry.GRID_MONITOR.get());
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 7, 1, 1);
        h.setBlock(new BlockPos(8, 1, 1), TestBlocks.CONSUMER.get());
        edit(h, 5, 1, 1, "Ovens", 2, true);
        h.runAfterDelay(140, () -> {
            GridSnapshot s = snap(h, 3, 2, 1);
            SegmentStat root = s.root(), ovens = byName(s, "Ovens");
            h.assertTrue(ovens != null, "subnet missing");
            GridWatch.LOG.info("[GridWatch-IT] accounting: root prod={} cons={} in={} out={} net={} | ovens cons={} in={} exchanges root={} ovens={}",
                    root.production, root.consumption, root.flowIn, root.flowOut, root.net(), ovens.consumption, ovens.flowIn, root.exchanges, ovens.exchanges);
            h.assertTrue(root.consumption < 1, "main grid shows subnet consumption: " + root.consumption);
            h.assertTrue(root.flowOut > 50 && ovens.flowIn > 50, "outflow/inflow not measured: " + root.flowOut + " / " + ovens.flowIn);
            h.assertTrue(Math.abs(root.flowOut - ovens.flowIn) < 1, "outflow != inflow");
            h.assertTrue(ovens.consumption > 50, "subnet consumption missing");
            h.assertTrue(root.subConsumption >= ovens.consumption, "whole-grid total must still include the subnet");
            SegmentStat.Exchange e = root.exchanges.isEmpty() ? null : root.exchanges.get(0);
            h.assertTrue(e != null && e.other() == ovens.id && e.out() > 50, "root exchange list: " + root.exchanges);
            SegmentStat.Exchange f = ovens.exchanges.isEmpty() ? null : ovens.exchanges.get(0);
            h.assertTrue(f != null && f.other() == root.id && f.in() > 50, "subnet exchange list: " + ovens.exchanges);
            h.assertTrue(Math.abs(root.net() - (root.production - root.flowOut)) < 0.01f, "net must subtract outflow");
            edit(h, 5, 1, 1, "Ovens", 2, false);
            h.runAfterDelay(80, () -> {
                GridSnapshot s2 = snap(h, 3, 2, 1);
                h.assertTrue(s2.root().flowOut < 0.5f && s2.root().consumption < 1, "switched-off subnet still shows in main grid: out="
                        + s2.root().flowOut + " cons=" + s2.root().consumption);
                h.succeed();
            });
        });
    }

    /** Storage blocks, generator buffers and cable buffers all count; load shedding only looks at storage blocks. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void buffersAreCountedByKind(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        h.setBlock(new BlockPos(5, 1, 1), TestBlocks.BATTERY.get());
        h.setBlock(new BlockPos(3, 2, 1), ModRegistry.GRID_MONITOR.get());
        h.runAfterDelay(60, () -> {
            GridSnapshot s = snap(h, 3, 2, 1);
            SegmentStat r = s.root();
            h.assertTrue(r.genCapacity == 10_000, "generator buffer " + r.genCapacity);
            h.assertTrue(r.cableCapacity == 3_000, "cable buffers " + r.cableCapacity);
            h.assertTrue(r.storageCapacity == 1_000_000, "storage " + r.storageCapacity);
            h.assertTrue(r.capacity == 1_013_000, "total " + r.capacity);
            h.assertTrue(Math.abs(s.controlFill - r.storageStored * 100f / r.storageCapacity) < 0.01f, "control fill must use storage blocks only");
            h.succeed();
        });
    }

    /** The controller switch forces a subnet on (over a NEVER rule) or off, and Auto restores normal behaviour. */
    @GameTest(template = T, timeoutTicks = 500)
    public static void controllerOverrideSwitch(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        h.setBlock(new BlockPos(3, 2, 1), ModRegistry.GRID_CONTROLLER.get());
        ((ControllerBlockEntity) h.getBlockEntity(new BlockPos(3, 2, 1))).configure(false, new int[5], 10, "");
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 7, 1, 1);
        h.setBlock(new BlockPos(8, 1, 1), TestBlocks.CONSUMER.get());
        edit(h, 5, 1, 1, "Lab", 2, true);
        pbe(h, 5, 1, 1).setControl(new ScheduleRule(ScheduleRule.Mode.NEVER, 0, 0, false), 0);
        h.runAfterDelay(40, () -> {
            h.assertTrue(byName(snap(h, 3, 2, 1), "Lab").state == SegmentStat.RULE_OFF, "rule should switch off first");
            pbe(h, 5, 1, 1).setOverride(1);
            h.runAfterDelay(30, () -> {
                SegmentStat lab = byName(snap(h, 3, 2, 1), "Lab");
                h.assertTrue(lab.state == SegmentStat.FORCED_ON && lab.override == 1 && pbe(h, 5, 1, 1).isPassing(), "forced on: state=" + lab.state);
                long c0 = te(h, 8, 1, 1).consumed;
                h.runAfterDelay(40, () -> {
                    h.assertTrue(te(h, 8, 1, 1).consumed - c0 > 1_000, "forced-on subnet gets no energy");
                    pbe(h, 5, 1, 1).setOverride(2);
                    h.runAfterDelay(30, () -> {
                        h.assertTrue(byName(snap(h, 3, 2, 1), "Lab").state == SegmentStat.FORCED_OFF && !pbe(h, 5, 1, 1).isPassing(), "forced off");
                        pbe(h, 5, 1, 1).setOverride(0);
                        h.runAfterDelay(30, () -> {
                            h.assertTrue(byName(snap(h, 3, 2, 1), "Lab").state == SegmentStat.RULE_OFF, "auto must return to the rule");
                            h.succeed();
                        });
                    });
                });
            });
        });
    }

    /** A lever survives on the side of a partition, shows a socket, and switches the subnet; axis faces get no socket. */
    @GameTest(template = T, timeoutTicks = 300)
    public static void leverOnPartition(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 5), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 5);
        h.setBlock(new BlockPos(3, 2, 5), ModRegistry.GRID_MONITOR.get());
        partition(h, 5, 1, 5, Direction.Axis.X);
        line(h, 6, 7, 1, 5);
        h.setBlock(new BlockPos(8, 1, 5), TestBlocks.CONSUMER.get());
        BlockState lever = Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL).setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH);
        h.assertTrue(lever.canSurvive(h.getLevel(), h.absolutePos(new BlockPos(5, 1, 4))), "lever cannot be mounted on the partition side");
        h.setBlock(new BlockPos(5, 1, 4), lever);
        BlockState onTop = Blocks.STONE_BUTTON.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR).setValue(HorizontalDirectionalBlock.FACING, Direction.EAST);
        h.setBlock(new BlockPos(5, 2, 5), onTop);
        h.runAfterDelay(30, () -> {
            BlockState p = h.getBlockState(new BlockPos(5, 1, 5));
            h.assertTrue(p.getValue(NetworkPartitionBlock.SOCKETS.get(Direction.NORTH)), "north socket missing");
            h.assertTrue(p.getValue(NetworkPartitionBlock.SOCKETS.get(Direction.UP)), "top socket missing (button)");
            h.assertTrue(!p.getValue(NetworkPartitionBlock.SOCKETS.get(Direction.SOUTH)), "south socket without lever");
            h.assertTrue(pbe(h, 5, 1, 5).isPassing(), "should pass before pulling the lever");
            BlockPos lp = h.absolutePos(new BlockPos(5, 1, 4));
            ((LeverBlock) Blocks.LEVER).pull(h.getLevel().getBlockState(lp), h.getLevel(), lp, null);
            h.runAfterDelay(30, () -> {
                h.assertTrue(!pbe(h, 5, 1, 5).isPassing(), "lever did not switch the partition off");
                h.destroyBlock(new BlockPos(5, 1, 4));
                h.runAfterDelay(5, () -> {
                    h.assertTrue(!h.getBlockState(new BlockPos(5, 1, 5)).getValue(NetworkPartitionBlock.SOCKETS.get(Direction.NORTH)), "socket stays after removing lever");
                    h.assertTrue(pbe(h, 5, 1, 5).isPassing(), "partition should pass again without lever");
                    h.succeed();
                });
            });
        });
    }

    /** Mekanism cables report the buffer of their whole network: it must be counted once per connected cable group. */
    @GameTest(template = T, timeoutTicks = 300)
    public static void mekanismCableBufferCountedOnce(GameTestHelper h) {
        if (!mods("mekanism", "mekanismgenerators")) {
            h.succeed();
            return;
        }
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 1).rate = 50;
        for (int x = 2; x <= 7; x++) set(h, x, 1, 1, "mekanism:basic_universal_cable");
        h.setBlock(new BlockPos(4, 2, 1), ModRegistry.GRID_MONITOR.get());
        set(h, 4, 1, 2, "mekanismgenerators:heat_generator");
        h.runAfterDelay(100, () -> {
            SegmentStat r = snap(h, 4, 2, 1).root();
            GridWatch.LOG.info("[GridWatch-IT] mekanism buffers: cables {} / {} FE, generators {} / {} FE", r.cableStored, r.cableCapacity, r.genStored, r.genCapacity);
            h.assertTrue(r.cableCapacity == 19_200, "6 basic universal cables = one 19200 FE network buffer, got " + r.cableCapacity);
            h.assertTrue(r.genCapacity == 10_000 + 64_000, "generator buffers " + r.genCapacity);
            h.succeed();
        });
    }
}
