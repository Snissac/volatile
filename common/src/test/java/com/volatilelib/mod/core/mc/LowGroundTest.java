package com.volatilelib.mod.core.mc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LowGroundTest {
    @Test
    void flatGroundIsLowAtAnyAltitude() {
        assertEquals(0, new LowGround((x, z) -> 64).rise(3, 64, -7, 32, 0));
        assertEquals(0, new LowGround((x, z) -> 180).rise(3, 180, -7, 32, 0));
        assertEquals(5, new LowGround((x, z) -> 180).rise(3, 185, -7, 32, 0));
        assertEquals(0, new LowGround((x, z) -> 64).rise(3, 20, -7, 32, 0));
    }

    @Test
    void aSlopeRisesAboveTheValley() {
        // Flat up to x = 0, then a slope of 1/2
        LowGround ground = new LowGround((x, z) -> 64 + Math.max(0, x / 2));
        assertEquals(0, ground.rise(-40, 64, 0, 32, 0));
        assertEquals(5, ground.rise(10, 69, 0, 32, 0));
        assertTrue(ground.rise(60, 94, 0, 32, 0) > 10);
    }

    @Test
    void aSingleWellIsNotAValley() {
        assertEquals(0, new LowGround((x, z) -> x > 30 && Math.abs(z) < 3 ? 5 : 64).rise(2, 64, 2, 32, 0));
    }

    @Test
    void unloadedGroundIsIgnored() {
        assertEquals(6, new LowGround((x, z) -> x < 0 ? LowGround.UNKNOWN : 64).rise(2, 70, 2, 32, 0));
        assertEquals(0, new LowGround((x, z) -> LowGround.UNKNOWN).rise(2, 70, 2, 32, 0));
    }

    @Test
    void looksAgainLater() {
        int[] height = {64};
        LowGround ground = new LowGround((x, z) -> height[0]);
        assertEquals(6, ground.rise(0, 70, 0, 32, 1000));
        height[0] = 70;
        assertEquals(6, ground.rise(0, 70, 0, 32, 1100));
        assertEquals(0, ground.rise(0, 70, 0, 32, 1200));
        assertEquals(0, ground.rise(0, 70, 0, 16, 1200));
    }
}
