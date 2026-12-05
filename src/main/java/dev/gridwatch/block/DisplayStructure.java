package dev.gridwatch.block;

import dev.gridwatch.Config;
import dev.gridwatch.block.entity.DisplayBlockEntity;
import dev.gridwatch.logic.RectFormation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Groups coplanar displays with the same facing into rectangles; the top-left one renders the whole screen. */
public final class DisplayStructure {
    private static final int MAX_GROUP = 1024;

    private DisplayStructure() {
    }

    public static void reform(Level level, BlockPos origin, Direction facing) {
        Direction right = GridDisplayBlock.right(facing);
        Map<Long, BlockPos> cells = new HashMap<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(origin);
        seen.add(origin);
        while (!queue.isEmpty() && cells.size() < MAX_GROUP) {
            BlockPos p = queue.poll();
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof GridDisplayBlock) || s.getValue(GridDisplayBlock.FACING) != facing) continue;
            int u = coordU(p.subtract(origin), right);
            int v = p.getY() - origin.getY();
            cells.put(RectFormation.key(u, v), p);
            for (Direction d : new Direction[]{Direction.UP, Direction.DOWN, right, right.getOpposite()}) {
                BlockPos n = p.relative(d);
                if (seen.add(n)) queue.add(n);
            }
        }
        Map<BlockPos, CompoundTag> oldConfig = new HashMap<>();
        Map<BlockPos, Integer> oldWeight = new HashMap<>();
        for (BlockPos p : cells.values()) {
            if (level.getBlockEntity(p) instanceof DisplayBlockEntity be && level.getBlockEntity(be.masterPos()) instanceof DisplayBlockEntity m) {
                oldConfig.put(p, m.writeConfig());
                oldWeight.put(p, m.width() * m.height() * 2 + (m.link() != null ? 1 : 0));
            }
        }
        Map<Long, RectFormation.Rect> rects = RectFormation.partition(cells.keySet(), Config.maxDisplaySize());
        Map<RectFormation.Rect, BlockPos> donor = new HashMap<>();
        for (Map.Entry<Long, BlockPos> e : cells.entrySet()) {
            RectFormation.Rect r = rects.get(e.getKey());
            BlockPos best = donor.get(r);
            if (best == null || oldWeight.getOrDefault(e.getValue(), 0) > oldWeight.getOrDefault(best, 0)) donor.put(r, e.getValue());
        }
        for (Map.Entry<Long, BlockPos> e : cells.entrySet()) {
            long k = e.getKey();
            int u = RectFormation.u(k), v = RectFormation.v(k);
            RectFormation.Rect r = rects.get(k);
            BlockPos p = e.getValue();
            BlockPos master = cells.get(r.masterKey());
            BlockState s = level.getBlockState(p)
                    .setValue(GridDisplayBlock.UP, r.contains(u, v + 1))
                    .setValue(GridDisplayBlock.DOWN, r.contains(u, v - 1))
                    .setValue(GridDisplayBlock.RIGHT, r.contains(u + 1, v))
                    .setValue(GridDisplayBlock.LEFT, r.contains(u - 1, v));
            level.setBlock(p, s, Block.UPDATE_CLIENTS);
            if (level.getBlockEntity(p) instanceof DisplayBlockEntity be) {
                CompoundTag cfg = p.equals(master) ? oldConfig.get(donor.get(r)) : null;
                be.setStructure(master, r.width(), r.height(), u - r.u0(), v - r.v0(), cfg);
            }
        }
    }

    private static int coordU(BlockPos delta, Direction right) {
        return delta.getX() * right.getStepX() + delta.getZ() * right.getStepZ();
    }
}
