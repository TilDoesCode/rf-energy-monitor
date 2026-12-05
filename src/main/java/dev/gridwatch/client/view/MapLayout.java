package dev.gridwatch.client.view;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Circuit-board layout: core chip in the middle, subnet cards in columns left and right, PCB traces between them. */
public final class MapLayout {
    public record Node(long id, long parent) {
    }

    public record Rect(float x, float y, float w, float h) {
        public float cx() {
            return x + w / 2;
        }

        public float cy() {
            return y + h / 2;
        }

        public boolean contains(float px, float py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }

        public boolean overlaps(Rect o) {
            return x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h;
        }
    }

    /** Polyline from the parent's pin to the child's edge; side is -1 (left) or 1 (right). */
    public record Trace(long child, long parent, float[] pts, int side, boolean fromBottom) {
    }

    public record Dims(float coreW, float coreH, float cardW, float cardH, float colGap, float nestGap, float vGap, float indent) {
    }

    public static final Dims FULL = new Dims(112, 78, 124, 50, 34, 24, 8, 14);
    public static final Dims COMPACT = new Dims(92, 56, 100, 26, 26, 18, 5, 11);
    public static final Dims TINY = new Dims(62, 36, 60, 14, 16, 10, 3, 8);

    public final Map<Long, Rect> rects = new LinkedHashMap<>();
    public final Map<Long, Integer> sides = new HashMap<>();
    public final List<Trace> traces = new ArrayList<>();
    public float minX, minY, maxX, maxY;
    public int maxDepth;
    private final Map<Long, List<Long>> children = new HashMap<>();
    private final Map<Long, Float> span = new HashMap<>();
    private final Dims d;
    public final boolean stacked;

    private MapLayout(Dims d, boolean stacked) {
        this.d = d;
        this.stacked = stacked;
    }

    public float width() {
        return maxX - minX;
    }

    public float height() {
        return maxY - minY;
    }

    /** Nodes in depth-first order, the first one being the root; stacked puts nested subnets below their parent instead of in outer columns. */
    public static MapLayout compute(List<Node> nodes, Dims d, boolean stacked) {
        MapLayout m = new MapLayout(d, stacked);
        if (nodes.isEmpty()) return m;
        long root = nodes.get(0).id();
        for (Node n : nodes.subList(1, nodes.size())) m.children.computeIfAbsent(n.parent(), k -> new ArrayList<>()).add(n.id());
        m.measure(root);
        List<Long> top = m.children.getOrDefault(root, List.of());
        List<Long> sorted = new ArrayList<>(top);
        sorted.sort(Comparator.comparingDouble((Long id) -> -m.span.get(id)));
        float left = 0, right = 0;
        Map<Long, Integer> side = new HashMap<>();
        for (Long id : sorted) {
            if (right <= left) {
                side.put(id, 1);
                right += m.span.get(id) + d.vGap;
            } else {
                side.put(id, -1);
                left += m.span.get(id) + d.vGap;
            }
        }
        Rect core = new Rect(-d.coreW / 2, -d.coreH / 2, d.coreW, d.coreH);
        m.rects.put(root, core);
        m.minX = core.x;
        m.maxX = core.x + core.w;
        m.minY = core.y;
        m.maxY = core.y + core.h;
        for (int s : new int[]{-1, 1}) {
            List<Long> list = top.stream().filter(id -> side.get(id) == s).toList();
            float total = -d.vGap;
            for (Long id : list) total += m.span.get(id) + d.vGap;
            float y = -total / 2;
            for (Long id : list) {
                m.place(id, 1, s, y);
                y += m.span.get(id) + d.vGap;
            }
            m.connect(root, list, s);
        }
        return m;
    }

    private float measure(long id) {
        List<Long> ch = children.getOrDefault(id, List.of());
        if (stacked) {
            float s = d.cardH;
            for (Long c : ch) s += d.vGap + measure(c);
            span.put(id, s);
            return s;
        }
        float sum = -d.vGap;
        for (Long c : ch) sum += measure(c) + d.vGap;
        float s = Math.max(d.cardH, ch.isEmpty() ? 0 : sum);
        span.put(id, s);
        return s;
    }

