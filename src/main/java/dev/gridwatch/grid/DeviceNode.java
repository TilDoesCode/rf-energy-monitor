package dev.gridwatch.grid;

import dev.gridwatch.logic.Role;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

public final class DeviceNode {
    public final GlobalPos pos;
    public final Block block;
    @Nullable
    public final Direction side;
    public Role role;
    public int segment;
    /** Another segment this terminal is also connected to, or -1 (producers/consumers do not join segments). */
    public int alsoIn = -1;
    /** Cables sharing one network buffer (e.g. Mekanism) get the same group id; -1 = own buffer. */
    public int bufferGroup = -1;
    public boolean canReceive, canExtract;

    // flow bookkeeping (carried over between rescans)
    public long baseIn = -1, baseOut = -1;
    public long totalIn, totalOut;
    public float rateIn, rateOut;
    public int stored, capacity;

    public DeviceNode(GlobalPos pos, Block block, @Nullable Direction side) {
        this.pos = pos;
        this.block = block;
        this.side = side;
    }

    void inherit(DeviceNode old) {
        baseIn = old.baseIn;
        baseOut = old.baseOut;
        totalIn = old.totalIn;
        totalOut = old.totalOut;
        rateIn = old.rateIn;
        rateOut = old.rateOut;
        stored = old.stored;
        capacity = old.capacity;
    }
}
