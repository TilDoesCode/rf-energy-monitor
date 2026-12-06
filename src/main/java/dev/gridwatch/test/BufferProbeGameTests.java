package dev.gridwatch.test;

import dev.gridwatch.GridWatch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.gridwatch.test.GridWatchGameTests.te;
import static dev.gridwatch.test.MixedModGameTests.mods;
import static dev.gridwatch.test.MixedModGameTests.set;

/** Diagnostics: how real mods report buffers of cables and generators (shared network buffer or per block). */
@GameTestHolder(GridWatch.MODID)
@PrefixGameTestTemplate(false)
public class BufferProbeGameTests {
    @GameTest(template = "empty16", timeoutTicks = 200)
    public static void bufferProbe(GameTestHelper h) {
        if (!mods("mekanism", "mekanismgenerators", "powah", "cyclic")) {
            h.succeed();
            return;
        }
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        te(h, 1, 1, 1).rate = 50;
        for (int x = 2; x <= 7; x++) set(h, x, 1, 1, "mekanism:basic_universal_cable");
        set(h, 4, 1, 3, "mekanism:advanced_universal_cable");
        for (int x = 2; x <= 5; x++) set(h, x, 1, 5, "cyclic:energy_pipe");
        h.setBlock(new BlockPos(1, 1, 5), TestBlocks.GENERATOR.get());
        set(h, 8, 1, 8, "mekanismgenerators:heat_generator");
        set(h, 10, 1, 8, "powah:furnator_starter");
        set(h, 12, 1, 8, "mekanism:enrichment_chamber");
        h.runAfterDelay(120, () -> {
            StringBuilder sb = new StringBuilder("[GridWatch-IT] buffer probe:");
            int[][] pts = {{2, 1, 1}, {3, 1, 1}, {5, 1, 1}, {7, 1, 1}, {4, 1, 3}, {2, 1, 5}, {5, 1, 5}, {8, 1, 8}, {10, 1, 8}, {12, 1, 8}};
            for (int[] p : pts) {
                BlockPos rel = new BlockPos(p[0], p[1], p[2]);
                IEnergyStorage cap = h.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, h.absolutePos(rel), (Direction) null);
                if (cap == null) cap = h.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, h.absolutePos(rel), Direction.UP);
                sb.append("\n    ").append(rel.toShortString()).append(' ').append(h.getBlockState(rel).getBlock().getDescriptionId())
                        .append(cap == null ? " no cap" : " stored=" + cap.getEnergyStored() + " cap=" + cap.getMaxEnergyStored() + " canExtract=" + cap.canExtract());
            }
            GridWatch.LOG.info(sb.toString());
            h.succeed();
        });
    }
}
