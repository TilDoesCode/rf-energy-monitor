package dev.gridwatch.block.entity;

import dev.gridwatch.block.GridControllerBlock;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.logic.LoadShedder;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class ControllerBlockEntity extends BlockEntity {
    public static final int[] DEFAULT_THRESHOLDS = {0, 5, 15, 25, 40};
    public static final int[] DEFAULT_CAP_THRESHOLDS = {0, 100, 95, 90, 80};
    public static final int MODE_STORAGE = 0, MODE_CAPACITY = 1, MODE_BOTH = 2;

    private boolean sheddingEnabled = true;
    private final int[] thresholds = DEFAULT_THRESHOLDS.clone();
    private int hysteresis = 10;
    private int mode = MODE_STORAGE;
    private final int[] capThresholds = DEFAULT_CAP_THRESHOLDS.clone();
    private final dev.gridwatch.logic.CapacityShedder capShedder = new dev.gridwatch.logic.CapacityShedder();
    private int storageFrom = LoadShedder.NONE_SHED, capacityFrom = LoadShedder.NONE_SHED;
    private String gridName = "";
    private final LoadShedder shedder = new LoadShedder();
    private long lastControl = -1000;
    private int lastShedFrom = LoadShedder.NONE_SHED;

    public ControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.CONTROLLER_BE.get(), pos, state);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) return;
        long t = sl.getGameTime();
        if (t % 20 == 0) {
            GridManager.get(sl, worldPosition);
            boolean active = GridManager.now() - lastControl < 60;
            BlockState s = getBlockState();
            if (s.getValue(GridControllerBlock.ACTIVE) != active) level.setBlock(worldPosition, s.setValue(GridControllerBlock.ACTIVE, active), Block.UPDATE_CLIENTS);
        }
    }

    public boolean isSheddingEnabled() {
        return sheddingEnabled;
    }

    /** Runs the deciders of the active mode; in "both" the stricter one wins. */
    public int updateShedding(double fill, double production, double consumption, double[] planDemand, double[] planCapacity, long seconds) {
        storageFrom = sheddingEnabled && mode != MODE_CAPACITY ? shedder.update(thresholds, hysteresis, fill, production, consumption) : LoadShedder.NONE_SHED;
        capacityFrom = sheddingEnabled && mode != MODE_STORAGE ? capShedder.update(capThresholds, hysteresis, planDemand, planCapacity, seconds) : LoadShedder.NONE_SHED;
        if (!sheddingEnabled || mode == MODE_CAPACITY) shedder.reset();
        if (!sheddingEnabled || mode == MODE_STORAGE) capShedder.reset();
        int from = Math.min(storageFrom, capacityFrom);
        if (from != lastShedFrom) {
            lastShedFrom = from;
            sync();
        }
        return from;
    }

    public void markControlling(long now) {
        lastControl = now;
    }

    public int[] thresholds() {
        return thresholds;
    }

    public int[] capThresholds() {
        return capThresholds;
    }

    public int mode() {
        return mode;
    }

    public int storageFrom() {
        return storageFrom;
    }

    public int capacityFrom() {
        return capacityFrom;
    }

    public void configureCapacity(int newMode, int[] newCapThresholds) {
        mode = clamp(newMode, 0, 2);
        for (int i = 0; i < capThresholds.length && i < newCapThresholds.length; i++) capThresholds[i] = i == 0 ? 0 : clamp(newCapThresholds[i], 0, 200);
        setChanged();
        sync();
    }

    public int hysteresis() {
        return hysteresis;
    }

    public String gridName() {
        return gridName;
    }

    public int shedFrom() {
        return lastShedFrom;
    }

    public void configure(boolean enabled, int[] newThresholds, int newHysteresis, String name) {
        sheddingEnabled = enabled;
        for (int i = 0; i < thresholds.length && i < newThresholds.length; i++) thresholds[i] = clamp(newThresholds[i], 0, 100);
        hysteresis = clamp(newHysteresis, 1, 50);
        gridName = name.length() > 32 ? name.substring(0, 32) : name;
        shedder.reset();
        sync();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("shedding", sheddingEnabled);
        tag.putIntArray("thresholds", thresholds);
        tag.putInt("hysteresis", hysteresis);
        tag.putInt("mode", mode);
        tag.putIntArray("capThresholds", capThresholds);
        tag.putString("name", gridName);
        tag.putInt("shedFrom", lastShedFrom);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("shedding")) sheddingEnabled = tag.getBoolean("shedding");
        int[] t = tag.getIntArray("thresholds");
        for (int i = 0; i < Math.min(t.length, thresholds.length); i++) thresholds[i] = t[i];
        if (tag.contains("hysteresis")) hysteresis = tag.getInt("hysteresis");
        if (tag.contains("mode")) mode = clamp(tag.getInt("mode"), 0, 2);
        int[] ct = tag.getIntArray("capThresholds");
        for (int i = 0; i < Math.min(ct.length, capThresholds.length); i++) capThresholds[i] = ct[i];
        gridName = tag.getString("name");
        if (tag.contains("shedFrom")) lastShedFrom = tag.getInt("shedFrom");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
