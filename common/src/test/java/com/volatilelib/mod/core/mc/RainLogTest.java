package com.volatilelib.mod.core.mc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class RainLogTest {
    private static final long DAY = 24000L;

    @Test
    void afternoonRainCountsForTheNextNightOnly() {
        RainLog log = new RainLog();
        log.rained(10 * DAY + 10000L);
        assertTrue(log.before(10 * DAY + 18000L));
        assertTrue(log.before(11 * DAY + 2000L));
        assertFalse(log.before(11 * DAY + 18000L));
    }

    @Test
    void nightRainWaitsForTheFollowingNight() {
        RainLog log = new RainLog();
        log.rained(10 * DAY + 14000L);
        assertFalse(log.before(10 * DAY + 18000L));
        assertTrue(log.before(11 * DAY + 18000L));
    }

    @Test
    void savesAndForgetsOldDays() {
        RainLog log = new RainLog();
        log.rained(5 * DAY);
        log.rained(20 * DAY);
        CompoundTag tag = new CompoundTag();
        log.write(tag);
        assertEquals(1, tag.getLongArray("days").length);
        assertTrue(RainLog.load(tag).before(20 * DAY + 18000L));
    }
}
