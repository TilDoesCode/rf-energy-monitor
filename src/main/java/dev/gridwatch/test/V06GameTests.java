package dev.gridwatch.test;

import dev.gridwatch.GridWatch;
import dev.gridwatch.data.DeviceSort;
import dev.gridwatch.data.DeviceStat;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.energy.GeneratorCapacity;
import dev.gridwatch.grid.DeviceNode;
import dev.gridwatch.grid.GridInstance;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.logic.Role;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.gridwatch.test.GridWatchGameTests.line;
import static dev.gridwatch.test.GridWatchGameTests.te;
import static dev.gridwatch.test.MixedModGameTests.mods;
import static dev.gridwatch.test.MixedModGameTests.set;

/** v0.6: generator capacity (measured, from mod, entered), persistence and server-side device sorting. */
@GameTestHolder(GridWatch.MODID)
@PrefixGameTestTemplate(false)
public class V06GameTests {
    private static final String T = "empty16";

    static GridInstance grid(GameTestHelper h, int x, int y, int z) {
        return GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(x, y, z)));
    }

    static DeviceNode node(GameTestHelper h, GridInstance g, int x, int y, int z) {
        return g.topology().nodes.get(GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(x, y, z))));
    }

    /** A generator emptying a full buffer pushes far more than it generates; the measured peak must still be its generation. */
    @GameTest(template = T, timeoutTicks = 300)
    public static void measuredPeakIgnoresBufferDrain(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 1).rate = 50;
        te(h, 1, 1, 1).setEnergy(10_000);
        line(h, 2, 6, 1, 1);
        h.setBlock(new BlockPos(7, 1, 1), TestBlocks.CONSUMER.get());
        te(h, 7, 1, 1).rate = 400;
        h.setBlock(new BlockPos(4, 2, 1), ModRegistry.GRID_MONITOR.get());
        h.runAfterDelay(160, () -> {
            GridInstance g = grid(h, 4, 2, 1);
            DeviceNode gen = node(h, g, 1, 1, 1);
            long out = gen.totalOut;
            GridWatch.LOG.info("[GridWatch-IT] buffer drain: pushed {} FE in total, measured peak {} FE/t, source {}", out, gen.peak, gen.capSource);
            h.assertTrue(out > 10_000, "generator should have emptied its buffer: " + out);
            h.assertTrue(gen.peak > 40 && gen.peak < 65, "peak must be the generation (50), not the drain rate: " + gen.peak);
            h.assertTrue(gen.capSource == GeneratorCapacity.SRC_MEASURED, "source " + gen.capSource);
            SegmentStat root = g.snapshot(SegmentStat.ALL_ID, 0, false).root();
            h.assertTrue(Math.abs(root.genRate - gen.peak) < 0.01f && root.capSources[GeneratorCapacity.SRC_MEASURED] == 1, "segment sum " + root.genRate);
            h.succeed();
        });
    }

    /** An entered value wins, survives saving/loading, can be cleared again, and is dropped when the block is replaced. */
    @GameTest(template = T, timeoutTicks = 400)
    public static void enteredCapacityWinsAndPersists(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 1).rate = 80;
        line(h, 2, 4, 1, 1);
        h.setBlock(new BlockPos(5, 1, 1), TestBlocks.CONSUMER.get());
        te(h, 5, 1, 1).rate = 300;
        h.setBlock(new BlockPos(3, 2, 1), ModRegistry.GRID_MONITOR.get());
        GlobalPos gp = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(1, 1, 1)));
        String id = "gridwatch:test_generator";
        GeneratorCapacity caps = GeneratorCapacity.get(h.getLevel().getServer());
        h.runAfterDelay(80, () -> {
            caps.setManual(gp, id, 1200);
            h.runAfterDelay(30, () -> {
                GridInstance g = grid(h, 3, 2, 1);
                DeviceNode gen = node(h, g, 1, 1, 1);
                h.assertTrue(gen.capSource == GeneratorCapacity.SRC_MANUAL && gen.genCapacity == 1200, "entered value not used: " + gen.genCapacity);
                h.assertTrue(gen.peak > 70 && gen.peak < 90, "measurement keeps running underneath: " + gen.peak);
                GridSnapshot snap = g.snapshot(SegmentStat.ALL_ID, 0, true);
                DeviceStat d = snap.devices.stream().filter(x -> Role.byId(x.role()) == Role.PRODUCER).findFirst().orElse(null);
                h.assertTrue(d != null && d.genCapacity() == 1200 && d.capSource() == GeneratorCapacity.SRC_MANUAL, "device list " + d);
                CompoundTag tag = caps.save(new CompoundTag(), h.getLevel().registryAccess());
                GeneratorCapacity loaded = GeneratorCapacity.load(tag, h.getLevel().registryAccess());
                h.assertTrue(loaded.manual(gp, id) == 1200 && Math.abs(loaded.peak(gp, id) - gen.peak) < 0.01f, "save/load lost data");
                h.assertTrue(loaded.manual(gp, "minecraft:stone") < 0 && loaded.manual(gp, id) < 0, "replaced block must drop the entry");
                caps.setManual(gp, id, -1);
                h.runAfterDelay(30, () -> {
                    DeviceNode n = node(h, grid(h, 3, 2, 1), 1, 1, 1);
                    h.assertTrue(n.capSource == GeneratorCapacity.SRC_MEASURED, "clearing should fall back to the measurement: " + n.capSource);
                    h.setBlock(new BlockPos(1, 1, 1), TestBlocks.CONSUMER.get());
                    h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
                    h.assertTrue(caps.manual(gp, "gridwatch:test_consumer") < 0 && caps.peak(gp, id) == 0, "entry survived block replacement");
                    h.succeed();
                });
            });
        });
    }

    /** The server orders the device list by the requested column before cutting it. */
    @GameTest(template = T, timeoutTicks = 300)
    public static void deviceListSortedOnServer(GameTestHelper h) {
        int[] rates = {30, 90, 60};
        for (int i = 0; i < 3; i++) {
            h.setBlock(new BlockPos(1, 1, 1 + i * 2), TestBlocks.GENERATOR.get());
            te(h, 1, 1, 1 + i * 2).rate = rates[i];
            for (int z = 1 + i * 2; z <= 2 + i * 2; z++) h.setBlock(new BlockPos(2, 1, z), TestBlocks.CABLE.get());
        }
        line(h, 3, 5, 1, 1);
        h.setBlock(new BlockPos(6, 1, 1), TestBlocks.CONSUMER.get());
        te(h, 6, 1, 1).rate = 1000;
        h.setBlock(new BlockPos(4, 2, 1), ModRegistry.GRID_MONITOR.get());
        h.runAfterDelay(140, () -> {
            GridInstance g = grid(h, 4, 2, 1);
            GridSnapshot desc = g.snapshot(SegmentStat.ALL_ID, 0, true, DeviceSort.encode(DeviceSort.CAPACITY, true));
            GridSnapshot asc = g.snapshot(SegmentStat.ALL_ID, 0, true, DeviceSort.encode(DeviceSort.CAPACITY, false));
            DeviceStat first = desc.devices.get(0);
            GridWatch.LOG.info("[GridWatch-IT] sorted by capacity: {}", desc.devices.stream().map(d -> d.blockId() + "=" + d.genCapacity()).toList());
            h.assertTrue(first.genCapacity() > 80 && first.genCapacity() < 100, "highest capacity first: " + first.genCapacity());
            h.assertTrue(asc.devices.get(0).genCapacity() < 0, "ascending starts with devices without capacity");
            GridSnapshot byRole = g.snapshot(SegmentStat.ALL_ID, 0, true, DeviceSort.encode(DeviceSort.ROLE, true));
            h.assertTrue(Role.byId(byRole.devices.get(0).role()) != Role.PRODUCER, "role descending must not start with producers");
            h.succeed();
        });
    }

    /** Mekanism Generators and Powah report their nominal generation; Cyclic does not (measured instead). */
    @GameTest(template = T, timeoutTicks = 300)
    public static void modsReportNominalCapacity(GameTestHelper h) {
        if (!mods("mekanism", "mekanismgenerators", "powah", "cyclic")) {
            h.succeed();
            return;
        }
        h.getLevel().setDayTime(6000);
        for (int x = 1; x <= 9; x++) set(h, x, 1, 1, "mekanism:basic_universal_cable");
        set(h, 2, 2, 1, "mekanismgenerators:solar_generator");
        set(h, 4, 2, 1, "powah:solar_panel_starter");
        set(h, 6, 1, 2, "mekanismgenerators:heat_generator");
        set(h, 8, 1, 2, "cyclic:generator_fuel");
        h.setBlock(new BlockPos(5, 2, 1), ModRegistry.GRID_MONITOR.get());
        h.runAfterDelay(80, () -> {
            GridInstance g = grid(h, 5, 2, 1);
            DeviceNode mekSolar = node(h, g, 2, 2, 1), powah = node(h, g, 4, 2, 1), heat = node(h, g, 6, 1, 2), cyc = node(h, g, 8, 1, 2);
            GridWatch.LOG.info("[GridWatch-IT] nominal capacity: mekanism solar {} ({}), powah solar {} ({}), heat {} ({}), cyclic fuel {} ({})",
                    mekSolar == null ? null : mekSolar.nominal, mekSolar == null ? null : mekSolar.capSource, powah == null ? null : powah.nominal,
                    powah == null ? null : powah.capSource, heat == null ? null : heat.nominal, heat == null ? null : heat.capSource,
                    cyc == null ? null : cyc.nominal, cyc == null ? null : cyc.capSource);
            h.assertTrue(mekSolar != null && Math.abs(mekSolar.nominal - 20) < 0.01f && mekSolar.capSource == GeneratorCapacity.SRC_MOD,
                    "mekanism solar nominal " + (mekSolar == null ? null : mekSolar.nominal));
            h.assertTrue(powah != null && Math.abs(powah.nominal - 20) < 0.01f && powah.capSource == GeneratorCapacity.SRC_MOD, "powah nominal");
            h.assertTrue(heat != null && heat.nominal > 0 && heat.capSource == GeneratorCapacity.SRC_MOD, "heat nominal");
            h.assertTrue(cyc != null && cyc.nominal < 0 && cyc.capSource != GeneratorCapacity.SRC_MOD, "cyclic must not report a nominal value");
            GridWatch.LOG.info("[GridWatch-IT] cyclic fuel generator unfuelled: peak {} gen {} in {} out {} stored {}", cyc.peak, cyc.generation, cyc.rateIn, cyc.rateOut, cyc.stored);
            h.assertTrue(cyc.rateOut <= cyc.rateIn * 1.05f + 1, "pass-through must not be counted twice: in " + cyc.rateIn + " out " + cyc.rateOut);
            h.assertTrue(cyc.peak < 1, "an unfuelled generator that only passes energy through must not get a measured capacity: " + cyc.peak);
            h.succeed();
        });
    }
}