    private void placeStacked(long id, int depth, int side, float y0) {
        maxDepth = Math.max(maxDepth, depth);
        float inner = d.coreW / 2 + d.colGap + (depth - 1) * d.indent;
        float x = side > 0 ? inner : -inner - d.cardW;
        Rect r = new Rect(x, y0, d.cardW, d.cardH);
        rects.put(id, r);
        sides.put(id, side);
        minX = Math.min(minX, r.x);
        maxX = Math.max(maxX, r.x + r.w);
        minY = Math.min(minY, y0);
        maxY = Math.max(maxY, y0 + span.get(id));
        float y = y0 + d.cardH + d.vGap;
        for (Long c : children.getOrDefault(id, List.of())) {
            placeStacked(c, depth + 1, side, y);
            Rect cr = rects.get(c);
            float lx = side > 0 ? r.x + d.indent * 0.5f : r.x + r.w - d.indent * 0.5f;
            float x1 = side > 0 ? cr.x : cr.x + cr.w;
            float ch = Math.min(4, Math.abs(x1 - lx) * 0.8f);
            traces.add(new Trace(c, id, new float[]{lx, r.y + r.h, lx, cr.cy() - ch, lx + side * ch, cr.cy(), x1, cr.cy()}, side, true));
            y += span.get(c) + d.vGap;
        }
    }

    private void place(long id, int depth, int side, float y0) {
        if (stacked) {
            placeStacked(id, depth, side, y0);
            return;
        }
        maxDepth = Math.max(maxDepth, depth);
        float s = span.get(id);
        List<Long> ch = children.getOrDefault(id, List.of());
        float inner = d.coreW / 2 + d.colGap + (depth - 1) * (d.cardW + d.nestGap);
        float x = side > 0 ? inner : -inner - d.cardW;
        Rect r = new Rect(x, y0 + s / 2 - d.cardH / 2, d.cardW, d.cardH);
        rects.put(id, r);
        sides.put(id, side);
        minX = Math.min(minX, r.x);
        maxX = Math.max(maxX, r.x + r.w);
        minY = Math.min(minY, y0);
        maxY = Math.max(maxY, y0 + s);
        if (ch.isEmpty()) return;
        float block = -d.vGap;
        for (Long c : ch) block += span.get(c) + d.vGap;
        float y = y0 + (s - block) / 2;
        for (Long c : ch) {
            place(c, depth + 1, side, y);
            y += span.get(c) + d.vGap;
        }
        connect(id, ch, side);
    }

    private void connect(long parent, List<Long> kids, int side) {
        if (kids.isEmpty()) return;
        Rect p = rects.get(parent);
        int k = kids.size();
        float margin = Math.min(6, p.h * 0.2f);
        float pitch = k == 1 ? 0 : Math.min(d.cardH * 0.45f, (p.h - 2 * margin) / (k - 1));
        float x0 = side > 0 ? p.x + p.w : p.x;
        float[] py = new float[k], cy = new float[k];
        for (int i = 0; i < k; i++) {
            py[i] = p.cy() + (i - (k - 1) / 2f) * pitch;
            cy[i] = rects.get(kids.get(i)).cy();
        }
        Rect first = rects.get(kids.get(0));
        float x1 = side > 0 ? first.x : first.x + first.w;
        float gap = Math.abs(x1 - x0);
        int up = 0, down = 0;
        for (int i = 0; i < k; i++) {
            if (cy[i] < py[i] - 0.5f) up++;
            else if (cy[i] > py[i] + 0.5f) down++;
        }
        int lanes = Math.max(1, Math.max(up, down));
        float laneW = gap * 0.6f / lanes;
        int ui = 0;
        for (int i = 0; i < k; i++) {
            float dy = cy[i] - py[i];
            float[] pts;
            if (Math.abs(dy) <= 0.5f) {
                pts = new float[]{x0, cy[i], x1, cy[i]};
            } else {
                int lane = dy < 0 ? ui++ : countDownBelow(cy, py, i);
                float lx = x0 + side * (gap * 0.2f + laneW * (lane + 0.5f));
                float c = Math.min(Math.min(5, Math.abs(dy) / 2), Math.min(Math.abs(lx - x0), Math.abs(x1 - lx)) * 0.8f);
                float sg = Math.signum(dy);
                pts = new float[]{x0, py[i], lx - side * c, py[i], lx, py[i] + sg * c, lx, cy[i] - sg * c, lx + side * c, cy[i], x1, cy[i]};
            }
            traces.add(new Trace(kids.get(i), parent, pts, side, false));
        }
    }

    private static int countDownBelow(float[] cy, float[] py, int i) {
        int n = 0;
        for (int j = i + 1; j < cy.length; j++) if (cy[j] > py[j] + 0.5f) n++;
        return n;
    }

    public long hit(float x, float y) {
        for (Map.Entry<Long, Rect> e : rects.entrySet()) if (e.getValue().contains(x, y)) return e.getKey();
        return Long.MIN_VALUE;
    }
}
