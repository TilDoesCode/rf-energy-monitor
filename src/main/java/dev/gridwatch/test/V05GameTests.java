package dev.gridwatch.test;

import dev.gridwatch.GridWatch;
import dev.gridwatch.data.DisplaySettings;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.grid.XrayScanner;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.Map;

import static dev.gridwatch.test.GridWatchGameTests.line;
import static dev.gridwatch.test.GridWatchGameTests.partition;
import static dev.gridwatch.test.GridWatchGameTests.te;
import static dev.gridwatch.test.MultiRouteGameTests.edit;

/** v0.5: whole-grid pseudo segment and the analyzer's X-ray scan. */
@GameTestHolder(GridWatch.MODID)
@PrefixGameTestTemplate(false)
public class V05GameTests {
    private static final String T = "empty16";

    /** Main grid with generator, subnet with consumer: whole grid sums own values, internal transfer, history and devices. */
    @GameTest(template = T, timeoutTicks = 400)
    public static void wholeGridSumsAllNetworks(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 1).rate = 300;
        line(h, 2, 4, 1, 1);
        h.setBlock(new BlockPos(3, 2, 1), ModRegistry.GRID_MONITOR.get());
        h.setBlock(new BlockPos(3, 1, 2), TestBlocks.CONSUMER.get());
        te(h, 3, 1, 2).rate = 40;
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 7, 1, 1);
        h.setBlock(new BlockPos(8, 1, 1), TestBlocks.CONSUMER.get());
        h.setBlock(new BlockPos(7, 1, 2), TestBlocks.BATTERY.get());
        edit(h, 5, 1, 1, "Ovens", 2, true);
        h.runAfterDelay(160, () -> {
            GridSnapshot s = GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 1))).snapshot(SegmentStat.ALL_ID, 0, true);
            SegmentStat all = s.focus(), root = s.root();
            SegmentStat ovens = null;
            for (SegmentStat st : s.segments) if (st.name.equals("Ovens")) ovens = st;
            h.assertTrue(s.focusId == SegmentStat.ALL_ID && all.isAll(), "focus is not the whole grid");
            h.assertTrue(ovens != null, "subnet missing");
            GridWatch.LOG.info("[GridWatch-IT] whole grid: prod={} cons={} moved={} stored={}/{} | root cons={} ovens cons={} | history {} pts | devices {}",
                    all.production, all.consumption, all.flowIn, all.stored, all.capacity, root.consumption, ovens.consumption, s.production.length, s.devices.size());
            h.assertTrue(Math.abs(all.consumption - (root.consumption + ovens.consumption)) < 0.01f, "whole consumption is not the sum");
            h.assertTrue(all.consumption > root.consumption + 10, "subnet consumption missing in the whole grid");
            h.assertTrue(Math.abs(all.flowIn - ovens.flowIn) < 0.01f && all.flowIn > 50, "internal transfer " + all.flowIn);
            h.assertTrue(Math.abs(all.net() - (all.production - all.consumption)) < 0.01f, "whole net must ignore internal transfer");
            h.assertTrue(all.consumers == root.consumers + ovens.consumers && all.storages == 1 && all.capacity == root.capacity + ovens.capacity, "counts");
            h.assertTrue(s.production.length > 3 && s.consumption[s.consumption.length - 1] > root.consumption + 10, "whole history");
            h.assertTrue(s.devices.size() >= 4, "device list must cover all networks: " + s.devices.size());
            GridSnapshot r = GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 1))).snapshot(0, 0, false);
            h.assertTrue(r.focusId == 0 && r.focus().consumption < all.consumption, "main grid focus still works");
            h.succeed();
        });
    }

    /** Old display saves with focus "main grid" are read as the whole grid; new saves keep their choice. */
    @GameTest(template = T)
    public static void displayFocusMigration(GameTestHelper h) {
        CompoundTag old = new CompoundTag();
        old.putInt("view", 6);
        old.putLong("focus", 0);
        h.assertTrue(DisplaySettings.load(old).focus() == SegmentStat.ALL_ID, "old main-grid focus not migrated");
        CompoundTag fresh = new CompoundTag();
        DisplaySettings.DEFAULT.withFocus(0).save(fresh);
        h.assertTrue(DisplaySettings.load(fresh).focus() == 0, "explicit main-grid focus lost");
        h.assertTrue(DisplaySettings.DEFAULT.focus() == SegmentStat.ALL_ID, "default focus");
        h.succeed();
    }

    /** X-ray scan: cables, devices and partitions with network colour, roles, off flag and radius limit. */
    @GameTest(template = T, timeoutTicks = 300)
    public static void xrayScanTagsNetworks(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        line(h, 2, 4, 1, 1);
        h.setBlock(new BlockPos(3, 2, 1), ModRegistry.GRID_MONITOR.get());
        partition(h, 5, 1, 1, Direction.Axis.X);
        line(h, 6, 7, 1, 1);
        h.setBlock(new BlockPos(8, 1, 1), TestBlocks.CONSUMER.get());
        h.setBlock(new BlockPos(7, 1, 2), TestBlocks.BATTERY.get());
        edit(h, 5, 1, 1, "Lab", 2, true);
        h.setBlock(new BlockPos(12, 1, 12), TestBlocks.CABLE.get());
        h.setBlock(new BlockPos(13, 1, 12), TestBlocks.GENERATOR.get());
        h.runAfterDelay(60, () -> {
            BlockPos center = h.absolutePos(new BlockPos(5, 1, 1));
            XrayScanner.Result r = XrayScanner.scan(h.getLevel(), center, 12, 3000);
            Map<BlockPos, XrayScanner.Entry> at = new HashMap<>();
            for (XrayScanner.Entry e : r.entries()) at.put(e.pos(), e);
            XrayScanner.Entry rootCable = at.get(h.absolutePos(new BlockPos(3, 1, 1))), labCable = at.get(h.absolutePos(new BlockPos(6, 1, 1)));
            XrayScanner.Entry gen = at.get(h.absolutePos(new BlockPos(1, 1, 1))), cons = at.get(h.absolutePos(new BlockPos(8, 1, 1)));
            XrayScanner.Entry bat = at.get(h.absolutePos(new BlockPos(7, 1, 2))), part = at.get(h.absolutePos(new BlockPos(5, 1, 1)));
            XrayScanner.Entry loose = at.get(h.absolutePos(new BlockPos(12, 1, 12)));
            GridWatch.LOG.info("[GridWatch-IT] xray: {} entries, nets {}", r.entries().size(), r.nets());
            h.assertTrue(rootCable != null && rootCable.kind() == XrayScanner.CABLE, "main-grid cable");
            h.assertTrue(labCable != null && labCable.kind() == XrayScanner.CABLE, "lab cable");
            h.assertTrue(gen != null && gen.kind() == XrayScanner.PRODUCER && cons != null && cons.kind() == XrayScanner.CONSUMER
                    && bat != null && bat.kind() == XrayScanner.STORAGE, "roles");
            h.assertTrue(part != null && part.kind() == XrayScanner.PARTITION && part.net() == labCable.net(), "partition takes the colour of the subnet it feeds");
            XrayScanner.Net rootNet = r.nets().get(rootCable.net()), labNet = r.nets().get(labCable.net());
            h.assertTrue(rootCable.net() != labCable.net() && rootNet.color() == XrayScanner.ROOT_COLOR, "networks not separated");
            h.assertTrue(labNet.name().equals("Lab") && labNet.color() == ((dev.gridwatch.block.entity.PartitionBlockEntity) h.getBlockEntity(new BlockPos(5, 1, 1))).color(), "lab colour/name");
            h.assertTrue(at.get(h.absolutePos(new BlockPos(3, 2, 1))) != null, "monitor marked");
            h.assertTrue(loose == null || r.nets().get(loose.net()).untracked(), "unmonitored block must be grey");
            h.assertTrue(at.get(h.absolutePos(new BlockPos(13, 1, 12))) == null, "outside the radius");
            edit(h, 5, 1, 1, "Lab", 2, false);
            h.runAfterDelay(30, () -> {
                XrayScanner.Result r2 = XrayScanner.scan(h.getLevel(), center, 12, 3000);
                for (XrayScanner.Entry e : r2.entries()) {
                    if (e.pos().equals(h.absolutePos(new BlockPos(6, 1, 1)))) {
                        h.assertTrue((e.flags() & XrayScanner.FLAG_OFF) != 0 && r2.nets().get(e.net()).off(), "switched-off subnet not flagged");
                        h.succeed();
                        return;
                    }
                }
                h.fail("lab cable missing after switching off");
            });
        });
    }
}
