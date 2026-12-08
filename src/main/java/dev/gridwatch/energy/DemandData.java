package dev.gridwatch.energy;

import dev.gridwatch.logic.DemandStats;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/** Persisted Ø/max statistics of consumers (consumption) and producers (generation), keyed by position and block. */
public final class DemandData extends SavedData {
    private static final String NAME = "gridwatch_demand";
    /** Entries not sampled for this many server ticks (about a week of running time) are dropped on load. */
    private static final long FORGET_TICKS = 7L * 24 * 72000;

    private record Entry(String block, DemandStats stats) {
    }

    private final Map<GlobalPos, Entry> entries = new HashMap<>();

    public static DemandData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(DemandData::new, DemandData::load, null), NAME);
    }

    /** Statistics of the block at the position; a different block there starts fresh. */
    public DemandStats stats(GlobalPos pos, String block, long now) {
        Entry e = entries.get(pos);
        if (e == null || !e.block.equals(block)) {
            e = new Entry(block, new DemandStats());
            entries.put(pos, e);
        }
        e.stats.lastSeen = now;
        return e.stats;
    }

    /** Marks the data for the next world save (the save itself only happens on autosave and shutdown). */
    public void touched(long now) {
        setDirty();
    }

    public void remove(GlobalPos pos) {
        if (entries.remove(pos) != null) setDirty();
    }

    public void reset(GlobalPos pos) {
        Entry e = entries.get(pos);
        if (e != null) {
            e.stats.clear();
            setDirty();
        }
    }

    public int size() {
        return entries.size();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<GlobalPos, Entry> en : entries.entrySet()) {
            if (en.getValue().stats.samples() == 0) continue;
            CompoundTag t = new CompoundTag();
            t.putString("dim", en.getKey().dimension().location().toString());
            t.putLong("pos", en.getKey().pos().asLong());
            t.putString("block", en.getValue().block);
            t.putIntArray("s", en.getValue().stats.encode());
            t.putLong("seen", en.getValue().stats.lastSeen);
            list.add(t);
        }
        tag.put("devices", list);
        return tag;
    }

    public static DemandData load(CompoundTag tag, HolderLookup.Provider registries) {
        DemandData d = new DemandData();
        long newest = 0;
        for (Tag raw : tag.getList("devices", Tag.TAG_COMPOUND)) newest = Math.max(newest, ((CompoundTag) raw).getLong("seen"));
        for (Tag raw : tag.getList("devices", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            if (newest - t.getLong("seen") > FORGET_TICKS) continue;
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("dim"));
            if (dim == null) continue;
            GlobalPos p = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dim), BlockPos.of(t.getLong("pos")));
            DemandStats s = DemandStats.decode(t.getIntArray("s"));
            s.lastSeen = t.getLong("seen");
            d.entries.put(p, new Entry(t.getString("block"), s));
        }
        return d;
    }
}
