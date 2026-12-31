package com.volatilelib.mod.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.volatilelib.mod.core.sim.GasGrid;
import com.volatilelib.mod.core.sim.TestGases;
import java.util.HashSet;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class GasReaderTest {
    private static final int GRAY = TestGases.id(TestGases.HEAVY);
    private static final int GREEN = TestGases.id(TestGases.POISON);

    private final GasGrid grid = new GasGrid();

    @Test
    void cleanAir() {
        assertSame(GasReading.CLEAN, GasReader.read(grid, 5, 5, 5));
        // Another cell of the same section
        grid.add(6, 5, 5, GRAY, 500);
        assertSame(GasReading.CLEAN, GasReader.read(grid, 5, 5, 5));
    }

    @Test
    void readsMixedCell() {
        grid.add(-3, 70, 9, GRAY, 600, 100);
        grid.add(-3, 70, 9, GREEN, 200, 20);
        GasReading reading = GasReader.read(grid, -3, 70, 9);
        assertEquals(2, reading.gases().size());
        assertEquals(0.6f, reading.fractionOf(TestGases.HEAVY), 1e-6f);
        assertEquals(0.2f, reading.fractionOf(TestGases.POISON), 1e-6f);
        assertEquals(0f, reading.fractionOf(TestGases.LETHAL));
        // (600 * 100 + 200 * 20) / 800 = 80 above ambient
        assertEquals(100, reading.celsius());
        // Not full
        assertEquals(1f, reading.pressure());
    }

    @Test
    void gasWarmsThePlaceByItsShareOfTheCell() {
        assertEquals(0f, GasReader.heat(grid, 1, 1, 1));
        grid.add(1, 1, 1, GRAY, 100, 300);
        assertEquals(30f, GasReader.heat(grid, 1, 1, 1), 1e-4f);
        grid.add(1, 1, 1, GREEN, 100, 0);
        assertEquals(30f, GasReader.heat(grid, 1, 1, 1), 1e-4f);
        grid.add(2, 1, 1, GRAY, 1000, 300);
        assertEquals(300f, GasReader.heat(grid, 2, 1, 1), 1e-4f);
        grid.add(3, 1, 1, GRAY, 2500, 300);
        assertEquals(300f, GasReader.heat(grid, 3, 1, 1), 1e-4f);
    }

    @Test
    void readsPressure() {
        grid.add(0, 0, 0, GRAY, 2000);
        grid.add(0, 0, 0, GREEN, 500);
        GasReading reading = GasReader.read(grid, 0, 0, 0);
        assertEquals(2.5f, reading.pressure(), 1e-6f);
        assertEquals(2f, reading.fractionOf(TestGases.HEAVY), 1e-6f);
    }

    @Test
    void visitsEveryCellOnceFromInsideOut() {
        BlockPos center = new BlockPos(-2, 63, 15);
        int radius = 3;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-5, -5, -5), center.offset(5, 5, 5))) {
            grid.add(pos.getX(), pos.getY(), pos.getZ(), GRAY, 100);
        }
        Set<BlockPos> seen = new HashSet<>();
        int[] last = {0};
        Optional<GasHit> hit = GasReader.nearest(grid, center, radius, h -> {
            assertTrue(seen.add(h.pos()), "repetida: " + h.pos());
            assertTrue(h.distance() >= last[0]);
            assertEquals(chebyshev(center, h.pos()), h.distance());
            last[0] = h.distance();
            return false;
        });
        assertTrue(hit.isEmpty());
        assertEquals(7 * 7 * 7, seen.size());
    }

    @Test
    void findsNearestAsBruteForce() {
        Random random = new Random(42);
        for (int i = 0; i < 60; i++) {
            grid.add(
                    random.nextInt(40) - 20,
                    random.nextInt(40) - 20,
                    random.nextInt(40) - 20,
                    random.nextBoolean() ? GRAY : GREEN,
                    50 + random.nextInt(900));
        }
        for (int i = 0; i < 200; i++) {
            BlockPos center = new BlockPos(random.nextInt(40) - 20, random.nextInt(40) - 20, random.nextInt(40) - 20);
            int radius = random.nextInt(9);
            int best = -1;
            for (BlockPos pos : BlockPos.betweenClosed(
                    center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
                int distance = chebyshev(center, pos);
                if (grid.amountOf(pos.getX(), pos.getY(), pos.getZ(), GREEN) >= 300 && (best < 0 || distance < best)) {
                    best = distance;
                }
            }
            Optional<GasHit> hit = GasReader.nearest(
                    grid,
                    center,
                    radius,
                    h -> h.gas().behavior() == TestGases.POISON && h.gas().fraction() >= 0.3f);
            assertEquals(best, hit.map(GasHit::distance).orElse(-1));
        }
    }

    private static int chebyshev(BlockPos a, BlockPos b) {
        return Math.max(
                Math.abs(a.getX() - b.getX()), Math.max(Math.abs(a.getY() - b.getY()), Math.abs(a.getZ() - b.getZ())));
    }
}
