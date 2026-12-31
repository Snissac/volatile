package com.volatilelib.mod.core.mc;

import com.volatilelib.mod.api.GasWhen;
import com.volatilelib.mod.core.platform.WorldData;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/**
 * Stores on which days it rained. A day goes from one sunset to the next, so rain in the afternoon affects the
 * following night.
 */
final class RainLog extends WorldData {
    private static final String NAME = "volatile_lib_rain";
    private static final String KEY = "days";
    private static final long SUNSET = 12000L;
    private static final int KEPT_DAYS = 3;

    private final LongOpenHashSet rainy = new LongOpenHashSet();

    static RainLog of(ServerLevel level) {
        return find(level, NAME, RainLog::new, RainLog::load);
    }

    static RainLog load(CompoundTag tag) {
        RainLog log = new RainLog();
        for (long day : tag.getLongArray(KEY)) {
            log.rainy.add(day);
        }
        return log;
    }

    @Override
    protected void write(CompoundTag tag) {
        tag.putLongArray(KEY, rainy.toLongArray());
    }

    void rained(long dayTime) {
        long today = Math.floorDiv(dayTime - SUNSET, DayClimate.DAY);
        if (rainy.add(today)) {
            rainy.removeIf((long day) -> day < today - KEPT_DAYS);
            setDirty();
        }
    }

    /** Returns whether it rained before the last sunset. See {@link GasWhen#dayChance}. */
    boolean before(long dayTime) {
        return rainy.contains(GasWhen.day(dayTime) - 1L);
    }
}
