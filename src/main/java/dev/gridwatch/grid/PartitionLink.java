package dev.gridwatch.grid;

import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Role of one partition inside the scanned grid. */
public final class PartitionLink {
    public enum Kind { STANDALONE, FEED, CROSS, BYPASSED, DANGLING }

    public final GlobalPos pos;
    public final Kind kind;
    /** FEED: parent segment; CROSS: the segment closer to the root; BYPASSED: the segment it sits in. */
    public final int segA;
    /** FEED: the fed subnet; CROSS: the other segment; BYPASSED: same as segA. */
    public final int segB;
    /** Face pointing towards segA. */
    @Nullable
    public final Direction faceA;
    /** BYPASSED only: blocks of the shortest route around the partition (face A side to face B side). */
    public final List<GlobalPos> bypassPath;

    public PartitionLink(GlobalPos pos, Kind kind, int segA, int segB, @Nullable Direction faceA, List<GlobalPos> bypassPath) {
        this.pos = pos;
        this.kind = kind;
        this.segA = segA;
        this.segB = segB;
        this.faceA = faceA;
        this.bypassPath = bypassPath;
    }

    /** Segment that receives energy leaving the partition through {@code face}. */
    public int segmentOnSide(Direction face) {
        return faceA == null || face == faceA ? segA : segB;
    }
}
