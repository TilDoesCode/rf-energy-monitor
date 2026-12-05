package dev.gridwatch.client.view;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class MapLayoutTest {
    private static List<MapLayout.Node> randomTree(Random r, int n, int maxDepth) {
        List<MapLayout.Node> nodes = new ArrayList<>();
        List<long[]> pool = new ArrayList<>();
        nodes.add(new MapLayout.Node(0, Long.MIN_VALUE));
        pool.add(new long[]{0, 0});
        for (int i = 1; i <= n; i++) {
            long[] parent = pool.get(r.nextInt(pool.size()));
            nodes.add(new MapLayout.Node(i, parent[0]));
            if (parent[1] + 1 < maxDepth) pool.add(new long[]{i, parent[1] + 1});
        }
        return dfs(nodes);
    }

    private static List<MapLayout.Node> dfs(List<MapLayout.Node> nodes) {
        List<MapLayout.Node> out = new ArrayList<>();
        add(nodes, nodes.get(0), out);
        return out;
    }

    private static void add(List<MapLayout.Node> all, MapLayout.Node n, List<MapLayout.Node> out) {
        out.add(n);
        for (MapLayout.Node c : all) if (c.parent() == n.id()) add(all, c, out);
    }

    @Test
    void cardsNeverOverlapAndTracesConnectEdges() {
        Random r = new Random(7);
        for (MapLayout.Dims v : new MapLayout.Dims[]{MapLayout.FULL, MapLayout.COMPACT, MapLayout.TINY}) {
            for (int trial = 0; trial < 400; trial++) {
                List<MapLayout.Node> nodes = randomTree(r, 1 + r.nextInt(24), 3);
                MapLayout l = MapLayout.compute(nodes, v, trial % 2 == 1);
                assertEquals(nodes.size(), l.rects.size());
                List<MapLayout.Rect> rects = new ArrayList<>(l.rects.values());
                for (int i = 0; i < rects.size(); i++)
                    for (int j = i + 1; j < rects.size(); j++) assertFalse(rects.get(i).overlaps(rects.get(j)), "overlap in " + v + " trial " + trial);
                assertEquals(nodes.size() - 1, l.traces.size());
                for (MapLayout.Trace t : l.traces) {
                    MapLayout.Rect child = l.rects.get(t.child());
                    float[] p = t.pts();
                    float endX = p[p.length - 2], endY = p[p.length - 1];
                    assertEquals(t.side() > 0 ? child.x() : child.x() + child.w(), endX, 0.01f);
                    assertEquals(child.cy(), endY, 0.01f);
                }
            }
        }
    }

    @Test
    void sidesAreBalancedAndCoreCentred() {
        List<MapLayout.Node> nodes = new ArrayList<>();
        nodes.add(new MapLayout.Node(0, Long.MIN_VALUE));
        for (int i = 1; i <= 8; i++) nodes.add(new MapLayout.Node(i, 0));
        MapLayout l = MapLayout.compute(nodes, MapLayout.FULL, false);
        long right = l.sides.values().stream().filter(s -> s > 0).count();
        assertEquals(4, right);
        MapLayout.Rect core = l.rects.get(0L);
        assertEquals(0, core.cx(), 0.01f);
        assertEquals(0, core.cy(), 0.01f);
        assertEquals(-l.minY, l.maxY, 0.01f);
    }

    @Test
    void nestedSubnetsGoFurtherOut() {
        List<MapLayout.Node> nodes = List.of(new MapLayout.Node(0, Long.MIN_VALUE), new MapLayout.Node(1, 0), new MapLayout.Node(2, 1), new MapLayout.Node(3, 2));
        MapLayout l = MapLayout.compute(nodes, MapLayout.FULL, false);
        assertEquals(3, l.maxDepth);
        assertTrue(l.rects.get(2L).x() > l.rects.get(1L).x() + l.rects.get(1L).w());
        assertTrue(l.rects.get(3L).x() > l.rects.get(2L).x() + l.rects.get(2L).w());
    }

    @Test
    void stackedPutsChildrenBelowTheirParent() {
        List<MapLayout.Node> nodes = List.of(new MapLayout.Node(0, Long.MIN_VALUE), new MapLayout.Node(1, 0), new MapLayout.Node(2, 1), new MapLayout.Node(3, 1));
        MapLayout l = MapLayout.compute(nodes, MapLayout.FULL, true);
        MapLayout.Rect p = l.rects.get(1L), a = l.rects.get(2L), b = l.rects.get(3L);
        assertTrue(a.y() >= p.y() + p.h() && b.y() >= a.y() + a.h());
        assertTrue(a.x() > p.x() && a.x() < p.x() + p.w());
        assertTrue(l.width() < MapLayout.compute(nodes, MapLayout.FULL, false).width());
    }
}
