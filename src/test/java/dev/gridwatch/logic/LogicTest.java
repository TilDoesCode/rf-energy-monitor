package dev.gridwatch.logic;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LogicTest {
    @Test
    void timeWindowsWrapMidnight() {
        assertTrue(ScheduleRule.inWindow(23 * 60, 22 * 60, 6 * 60));
        assertTrue(ScheduleRule.inWindow(60, 22 * 60, 6 * 60));
        assertFalse(ScheduleRule.inWindow(12 * 60, 22 * 60, 6 * 60));
        assertTrue(ScheduleRule.inWindow(12 * 60, 8 * 60, 18 * 60));
        assertFalse(ScheduleRule.inWindow(18 * 60, 8 * 60, 18 * 60));
    }

    @Test
    void gameTimeMapsToClock() {
        assertEquals(6 * 60, ScheduleRule.gameMinute(0));
        assertEquals(18 * 60, ScheduleRule.gameMinute(12000));
        assertEquals(0, ScheduleRule.gameMinute(18000));
        assertEquals("06:00", ScheduleRule.formatMinute(ScheduleRule.gameMinute(24000)));
    }

    @Test
    void rulesEvaluate() {
        assertTrue(ScheduleRule.ALWAYS.evaluate(0, 0, 0, Double.NaN));
        assertFalse(new ScheduleRule(ScheduleRule.Mode.NEVER, 0, 0, true).evaluate(0, 0, 0, 0));
        ScheduleRule rs = new ScheduleRule(ScheduleRule.Mode.REDSTONE, 0, 0, false);
        assertTrue(rs.evaluate(5, 0, 0, 0));
        assertFalse(rs.evaluate(0, 0, 0, 0));
        assertTrue(new ScheduleRule(ScheduleRule.Mode.REDSTONE, 0, 0, true).evaluate(0, 0, 0, 0));
        ScheduleRule above = new ScheduleRule(ScheduleRule.Mode.STORAGE_ABOVE, 50, 0, false);
        assertTrue(above.evaluate(0, 0, 0, 60));
        assertFalse(above.evaluate(0, 0, 0, 40));
        assertFalse(above.evaluate(0, 0, 0, Double.NaN));
        ScheduleRule real = new ScheduleRule(ScheduleRule.Mode.REAL_TIME, 8 * 60, 17 * 60, false);
        assertTrue(real.evaluate(0, 0, 9 * 60, 0));
        assertFalse(real.evaluate(0, 0, 20 * 60, 0));
    }

    @Test
    void storageSheddingWithHysteresis() {
        LoadShedder s = new LoadShedder();
        int[] t = {0, 5, 15, 25, 40};
        assertEquals(LoadShedder.NONE_SHED, s.update(t, 10, 80, 0, 0));
        assertEquals(4, s.update(t, 10, 39, 0, 0));
        assertEquals(3, s.update(t, 10, 20, 0, 0));
        assertEquals(1, s.update(t, 10, 1, 0, 0));
        assertEquals(1, s.update(t, 10, 0, 0, 0), "level 0 is never shed with threshold 0");
        assertEquals(1, s.update(t, 10, 10, 0, 0), "hysteresis keeps level 1 off until > 15");
        assertEquals(2, s.update(t, 10, 16, 0, 0));
        assertEquals(4, s.update(t, 10, 45, 0, 0));
        assertEquals(LoadShedder.NONE_SHED, s.update(t, 10, 51, 0, 0));
    }

    @Test
    void balanceSheddingStepsDownAndRecovers() {
        LoadShedder s = new LoadShedder();
        int[] t = {0, 5, 15, 25, 40};
        int from = LoadShedder.NONE_SHED;
        for (int i = 0; i < 3; i++) from = s.update(t, 10, Double.NaN, 100, 150);
        assertEquals(4, from);
        for (int i = 0; i < 8; i++) from = s.update(t, 10, Double.NaN, 100, 140);
        assertEquals(3, from, "keeps shedding while deficit persists");
        for (int i = 0; i < 30; i++) from = s.update(t, 10, Double.NaN, 200, 50);
        assertEquals(LoadShedder.NONE_SHED, from, "restores when production covers the old load");
    }

    @Test
    void rectanglesPartitionDeterministically() {
        Set<Long> cells = new HashSet<>();
        for (int u = 0; u < 3; u++) for (int v = 0; v < 2; v++) cells.add(RectFormation.key(u, v));
        Map<Long, RectFormation.Rect> r = RectFormation.partition(cells, 16);
        RectFormation.Rect rect = r.get(RectFormation.key(1, 1));
        assertEquals(3, rect.width());
        assertEquals(2, rect.height());
        assertEquals(RectFormation.key(0, 1), rect.masterKey());
        cells.add(RectFormation.key(5, 0));
        cells.add(RectFormation.key(0, 2));
        r = RectFormation.partition(cells, 16);
        assertEquals(8, r.size());
        assertEquals(1, r.get(RectFormation.key(5, 0)).width());
        r.values().forEach(x -> assertTrue(x.width() * x.height() >= 1));
    }

    @Test
    void rectanglesRespectMaxSize() {
        Set<Long> cells = new HashSet<>();
        for (int u = 0; u < 5; u++) cells.add(RectFormation.key(u, 0));
        Map<Long, RectFormation.Rect> r = RectFormation.partition(cells, 2);
        assertEquals(2, r.get(RectFormation.key(0, 0)).width());
        assertEquals(1, r.get(RectFormation.key(4, 0)).width());
    }

    @Test
    void heuristicsClassifyCommonModBlocks() {
        assertEquals(Role.CABLE, RoleHeuristics.classify("basic_universal_cable", true, false, 8000, 0, 0));
        assertEquals(Role.CABLE, RoleHeuristics.classify("energy_pipe", true, true, 0, 0, 0));
        assertEquals(Role.CABLE, RoleHeuristics.classify("energy_duct", true, true, 0, 0, 0));
        assertEquals(Role.STORAGE, RoleHeuristics.classify("energy_cell_niotic", true, true, 5_000_000, 0, 0));
        assertEquals(Role.STORAGE, RoleHeuristics.classify("ultimate_energy_cube", true, true, 256_000_000, 0, 0));
        assertEquals(Role.PRODUCER, RoleHeuristics.classify("solar_panel_blazing", false, true, 100_000, 0, 0));
        assertEquals(Role.PRODUCER, RoleHeuristics.classify("heat_generator", false, true, 100, 0, 0));
        assertEquals(Role.CONSUMER, RoleHeuristics.classify("enrichment_chamber", true, false, 20000, 0, 0));
        assertEquals(Role.WIRELESS, RoleHeuristics.classify("flux_point", true, true, 0, 0, 0));
        assertEquals(Role.PRODUCER, RoleHeuristics.classify("mystery_machine", true, true, 1000, 0, 50_000), "observed output wins");
        assertEquals(Role.CONSUMER, RoleHeuristics.classify("mystery_machine", true, true, 1000, 0, 0));
    }

    @Test
    void historyAggregatesTiers() {
        MetricHistory h = new MetricHistory();
        for (int i = 0; i < 20; i++) h.add(i < 10 ? 10 : 20);
        assertEquals(20, h.get(HistoryRange.MINUTES_5).length);
        float[] hour = h.get(HistoryRange.HOUR_1);
        assertEquals(2, hour.length);
        assertEquals(10f, hour[0], 1e-4);
        assertEquals(20f, hour[1], 1e-4);
        assertEquals(0, h.get(HistoryRange.HOURS_24).length);
        RingBuffer rb = new RingBuffer(3);
        for (int i = 1; i <= 5; i++) rb.push(i);
        assertArrayEquals(new float[]{3, 4, 5}, rb.toArray());
    }

    @Test
    void unitsAreCompact() {
        assertEquals("950", Units.compact(950));
        assertEquals("1.50k", Units.compact(1500));
        assertEquals("25.0M", Units.compact(25_000_000));
        assertEquals("12.5", Units.compact(12.5));
    }

    @Test
    void unitsParseUserInput() {
        assertEquals(820, Units.parse("820"), 1e-9);
        assertEquals(1200, Units.parse("1.2k"), 1e-9);
        assertEquals(1200, Units.parse("1,2 k"), 1e-9);
        assertEquals(5_000_000, Units.parse("5M"), 1e-9);
        assertEquals(300, Units.parse("300 FE/t"), 1e-9);
        assertEquals(40, Units.parse("40rf/t"), 1e-9);
        assertEquals(0, Units.parse("0"), 1e-9);
        assertEquals(-1, Units.parse(""), 1e-9);
        assertEquals(-1, Units.parse("abc"), 1e-9);
        assertEquals(-1, Units.parse("-5"), 1e-9);
        assertEquals(-1, Units.parse("k"), 1e-9);
    }

    @Test
    void demandStatsWindowAndEncoding() {
        DemandStats d = new DemandStats();
        assertEquals(-1, d.average(), 1e-6);
        assertEquals(-1, d.max(), 1e-6);
        for (int i = 0; i < 10; i++) d.add(i < 5 ? 100 : 300);
        assertEquals(200, d.average(), 1e-4);
        assertEquals(300, d.max(), 1e-4);
        d.add(-50);
        assertEquals(2000f / 11, d.average(), 1e-3);
        DemandStats copy = DemandStats.decode(d.encode());
        assertEquals(d.average(), copy.average(), 1e-6);
        assertEquals(d.max(), copy.max(), 1e-6);
        assertEquals(d.samples(), copy.samples());
        for (int i = 0; i < DemandStats.SAMPLES_PER_BUCKET * DemandStats.BUCKETS; i++) d.add(10);
        assertEquals(10, d.average(), 1e-4, "the old peak must leave the 24 h window");
        assertEquals(10, d.max(), 1e-4);
        assertEquals(-1, DemandStats.decode(new int[]{1, 2, 3}).average(), 1e-6);
    }

    @Test
    void capacityShedderShedsByLevelHoldsAndRestores() {
        CapacityShedder c = new CapacityShedder();
        int[] t = {0, 100, 95, 90, 80};
        double[] cap = {300, 300, 300, 300, 300};
        double[] demand = {50, 100, 150, 200, 350};
        assertEquals(4, c.update(t, 10, demand, cap, 0), "350 > 80 % of 300 sheds level 4");
        demand = new double[]{50, 100, 150, 280, 430};
        assertEquals(3, c.update(t, 10, demand, cap, 5), "280 > 90 % of 300 sheds level 3 at once");
        demand = new double[]{50, 100, 150, 200, 350};
        assertEquals(3, c.update(t, 10, demand, cap, 20), "no restore before the hold time");
        assertEquals(4, c.update(t, 10, demand, cap, 40), "level 3 back: 200 <= 80 % of 300");
        assertEquals(4, c.update(t, 10, demand, cap, 200), "level 4 stays off while its demand does not fit");
        demand = new double[]{50, 100, 150, 200, 215};
        assertEquals(4, c.update(t, 10, demand, cap, 300), "215 is below 80 % but above 80 - 10 % hysteresis");
        demand = new double[]{50, 100, 150, 200, 205};
        assertEquals(LoadShedder.NONE_SHED, c.update(t, 10, demand, cap, 400));
        double[] none = {0, 0, 0, 0, 0};
        assertEquals(LoadShedder.NONE_SHED, c.update(t, 10, new double[]{0, 0, 0, 0, 900}, none, 500), "unknown capacity never sheds");
        double[] growing = {300, 300, 300, 800, 800};
        c.reset();
        assertEquals(LoadShedder.NONE_SHED, c.update(t, 10, new double[]{50, 100, 150, 500, 600}, growing, 0),
                "a subnet's own generators count once it runs");
        assertEquals(LoadShedder.NONE_SHED, c.update(new int[]{0, 0, 0, 0, 0}, 10, new double[]{900, 900, 900, 900, 900}, cap, 0), "all levels disabled");
    }
}
