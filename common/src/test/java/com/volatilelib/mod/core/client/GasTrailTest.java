package com.volatilelib.mod.core.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GasTrailTest {
    private static final int GAS = 0xC8282828;
    private static final int CELL = 700;

    private static int[] with(int cell, int texel) {
        int[] cells = new int[GasTrail.CELLS];
        cells[cell] = texel;
        return cells;
    }

    private static int alpha(int texel) {
        return texel >>> 24;
    }

    @Test
    void gasArrivesFastAndLeavesSlowly() {
        GasTrail trail = new GasTrail();
        trail.aim(with(CELL, GAS), 100L);
        trail.step(100L);
        assertEquals(40, alpha(trail.shown[CELL]));
        trail.step(104L);
        assertEquals(GAS, trail.shown[CELL]);
        assertFalse(trail.needsStep(105L));

        trail.aim(new int[GasTrail.CELLS], 200L);
        int last = 200;
        for (long time = 200L; time < 219L; time++) {
            assertTrue(trail.needsStep(time));
            trail.step(time);
            int now = alpha(trail.shown[CELL]);
            assertTrue(now < last && now > 0, "alpha " + now + " after " + last);
            assertFalse(trail.isEmpty());
            last = now;
        }
        trail.step(219L);
        assertTrue(trail.isEmpty());
    }

    /** A chimney that emits for 10 ticks and stops for 10. */
    @Test
    void risingSmokeHasNoGaps() {
        GasTrail trail = new GasTrail();
        for (int tick = 0; tick < 200; tick++) {
            if (tick % 10 == 0) {
                trail.aim(tick % 20 == 0 ? with(CELL, GAS) : new int[GasTrail.CELLS], tick);
            }
            trail.step(tick);
            assertTrue(tick < 4 || alpha(trail.shown[CELL]) >= 100, "tick " + tick + ": " + alpha(trail.shown[CELL]));
        }
    }

    @Test
    void levelAndLightChangeAtOnce() {
        GasTrail trail = new GasTrail();
        trail.snap(with(CELL, GAS));
        trail.aim(with(CELL, 0x64141414), 10L);
        assertEquals(0x64141414, trail.shown[CELL]);
        assertFalse(trail.needsStep(10L));
    }

    @Test
    void skippedTicksCatchUp() {
        GasTrail each = new GasTrail();
        GasTrail late = new GasTrail();
        for (GasTrail trail : new GasTrail[] {each, late}) {
            trail.snap(with(CELL, GAS));
            trail.aim(new int[GasTrail.CELLS], 0L);
        }
        for (long time = 0L; time <= 12L; time++) {
            each.step(time);
        }
        late.step(12L);
        assertEquals(each.shown[CELL], late.shown[CELL]);
    }

    @Test
    void gasComingBackKeepsTheTrail() {
        GasTrail trail = new GasTrail();
        trail.snap(with(CELL, GAS));
        trail.aim(new int[GasTrail.CELLS], 0L);
        trail.step(9L);
        int half = alpha(trail.shown[CELL]);
        trail.aim(with(CELL, GAS), 10L);
        trail.step(10L);
        assertTrue(alpha(trail.shown[CELL]) > half);
        trail.step(14L);
        assertEquals(GAS, trail.shown[CELL]);
    }
}
