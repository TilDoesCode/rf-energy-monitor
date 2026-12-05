package dev.gridwatch.block.entity;

import dev.gridwatch.grid.GridInstance;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class MonitorBlockEntity extends BlockEntity {
    public MonitorBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.MONITOR_BE.get(), pos, state);
    }

    public void serverTick() {
        if (level instanceof ServerLevel sl && sl.getGameTime() % 20 == 0) GridManager.get(sl, worldPosition);
    }

    public GridInstance grid() {
        return GridManager.get((ServerLevel) level, worldPosition);
    }
}
