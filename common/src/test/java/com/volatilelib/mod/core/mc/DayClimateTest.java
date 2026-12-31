package com.volatilelib.mod.core.mc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class DayClimateTest {
    @Test
    void warmestAt15hAndColdestAt5h() {
        assertEquals(1f, DayClimate.wave(9000), 1e-6f);
        assertEquals(-1f, DayClimate.wave(23000), 1e-6f);
        assertEquals(DayClimate.wave(1234), DayClimate.wave(1234 + 24000L * 77), 1e-6f);
        for (long t = 9000; t < 23000; t += 100) {
            assertTrue(DayClimate.wave(t + 100) < DayClimate.wave(t), "cools at " + t);
        }
        for (long t = 23000; t < 33000; t += 100) {
            assertTrue(DayClimate.wave(t + 100) > DayClimate.wave(t), "warms at " + t);
        }
    }

    /** The conditions of mist: 4 degrees below the mean to appear, and less than 2 to evaporate. */
    @Test
    void openFieldWarmsRightAfterSunrise() {
        assertTrue(-7f * DayClimate.wave(0) > 4f, "6h");
        assertTrue(-7f * DayClimate.wave(250) < 4f, "6h15");
        assertTrue(-7f * DayClimate.wave(750) > 2f, "6h45");
        assertTrue(-7f * DayClimate.wave(1000) < 2f, "7h");
    }

    @Test
    void shadeIsAlwaysCoolerThanTheOpen() {
        for (float open = -14f; open <= 14f; open += 0.5f) {
            assertEquals(open, DayClimate.change(open, 1f), 1e-6f);
            for (int light = 8; light < 15; light++) {
                assertEquals(open - 2f, DayClimate.change(open, light / 15f), 1e-6f);
            }
            assertEquals(0f, DayClimate.change(open, 0f), 1e-6f);
        }
    }

    @Test
    void datapacksChangeSwingAndShade() {
        try {
            DayClimate.use(List.of(new DayClimate.Edit(12f, 1f, null), new DayClimate.Edit(null, 5f, 0f)));
            assertEquals(12f, DayClimate.daySwing());
            assertEquals(-5f, DayClimate.change(0f, 0.9f), 1e-6f);
            assertEquals(12f, DayClimate.swing(1f), 1e-6f);
            // Large variation
            DayClimate.use(List.of(new DayClimate.Edit(null, null, 50f)));
            assertEquals(9.8f, DayClimate.swing(1f), 1e-4f);
        } finally {
            DayClimate.use(List.of());
        }
        assertEquals(7f, DayClimate.daySwing());
        assertEquals(-2f, DayClimate.change(0f, 0.9f), 1e-6f);
    }

    @Test
    void coldNightsCoolDownMore() {
        assertEquals(9.8f, DayClimate.swing(1f), 1e-4f);
        assertEquals(7f, DayClimate.swing(0f), 1e-4f);
        assertEquals(5f, DayClimate.swing(-1f), 1e-4f);
    }

    @Test
    void daysChangeSlowlyAndAverageOut() {
        double sum = 0;
        float coldest = 0f;
        for (long t = 0; t < 24000L * 400; t += 100) {
            float cold = DayClimate.cold(77L, t);
            assertTrue(cold >= -1f && cold <= 1f);
            assertEquals(cold, DayClimate.cold(77L, t + 100), 0.06f, "jump at " + t);
            sum += cold;
            coldest = Math.max(coldest, cold);
        }
        assertEquals(0.0, sum / 96000, 0.08);
        assertTrue(coldest > 0.8f);
        // The same day from 21:00 to 15:00
        assertEquals(DayClimate.cold(77L, 15000L), DayClimate.cold(77L, 32900L));
    }

    @Test
    void biomeAndHeightSetTheMean() {
        assertEquals(0f, DayClimate.dayMean(0.15f, 64), 1e-4f);
        assertEquals(16.25f, DayClimate.dayMean(0.8f, 64), 1e-4f);
        assertEquals(30f, DayClimate.dayMean(2f, 64), 1e-4f);
        assertEquals(16.25f - 3f, DayClimate.dayMean(0.8f, 180), 1e-4f + 0.0001f);
        assertEquals(DayClimate.dayMean(0.8f, 80), DayClimate.dayMean(0.8f, -40), 1e-4f);
    }
}
