package dev.gridwatch.test;

import dev.gridwatch.GridWatch;
import dev.gridwatch.block.GridDisplayBlock;
import dev.gridwatch.block.entity.ControllerBlockEntity;
import dev.gridwatch.block.entity.DisplayBlockEntity;
import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.data.DisplayMetric;
import dev.gridwatch.data.DisplaySettings;
import dev.gridwatch.data.DisplayView;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.grid.GridInstance;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.grid.WirelessLinks;
import dev.gridwatch.logic.ScheduleRule;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GridWatch.MODID)
@PrefixGameTestTemplate(false)
public class GridWatchGameTests {
    private static final String T = "empty16";

    static TestBlocks.TestBE te(GameTestHelper h, int x, int y, int z) {
        return (TestBlocks.TestBE) h.getBlockEntity(new BlockPos(x, y, z));
    }

    static void line(GameTestHelper h, int x0, int x1, int y, int z) {
        for (int x = x0; x <= x1; x++) h.setBlock(new BlockPos(x, y, z), TestBlocks.CABLE.get());
    }

    static GridInstance grid(GameTestHelper h, int x, int y, int z) {
        return GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(x, y, z)));
    }

    static void partition(GameTestHelper h, int x, int y, int z, Direction.Axis axis) {
        h.setBlock(new BlockPos(x, y, z), ModRegistry.NETWORK_PARTITION.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, axis));
    }

    static PartitionBlockEntity pbe(GameTestHelper h, int x, int y, int z) {
        return (PartitionBlockEntity) h.getBlockEntity(new BlockPos(x, y, z));
    }

    /** generator - cables - consumer + battery, monitor attached: counts and measured rates. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void basicScanAndFlow(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 8, 1, 1);
        h.setBlock(new BlockPos(9, 1, 1), TestBlocks.CONSUMER.get());
        h.setBlock(new BlockPos(5, 1, 2), TestBlocks.BATTERY.get());
        h.setBlock(new BlockPos(5, 2, 1), ModRegistry.GRID_MONITOR.get());
        h.succeedWhen(() -> {
            GridInstance gi = grid(h, 5, 2, 1);
            GridSnapshot s = gi.snapshot(0, 0, true);
            h.assertTrue(gi.samples > 0, "samples=" + gi.samples + " scans=" + gi.scans + " t=" + GridManager.now() + " c=" + gi.created);
            SegmentStat root = s.root();
            h.assertTrue(root.producers == 1, "producers=" + root.producers + " c=" + root.consumers + " s=" + root.storages + " cab=" + root.cables + " o=" + root.others + " nodes=" + s.totalNodes + " segs=" + s.segments.size() + " prod=" + root.production);
            h.assertTrue(root.consumers == 1, "consumers=" + root.consumers);
            h.assertTrue(root.storages == 1, "storages=" + root.storages);
            h.assertTrue(root.cables == 7, "cables=" + root.cables);
            h.assertTrue(root.production > 50, "production=" + root.production);
            h.assertTrue(root.consumption > 5, "consumption=" + root.consumption);
            h.assertTrue(gi.samples >= 4, "wait");
            h.assertTrue(gi.scans <= gi.samples / 2 + 2, "too many rescans: " + gi.scans + " samples=" + gi.samples);
            h.assertTrue(te(h, 9, 1, 1).consumed > 200, "consumer starving");
            h.assertTrue(!s.devices.isEmpty(), "device list empty");
        });
    }

    /** A partition passes energy without limit and creates a subnet. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void partitionPassThrough(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 8, 1, 1);
        h.setBlock(new BlockPos(9, 1, 1), TestBlocks.CONSUMER.get());
        h.setBlock(new BlockPos(2, 2, 1), ModRegistry.GRID_MONITOR.get());
        pbe(h, 5, 1, 1).configure("Ore processing", 3, 0xFF3FA7D6, true, 0, 1);
        h.succeedWhen(() -> {
            GridSnapshot s = grid(h, 2, 2, 1).snapshot(0, 0, false);
            h.assertTrue(s.segments.size() == 2, "segments=" + s.segments.size());
            SegmentStat sub = s.segments.get(1);
            h.assertTrue(sub.name.equals("Ore processing"), "name=" + sub.name);
            h.assertTrue(sub.consumers == 1 && sub.priority == 3, "subnet content");
            h.assertTrue(sub.flowIn > 50, "flowIn=" + sub.flowIn);
            h.assertTrue(s.root().producers == 1 && s.root().subConsumers == 1, "root aggregation");
            h.assertTrue(te(h, 9, 1, 1).consumed > 1000, "consumer behind partition starving");
        });
    }

    /** Switched-off partition isolates the subnet. */
    @GameTest(template = T, timeoutTicks = 120)
    public static void partitionManualOff(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 8, 1, 1);
        h.setBlock(new BlockPos(9, 1, 1), TestBlocks.CONSUMER.get());
        pbe(h, 5, 1, 1).configure("", 2, 0xFF3FA7D6, false, 0, 0);
        h.runAfterDelay(100, () -> {
            h.assertTrue(te(h, 9, 1, 1).consumed == 0, "energy leaked through switched-off partition: " + te(h, 9, 1, 1).consumed);
            h.assertTrue(pbe(h, 5, 1, 1).passedFrom(Direction.WEST) == 0, "partition counted flow");
            h.succeed();
        });
    }

    /** Lever at the partition switches the subnet off (default mode: signal = off) and on again. */
    @GameTest(template = T, timeoutTicks = 240)
    public static void partitionRedstone(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 8, 1, 1);
        h.setBlock(new BlockPos(9, 1, 1), TestBlocks.CONSUMER.get());
        h.setBlock(new BlockPos(5, 2, 1), Blocks.REDSTONE_BLOCK);
        h.runAfterDelay(80, () -> {
            h.assertTrue(te(h, 9, 1, 1).consumed == 0, "redstone did not switch off");
            h.assertTrue(pbe(h, 5, 1, 1).stateCode() == SegmentStat.REDSTONE_OFF, "state");
            h.setBlock(new BlockPos(5, 2, 1), Blocks.AIR);
            h.runAfterDelay(80, () -> {
                h.assertTrue(te(h, 9, 1, 1).consumed > 0, "did not switch back on");
                h.succeed();
            });
        });
    }

    /** Empty storage: controller sheds priority 4 but keeps priority 0. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void loadSheddingByPriority(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 7), TestBlocks.GENERATOR.get());
        line(h, 2, 12, 1, 7);
        h.setBlock(new BlockPos(6, 1, 8), TestBlocks.BATTERY.get());
        h.setBlock(new BlockPos(6, 2, 7), ModRegistry.GRID_CONTROLLER.get());
        partition(h, 4, 1, 6, Direction.Axis.Z);
        h.setBlock(new BlockPos(4, 1, 5), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(4, 1, 4), TestBlocks.CONSUMER.get());
        partition(h, 9, 1, 6, Direction.Axis.Z);
        h.setBlock(new BlockPos(9, 1, 5), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(9, 1, 4), TestBlocks.CONSUMER.get());
        pbe(h, 4, 1, 6).configure("Lights", 0, 0xFF59C26B, true, 0, 0);
        pbe(h, 9, 1, 6).configure("Toys", 4, 0xFFE05A5A, true, 0, 0);
        te(h, 1, 1, 7).rate = 5;
        h.succeedWhen(() -> {
            GridSnapshot s = grid(h, 6, 2, 7).snapshot(0, 0, false);
            h.assertTrue(s.hasController, "controller missing");
            h.assertTrue(s.shedFrom <= 4, "nothing shed, fill=" + s.root().subFill());
            h.assertTrue(pbe(h, 9, 1, 6).stateCode() == SegmentStat.SHED, "priority 4 not shed");
            h.assertTrue(pbe(h, 4, 1, 6).stateCode() == SegmentStat.ON, "priority 0 shed");
            h.assertTrue(h.getBlockState(new BlockPos(6, 2, 7)).getValue(dev.gridwatch.block.GridControllerBlock.ACTIVE), "controller lamp");
        });
    }

    /** Controller limit caps the flow into a subnet. */
    @GameTest(template = T, timeoutTicks = 300)
    public static void maxRateLimit(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 8, 1, 1);
        h.setBlock(new BlockPos(9, 1, 1), TestBlocks.CONSUMER.get());
        h.setBlock(new BlockPos(3, 2, 1), ModRegistry.GRID_CONTROLLER.get());
        ControllerBlockEntity c = (ControllerBlockEntity) h.getBlockEntity(new BlockPos(3, 2, 1));
        c.configure(false, new int[5], 10, "");
        pbe(h, 5, 1, 1).setControl(ScheduleRule.ALWAYS, 20);
        h.runAfterDelay(240, () -> {
            GridSnapshot s = grid(h, 3, 2, 1).snapshot(0, 0, false);
            SegmentStat sub = s.segments.get(1);
            h.assertTrue(sub.flowIn > 10 && sub.flowIn <= 20.5f, "flowIn=" + sub.flowIn);
            h.assertTrue(pbe(h, 5, 1, 1).stateCode() == SegmentStat.LIMITED, "state=" + pbe(h, 5, 1, 1).stateCode());
            h.succeed();
        });
    }

    /** Time rule switches the subnet off outside its window. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void ruleNeverSwitchesOff(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 8, 1, 1);
        h.setBlock(new BlockPos(9, 1, 1), TestBlocks.CONSUMER.get());
        h.setBlock(new BlockPos(3, 2, 1), ModRegistry.GRID_CONTROLLER.get());
        int now = ScheduleRule.gameMinute(h.getLevel().getDayTime());
        pbe(h, 5, 1, 1).setControl(new ScheduleRule(ScheduleRule.Mode.GAME_TIME, (now + 600) % 1440, (now + 700) % 1440, false), 0);
        h.succeedWhen(() -> h.assertTrue(pbe(h, 5, 1, 1).stateCode() == SegmentStat.RULE_OFF, "rule not applied"));
    }

    /** Two separate islands on the same wireless channel act as one grid. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void wirelessChannelJoinsIslands(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        h.setBlock(new BlockPos(2, 2, 1), ModRegistry.GRID_MONITOR.get());
        line(h, 2, 4, 1, 10);
        h.setBlock(new BlockPos(5, 1, 10), TestBlocks.CONSUMER.get());
        WirelessLinks links = WirelessLinks.get(h.getLevel().getServer());
        GlobalPos a = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(4, 1, 1)));
        GlobalPos b = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(2, 1, 10)));
        links.toggle(a, 31);
        links.toggle(b, 31);
        h.succeedWhen(() -> {
            GridInstance g = grid(h, 2, 2, 1);
            g.requestRescan();
            SegmentStat root = g.snapshot(0, 0, false).root();
            h.assertTrue(root.consumers == 1, "remote consumer not found");
            h.assertTrue(root.cables == 6, "cables=" + root.cables);
            links.remove(a);
            links.remove(b);
        });
    }

    /** 3x2 displays form one screen with a single master. */
    @GameTest(template = T, timeoutTicks = 40)
    public static void displayMultiblock(GameTestHelper h) {
        for (int x = 2; x <= 4; x++) for (int y = 1; y <= 2; y++) {
            h.setBlock(new BlockPos(x, y, 3), ModRegistry.GRID_DISPLAY.get().defaultBlockState().setValue(GridDisplayBlock.FACING, Direction.NORTH));
        }
        h.runAfterDelay(2, () -> {
            DisplayBlockEntity any = (DisplayBlockEntity) h.getBlockEntity(new BlockPos(3, 1, 3));
            DisplayBlockEntity master = (DisplayBlockEntity) h.getLevel().getBlockEntity(any.masterPos());
            h.assertTrue(master != null && master.isMaster(), "no master");
            h.assertTrue(master.width() == 3 && master.height() == 2, "size " + master.width() + "x" + master.height());
            h.assertTrue(any.masterPos().equals(h.absolutePos(new BlockPos(4, 2, 3))), "master should be top-left seen from north: " + any.masterPos());
            BlockState mid = h.getBlockState(new BlockPos(3, 1, 3));
            h.assertTrue(mid.getValue(GridDisplayBlock.UP) && mid.getValue(GridDisplayBlock.LEFT) && mid.getValue(GridDisplayBlock.RIGHT) && !mid.getValue(GridDisplayBlock.DOWN), "connections");
            h.destroyBlock(new BlockPos(4, 2, 3));
            DisplayBlockEntity after = (DisplayBlockEntity) h.getBlockEntity(new BlockPos(3, 1, 3));
            h.assertTrue(!after.masterPos().equals(h.absolutePos(new BlockPos(4, 2, 3))), "reform after break");
            h.succeed();
        });
    }

    /** Display settings survive growing the multiblock; saves from v0.1 load with sensible defaults. */
    @GameTest(template = T, timeoutTicks = 40)
    public static void displaySettingsPersist(GameTestHelper h) {
        BlockState d = ModRegistry.GRID_DISPLAY.get().defaultBlockState().setValue(GridDisplayBlock.FACING, Direction.NORTH);
        h.setBlock(new BlockPos(2, 1, 3), d);
        h.setBlock(new BlockPos(3, 1, 3), d);
        DisplaySettings cfg = DisplaySettings.DEFAULT.withView(DisplayView.STATUS_BOARD.ordinal()).withMetric(DisplayMetric.FILL.ordinal())
                .withHeader(DisplaySettings.HEADER_OFF).withInterval(20).withCarousel(DisplaySettings.bit(DisplayView.ALERTS) | DisplaySettings.bit(DisplayView.TANK));
        h.runAfterDelay(2, () -> {
            DisplayBlockEntity any = (DisplayBlockEntity) h.getBlockEntity(new BlockPos(2, 1, 3));
            ((DisplayBlockEntity) h.getLevel().getBlockEntity(any.masterPos())).configure(cfg);
            h.setBlock(new BlockPos(4, 1, 3), d);
        });
        h.runAfterDelay(4, () -> {
            DisplayBlockEntity any = (DisplayBlockEntity) h.getBlockEntity(new BlockPos(2, 1, 3));
            DisplayBlockEntity master = (DisplayBlockEntity) h.getLevel().getBlockEntity(any.masterPos());
            h.assertTrue(master.width() == 3, "width " + master.width());
            h.assertTrue(master.settings().equals(cfg), "settings lost: " + master.settings());
            CompoundTag old = new CompoundTag();
            old.putInt("view", DisplayView.MAP.ordinal());
            old.putLong("focus", 7);
            old.putInt("range", 2);
            DisplaySettings legacy = DisplaySettings.load(old);
            h.assertTrue(legacy.displayView() == DisplayView.MAP && legacy.focus() == 7 && legacy.range() == 2, "legacy fields");
            h.assertTrue(legacy.displayMetric() == DisplayMetric.NET && legacy.header() == DisplaySettings.HEADER_AUTO, "legacy defaults");
            h.assertTrue(legacy.carousel() == DisplaySettings.DEFAULT_CAROUSEL && legacy.interval() == 10, "legacy carousel");
            CompoundTag tag = new CompoundTag();
            cfg.save(tag);
            h.assertTrue(DisplaySettings.load(tag).equals(cfg), "nbt round trip");
            h.succeed();
        });
    }

    /** A display in top-consumer mode receives a short, sorted device list. */
    @GameTest(template = T, timeoutTicks = 200)
    public static void displayTopConsumers(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 1).rate = 600;
        line(h, 2, 12, 1, 1);
        for (int i = 0; i < 10; i++) {
            h.setBlock(new BlockPos(2 + i, 1, 2), TestBlocks.CONSUMER.get());
            te(h, 2 + i, 1, 2).rate = 10 + i * 10;
        }
        h.setBlock(new BlockPos(6, 2, 1), ModRegistry.GRID_MONITOR.get());
        h.setBlock(new BlockPos(6, 1, 6), ModRegistry.GRID_DISPLAY.get().defaultBlockState().setValue(GridDisplayBlock.FACING, Direction.NORTH));
        h.runAfterDelay(2, () -> {
            DisplayBlockEntity disp = (DisplayBlockEntity) h.getBlockEntity(new BlockPos(6, 1, 6));
            disp.setLink(GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(6, 2, 1))));
            disp.configure(DisplaySettings.DEFAULT.withView(DisplayView.TOP_CONSUMERS.ordinal()));
        });
        h.succeedWhen(() -> {
            DisplayBlockEntity disp = (DisplayBlockEntity) h.getBlockEntity(new BlockPos(6, 1, 6));
            GridSnapshot s = disp.snapshot();
            h.assertTrue(s != null && s.devices.size() == 8, "devices " + (s == null ? "null" : s.devices.size()));
            for (int i = 1; i < s.devices.size(); i++) h.assertTrue(s.devices.get(i - 1).in() >= s.devices.get(i).in(), "not sorted");
            h.assertTrue(s.devices.get(0).in() > 50, "top consumer rate " + s.devices.get(0).in());
        });
    }
}
