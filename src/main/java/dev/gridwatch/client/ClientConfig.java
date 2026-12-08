package dev.gridwatch.client;

import dev.gridwatch.data.DeviceSort;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Per-player client settings (stored in config/gridwatch-client.toml). */
public final class ClientConfig {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.ConfigValue<String> DEVICE_SORT;
    private static final ModConfigSpec.BooleanValue DEVICE_SORT_DESC;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("devices");
        DEVICE_SORT = b.comment("Sort column of the device list: activity, name, role, in, out, stored, capacity").define("sort", "activity");
        DEVICE_SORT_DESC = b.comment("Sort the device list descending").define("descending", true);
        b.pop();
        SPEC = b.build();
    }

    private static DeviceSort fallbackSort = DeviceSort.ACTIVITY;
    private static boolean fallbackDesc = true;

    private ClientConfig() {
    }

    public static DeviceSort deviceSort() {
        return SPEC.isLoaded() ? DeviceSort.parse(DEVICE_SORT.get()) : fallbackSort;
    }

    public static boolean deviceSortDesc() {
        return SPEC.isLoaded() ? DEVICE_SORT_DESC.get() : fallbackDesc;
    }

    public static void setDeviceSort(DeviceSort sort, boolean desc) {
        fallbackSort = sort;
        fallbackDesc = desc;
        if (!SPEC.isLoaded()) return;
        DEVICE_SORT.set(sort.name().toLowerCase(java.util.Locale.ROOT));
        DEVICE_SORT_DESC.set(desc);
        SPEC.save();
    }
}
