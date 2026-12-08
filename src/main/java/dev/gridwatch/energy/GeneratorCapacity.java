package dev.gridwatch.energy;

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

/** Per-generator capacity data that must survive restarts: the value a player entered and the highest measured generation. */
public final class GeneratorCapacity extends SavedData {
    private static final String NAME = "gridwatch_generator_capacity";
    public static final byte SRC_UNKNOWN = 0, SRC_MEASURED = 1, SRC_MOD = 2, SRC_MANUAL = 3;

    private record Entry(String block, float manual, float peak) {
    }

    private final Map<GlobalPos, Entry> entries = new HashMap<>();

    public static GeneratorCapacity get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(GeneratorCapacity::new, GeneratorCapacity::load, null), NAME);
    }

    /** Entry for the block currently at the position; data of a replaced block is dropped. */
    private Entry entry(GlobalPos pos, String block) {
        Entry e = entries.get(pos);
        if (e != null && !e.block.equals(block)) {
            entries.remove(pos);
            setDirty();
            return null;
        }
        return e;
    }

    public float manual(GlobalPos pos, String block) {
        Entry e = entry(pos, block);
        return e == null ? -1 : e.manual;
    }

    public float peak(GlobalPos pos, String block) {
        Entry e = entry(pos, block);
        return e == null ? 0 : e.peak;
    }

    public void setManual(GlobalPos pos, String block, float value) {
        Entry e = entry(pos, block);
        put(pos, new Entry(block, Math.max(-1, value), e == null ? 0 : e.peak));
    }

    public void resetPeak(GlobalPos pos, String block) {
        Entry e = entry(pos, block);
        if (e != null) put(pos, new Entry(block, e.manual, 0));
    }

    /** Raises the stored peak when a higher generation was measured; returns the peak afterwards. */
    public float notePeak(GlobalPos pos, String block, float generation) {
        Entry e = entry(pos, block);
        float peak = e == null ? 0 : e.peak;
        if (generation > peak + 0.01f) {
            put(pos, new Entry(block, e == null ? -1 : e.manual, generation));
            return generation;
        }
        return peak;
    }

    public void remove(GlobalPos pos) {
        if (entries.remove(pos) != null) setDirty();
    }

    private void put(GlobalPos pos, Entry e) {
        if (e.manual < 0 && e.peak <= 0) entries.remove(pos);
        else entries.put(pos, e);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<GlobalPos, Entry> en : entries.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putString("dim", en.getKey().dimension().location().toString());
            t.putLong("pos", en.getKey().pos().asLong());
            t.putString("block", en.getValue().block);
            t.putFloat("manual", en.getValue().manual);
            t.putFloat("peak", en.getValue().peak);
            list.add(t);
        }
        tag.put("generators", list);
        return tag;
    }

    public static GeneratorCapacity load(CompoundTag tag, HolderLookup.Provider registries) {
        GeneratorCapacity c = new GeneratorCapacity();
        for (Tag raw : tag.getList("generators", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("dim"));
            if (dim == null) continue;
            GlobalPos p = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dim), BlockPos.of(t.getLong("pos")));
            c.entries.put(p, new Entry(t.getString("block"), t.getFloat("manual"), t.getFloat("peak")));
        }
        return c;
    }

    public static String source(byte s) {
        return switch (s) {
            case SRC_MANUAL -> "manual";
            case SRC_MOD -> "mod";
            case SRC_MEASURED -> "measured";
            default -> "unknown";
        };
    }
}
