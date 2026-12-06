package dev.gridwatch.grid;

import net.minecraft.core.GlobalPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class GridTopology {
    public final List<Segment> segments = new ArrayList<>();
    public final Map<GlobalPos, DeviceNode> nodes = new HashMap<>();
    /** Partition position -> index of the segment it belongs to (fed subnet, deeper side of a cross link, or the bypassing segment). */
    public final Map<GlobalPos, Integer> partitions = new HashMap<>();
    public final Map<GlobalPos, PartitionLink> links = new HashMap<>();
    public final List<GlobalPos> controllers = new ArrayList<>();
    public final List<GlobalPos> monitors = new ArrayList<>();
    public final List<String> warnings = new ArrayList<>();
    public boolean truncated;
    public int root;

    public boolean contains(GlobalPos pos) {
        return nodes.containsKey(pos) || partitions.containsKey(pos);
    }

    @Nullable
    public Segment segmentOf(GlobalPos pos) {
        DeviceNode n = nodes.get(pos);
        if (n != null) return segments.get(n.segment);
        Integer p = partitions.get(pos);
        return p == null ? null : segments.get(p);
    }

    public Segment root() {
        return segments.get(root);
    }

    @Nullable
    public Segment byId(long id) {
        for (Segment s : segments) if (s.id() == id) return s;
        return null;
    }

    /** Segments in depth-first order starting at the root. */
    public List<Segment> ordered() {
        List<Segment> out = new ArrayList<>();
        if (segments.isEmpty()) return out;
        addRec(root(), 0, out);
        return out;
    }

    private void addRec(Segment s, int depth, List<Segment> out) {
        s.depth = depth;
        out.add(s);
        for (int c : s.children) addRec(segments.get(c), depth + 1, out);
    }

    public static <K> Map<K, DeviceNode> emptyMap() {
        return new HashMap<>();
    }
}
