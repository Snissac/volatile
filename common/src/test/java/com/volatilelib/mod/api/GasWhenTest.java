package com.volatilelib.mod.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GasWhenTest {
    private static final long SEED = 42L;

    /** Hour 0 is 6:00. */
    private static long at(int hour) {
        return Math.floorMod(hour - 6, 24) * 1000L;
    }

    @Test
    void alwaysHasNoConditions() {
        assertTrue(GasWhen.always().isDay(SEED, 12345L, "a:b"));
        assertEquals(1f, GasWhen.always().strength(-300f, -300f));
        assertFalse(GasWhen.always().readsAir());
    }

    @Test
    void temperatureStartsWeakAndGetsFull() {
        GasWhen cold = GasWhen.always().colderThan(10f).warmerThan(0f);
        assertEquals(0f, cold.strength(11f, 0f));
        assertEquals(0f, cold.strength(10f, 0f));
        assertEquals(0.5f, cold.strength(9f, 0f), 1e-6f);
        assertEquals(1f, cold.strength(8f, 0f));
        assertEquals(1.5f, cold.strength(7f, 0f), 1e-6f);
        assertEquals(2f, cold.strength(5f, 0f));
        assertEquals(0f, cold.strength(-1f, 0f));
        assertEquals(1f, GasWhen.always().cooledBy(4f).strength(25f, 6f));
        assertEquals(0f, GasWhen.always().cooledBy(4f).strength(-20f, 3f));
    }

    @Test
    void rampIsAdjustable() {
        GasWhen slow = GasWhen.always().cooledBy(4f).fullAfter(4f).maxStrength(3f);
        assertEquals(0.5f, slow.strength(0f, 6f), 1e-6f);
        assertEquals(1f, slow.strength(0f, 8f), 1e-6f);
        assertEquals(3f, slow.strength(0f, 30f));
        assertEquals(1f, slow.maxStrength(1f).strength(0f, 30f));
        assertThrows(IllegalArgumentException.class, () -> GasWhen.always().fullAfter(0f));
        assertThrows(IllegalArgumentException.class, () -> GasWhen.always().maxStrength(0.5f));
    }

    @Test
    void windWeakensAndStopsTheSource() {
        GasWhen calm = GasWhen.always().wind(1.8f, 3f);
        assertTrue(calm.readsWind());
        assertFalse(GasWhen.always().readsWind());
        assertEquals(1f, calm.calm(0f));
        assertEquals(1f, calm.calm(1.8f));
        assertEquals(0.5f, calm.calm(2.4f), 1e-5f);
        assertEquals(0f, calm.calm(3f));
        assertEquals(0f, calm.calm(9f));
        assertEquals(1f, GasWhen.always().calm(9f));
        assertEquals(0f, calm.openSky().calm(3f));
        assertThrows(IllegalArgumentException.class, () -> GasWhen.always().wind(3f, 1f));
    }

    @Test
    void hoursCanCrossMidnight() {
        GasWhen night = GasWhen.always().hours(20f, 5f);
        assertTrue(night.isDay(SEED, at(23), "a:b"));
        assertTrue(night.isDay(SEED, at(3), "a:b"));
        assertFalse(night.isDay(SEED, at(12), "a:b"));
        GasWhen work = GasWhen.always().hours(8f, 17f);
        assertTrue(work.isDay(SEED, at(12), "a:b"));
        assertFalse(work.isDay(SEED, at(3), "a:b"));
    }

    @Test
    void chanceHoldsTheWholeNightAndMatchesOverManyDays() {
        GasWhen some = GasWhen.always().dayChance(0.25f);
        int foggy = 0;
        for (int day = 0; day < 4000; day++) {
            // The day only changes at 15:00
            boolean expected = some.isDay(SEED, day * 24000L + 9000L, "a:mist");
            for (int hour = 1; hour < 24; hour++) {
                assertEquals(expected, some.isDay(SEED, day * 24000L + 9000L + hour * 1000L, "a:mist"));
            }
            foggy += expected ? 1 : 0;
        }
        assertEquals(0.25, foggy / 4000.0, 0.03);
        assertFalse(GasWhen.always().dayChance(0f).isDay(SEED, 0L, "a:mist"));
    }

    @Test
    void sameGasSharesTheDraw() {
        for (int day = 0; day < 50; day++) {
            assertEquals(GasWhen.random(SEED, day, "a:mist"), GasWhen.random(SEED, day, "a:" + "mist"));
        }
    }
}
