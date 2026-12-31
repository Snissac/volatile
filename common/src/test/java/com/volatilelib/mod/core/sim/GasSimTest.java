package com.volatilelib.mod.core.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.volatilelib.mod.core.GasProperties;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class GasSimTest {
    private static final int GRAY = TestGases.id(TestGases.HEAVY);
    private static final int YELLOW = TestGases.id(TestGases.EXPLOSIVE);
    private static final int LIGHT = TestGases.id(TestGases.LIGHT);

    /** A sealed box. */
    private static class Box implements GasWorld {
        final int size;
        final Set<Long> extraSolid = new HashSet<>();
        final Map<Long, Integer> ducts = new HashMap<>();
        boolean sky;
        final List<Integer> leaks = new ArrayList<>();
        final long[] lost = new long[4];
        int top = Integer.MAX_VALUE;

        Box(int size) {
            this.size = size;
        }

        static long key(int x, int y, int z) {
            return (x & 0xFFFFL) << 32 | (y & 0xFFFFL) << 16 | (z & 0xFFFFL);
        }

        @Override
        public int kind(int x, int y, int z) {
            if (extraSolid.contains(key(x, y, z))) {
                return BLOCKED;
            }
            Integer duct = ducts.get(key(x, y, z));
            if (duct != null) {
                return duct;
            }
            return x >= 0 && y >= 0 && z >= 0 && x < size && y < size && z < size ? AIR : BLOCKED;
        }

        @Override
        public boolean ignitionNear(int x, int y, int z, int range) {
            return false;
        }

        @Override
        public boolean openToSky(int x, int y, int z) {
            return sky;
        }

        float cooledBy;

        @Override
        public float airCooledBy(int x, int y, int z) {
            return cooledBy;
        }

        float windX;
        float windZ;
        int simulatedTo = Integer.MAX_VALUE;

        @Override
        public float windX(int x, int y, int z) {
            return windX;
        }

        @Override
        public float windZ(int x, int y, int z) {
            return windZ;
        }

        @Override
        public boolean simulates(int cx, int cz) {
            return cx <= simulatedTo;
        }

        @Override
        public boolean nearWorldTop(int y) {
            return y >= top;
        }

        @Override
        public void dissipated(int x, int y, int z, int gasId, int volume, int cause) {
            lost[cause] += volume;
        }

        @Override
        public void gasLeak(int x, int y, int z, int kind, float strength) {
            leaks.add(kind);
        }

        @Override
        public void explode(int x, int y, int z, float power) {}

        @Override
        public void placeFire(int x, int y, int z) {}

        @Override
        public void removeFire(int x, int y, int z) {}

        @Override
        public void smoke(int x, int y, int z) {}

        @Override
        public void gasParticles(int x, int y, int z, int count) {}
    }

    private final GasGrid grid = new GasGrid();

    /** Heat tests use a faster cooling. */
    @AfterEach
    void restoreCooling() {
        GasProperties.heatCoolingShift = 9;
    }

    private void run(GasSim sim, int cycles) {
        for (int c = 1; c <= cycles; c++) {
            grid.tick++;
            sim.blow(grid.columns.values());
            for (GasGrid.Column column : grid.columns.values().toArray(new GasGrid.Column[0])) {
                sim.tickColumn(column, c);
            }
        }
    }

    private long total() {
        long sum = 0;
        for (GasGrid.Column column : grid.columns.values()) {
            for (GasSection section : column.sections.values()) {
                for (int i = 0; i < section.count; i++) {
                    sum += section.amount[i] + section.pending[i];
                }
            }
        }
        return sum;
    }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, int gas, int amount) {
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    grid.add(x, y, z, gas, amount);
                }
            }
        }
    }

    private int lowestY(int size) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                for (int z = 0; z < size; z++) {
                    if (grid.gasAt(x, y, z) != 0) {
                        return y;
                    }
                }
            }
        }
        return -1;
    }

    /** Places a chimney in the center of the box. */
    private static void chimney(Box box, int y0, int y1) {
        for (int y = y0; y <= y1; y++) {
            box.ducts.put(Box.key(4, y, 4), GasWorld.duct(3));
        }
    }

    private long inChimney(int gas) {
        long sum = 0;
        for (int y = 0; y < 9; y++) {
            sum += grid.amountOf(4, y, 4, gas);
        }
        return sum;
    }

    @Test
    void ductLetsGasOutOnlyByTheEnds() {
        Box box = new Box(9);
        chimney(box, 1, 5);
        GasSim sim = new GasSim(grid, box, new Random(1));
        grid.add(4, 1, 4, LIGHT, 1000);
        for (int c = 0; c < 200; c++) {
            run(sim, 1);
            for (int y = 0; y <= 5; y++) {
                assertEquals(
                        0,
                        grid.amountOf(3, y, 4, LIGHT) + grid.amountOf(4, y, 5, LIGHT),
                        "leaked at " + y + " in cycle " + c);
            }
        }
        assertEquals(1000, total());
        assertEquals(
                1000,
                total()
                        - inChimney(LIGHT)
                        + grid.amountOf(4, 8, 4, LIGHT)
                        + grid.amountOf(4, 7, 4, LIGHT)
                        + grid.amountOf(4, 6, 4, LIGHT));
    }

    @Test
    void closedDuctKeepsGasInAndOut() {
        Box box = new Box(9);
        chimney(box, 1, 5);
        box.extraSolid.add(Box.key(4, 0, 4));
        box.extraSolid.add(Box.key(4, 6, 4));
        GasSim sim = new GasSim(grid, box, new Random(1));
        grid.add(4, 2, 4, LIGHT, 2500);
        fill(3, 1, 3, 3, 3, 5, GRAY, 900);
        run(sim, 400);
        assertEquals(2500, inChimney(LIGHT));
        assertEquals(0, inChimney(GRAY));
        assertEquals(2500 + 9 * 900, total());
    }

    @Test
    void removedDuctOpensAgain() {
        Box box = new Box(9);
        chimney(box, 1, 5);
        box.extraSolid.add(Box.key(4, 0, 4));
        box.extraSolid.add(Box.key(4, 6, 4));
        GasSim sim = new GasSim(grid, box, new Random(1));
        grid.add(4, 3, 4, GRAY, 3000);
        run(sim, 100);
        assertEquals(3000, inChimney(GRAY));
        box.ducts.clear();
        grid.wakeAround(4, 1, 4);
        grid.wakeAround(4, 3, 4);
        run(sim, 200);
        assertTrue(inChimney(GRAY) < 1000, "still " + inChimney(GRAY));
        assertEquals(3000, total());
    }

    @Test
    void everyLossIsReported() {
        Box open = new Box(12);
        open.sky = true;
        open.top = 11;
        fill(3, 3, 3, 8, 6, 8, LIGHT, 700);
        fill(0, 0, 0, 2, 0, 2, GRAY, 300);
        long before = total();
        run(new GasSim(grid, open, new Random(3)), 400);
        assertTrue(open.lost[GasWorld.LOST_TO_SKY] > 0, "nothing reached the sky");
        assertEquals(before, total() + open.lost[0] + open.lost[1] + open.lost[2]);
    }

    @Test
    void burningIsReported() {
        Box box = new Box(8) {
            @Override
            public boolean ignitionNear(int x, int y, int z, int range) {
                return true;
            }
        };
        fill(1, 0, 1, 6, 3, 6, YELLOW, 800);
        long before = total();
        run(new GasSim(grid, box, new Random(4)), 400);
        assertTrue(box.lost[GasWorld.LOST_TO_FIRE] > 0, "nothing burned");
        assertEquals(before, total() + box.lost[0] + box.lost[1] + box.lost[2]);
    }

    @Test
    void volumeIsConservedInSealedBox() {
        GasSim sim = new GasSim(grid, new Box(10), new Random(1));
        // Large enough not to disappear
        fill(2, 6, 2, 7, 9, 7, GRAY, 1000);
        long before = total();
        run(sim, 300);
        assertTrue(total() > before * 0.95, "left " + total() + " of " + before);
        assertEquals(0, lowestY(10), "dense gas settles at the bottom");
    }

    @Test
    void fullPoolComesToRest() {
        GasSim sim = new GasSim(grid, new Box(6), new Random(2));
        fill(0, 0, 0, 5, 1, 5, GRAY, 1000);
        long before = total();
        run(sim, 300);
        assertEquals(before, total());
    }

    @Test
    void heavyGasSinksThroughLighterGas() {
        GasSim sim = new GasSim(grid, new Box(8), new Random(3));
        fill(0, 0, 0, 7, 3, 7, YELLOW, 1000);
        fill(0, 4, 0, 7, 7, 7, GRAY, 1000);
        long before = total();
        run(sim, 120);
        assertEquals(before, total());
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                assertEquals(GRAY, grid.gasAt(x, 0, z), "gray at the bottom");
                assertEquals(YELLOW, grid.gasAt(x, 7, z), "yellow on top");
            }
        }
    }

    @Test
    void lightGasRisesToCeiling() {
        GasSim sim = new GasSim(grid, new Box(8), new Random(4));
        fill(3, 0, 3, 4, 1, 4, LIGHT, 1000);
        run(sim, 100);
        int top = 0;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                for (int z = 0; z < 8; z++) {
                    if (grid.gasAt(x, y, z) == LIGHT) {
                        top = y;
                    }
                }
            }
        }
        assertEquals(7, top);
    }

    @Test
    void blockPlacedInGasDisplacesVolume() {
        Box box = new Box(6);
        GasSim sim = new GasSim(grid, box, new Random(5));
        fill(0, 0, 0, 5, 2, 5, GRAY, 500);
        long before = total();
        box.extraSolid.add(Box.key(2, 1, 2));
        sim.displaceAt(2, 1, 2);
        assertEquals(0, grid.gasAt(2, 1, 2));
        assertEquals(before, total());
    }

    @Test
    void restingPoolLeaksThroughNewHole() {
        Box box = new Box(6);
        GasSim sim = new GasSim(grid, box, new Random(6));
        for (int x = 0; x < 6; x++) {
            for (int z = 0; z < 6; z++) {
                box.extraSolid.add(Box.key(x, 2, z));
            }
        }
        fill(0, 3, 0, 5, 4, 5, GRAY, 1000);
        run(sim, 200);
        assertEquals(3, lowestY(6));
        box.extraSolid.remove(Box.key(3, 2, 3));
        grid.wakeAround(3, 2, 3);
        run(sim, 40);
        assertTrue(lowestY(6) < 3, "gas should leak right after waking up");
    }

    private long totalOf(int gas) {
        long sum = 0;
        for (GasGrid.Column column : grid.columns.values()) {
            for (GasSection section : column.sections.values()) {
                for (int i = 0; i < section.count; i++) {
                    if (section.gas[i] == gas) {
                        sum += section.amount[i] + section.pending[i];
                    }
                }
            }
        }
        return sum;
    }

    @Test
    void cellHoldsSeveralGasesAndRemovalKeepsTheOthers() {
        assertTrue(grid.add(1, 1, 1, GRAY, 300));
        assertTrue(grid.add(1, 1, 1, YELLOW, 500));
        assertTrue(grid.add(1, 1, 1, LIGHT, 100));
        assertTrue(grid.add(2, 1, 1, GRAY, 50));
        assertTrue(!grid.add(1, 1, 1, GRAY, 10), "the same gas in the same cell adds no entry");
        assertEquals(900, grid.cellTotal(1, 1, 1));
        assertEquals(YELLOW, grid.gasAt(1, 1, 1), "gasAt returns the strongest");

        GasSection section = grid.section(1, 1, 1);
        int cell = GasSection.index(1, 1, 1);
        grid.remove(section, section.slotOf(cell, YELLOW), 1, 1, 1);
        assertEquals(0, grid.amountOf(1, 1, 1, YELLOW));
        assertEquals(300, grid.amountOf(1, 1, 1, GRAY));
        assertEquals(100, grid.amountOf(1, 1, 1, LIGHT));
        assertEquals(50, grid.amountOf(2, 1, 1, GRAY), "the swapped slot stays in the right place");
    }

    @Test
    void heavySlidesUnderLighterSideBySide() {
        // Each gas fills half of the box
        GasSim sim = new GasSim(grid, new Box(12), new Random(8));
        fill(0, 0, 0, 5, 11, 11, GRAY, 1000);
        fill(6, 0, 0, 11, 11, 11, YELLOW, 1000);
        long grayBefore = totalOf(GRAY);
        long yellowBefore = totalOf(YELLOW);
        run(sim, 600);
        assertEquals(grayBefore, totalOf(GRAY), "gray conserved");
        assertEquals(yellowBefore, totalOf(YELLOW), "yellow conserved");
        assertTrue(
                grid.amountOf(11, 0, 5, GRAY) > 800,
                "gray should reach the bottom of the other side: " + grid.amountOf(11, 0, 5, GRAY));
        assertTrue(
                grid.amountOf(0, 11, 5, YELLOW) > 800,
                "yellow should reach the ceiling of the other side: " + grid.amountOf(0, 11, 5, YELLOW));
    }

    @Test
    void thinFilmSinksWithoutLiftingTheMass() {
        // A thin film of gray over 4 full layers of yellow
        GasSim sim = new GasSim(grid, new Box(8), new Random(9));
        fill(0, 0, 0, 7, 3, 7, YELLOW, 1000);
        fill(0, 4, 0, 7, 4, 7, GRAY, 100);
        long grayBefore = totalOf(GRAY);
        run(sim, 300);
        assertTrue(totalOf(GRAY) > grayBefore * 0.9, "left " + totalOf(GRAY) + " of " + grayBefore);
        long bottom = 0;
        long top = 0;
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                bottom += grid.amountOf(x, 0, z, GRAY);
                top += grid.cellTotal(x, 5, z);
            }
        }
        assertTrue(bottom > totalOf(GRAY) * 0.8, "gray should be at the bottom: " + bottom + " of " + totalOf(GRAY));
        assertEquals(0, top, "the mass does not rise a whole layer");
    }

    @Test
    void mixedCellsNeverExceedCapacityAtRest() {
        GasSim sim = new GasSim(grid, new Box(6), new Random(10));
        fill(0, 3, 0, 5, 5, 5, GRAY, 1000);
        fill(0, 0, 0, 5, 2, 5, LIGHT, 1000);
        run(sim, 300);
        for (int x = 0; x < 6; x++) {
            for (int y = 0; y < 6; y++) {
                for (int z = 0; z < 6; z++) {
                    // Small amounts may be merged into a full neighbor
                    assertTrue(
                            grid.cellTotal(x, y, z) <= 1050,
                            "cell " + x + "," + y + "," + z + " with " + grid.cellTotal(x, y, z));
                }
            }
        }
    }

    @Test
    void thinGasStaysUnderRoofAndEvaporatesUnderSky() {
        GasGrid roofed = new GasGrid();
        GasGrid open = new GasGrid();
        roofed.add(2, 0, 2, GRAY, 40);
        open.add(2, 0, 2, GRAY, 40);
        Box under = new Box(5);
        Box sky = new Box(5);
        sky.sky = true;
        GasSim roofedSim = new GasSim(roofed, under, new Random(13));
        GasSim openSim = new GasSim(open, sky, new Random(13));
        for (int c = 1; c <= 200; c++) {
            roofed.tick++;
            open.tick++;
            for (GasGrid.Column column : roofed.columns.values().toArray(new GasGrid.Column[0])) {
                roofedSim.tickColumn(column, c);
            }
            for (GasGrid.Column column : open.columns.values().toArray(new GasGrid.Column[0])) {
                openSim.tickColumn(column, c);
            }
        }
        assertEquals(40, roofed.cellTotal(2, 0, 2), "under a roof the wisp stays");
        assertEquals(0, open.cellTotal(2, 0, 2), "under open sky the wisp vanishes");
    }

    @Test
    void smallEmissionsAccumulateUnderRoof() {
        // Small puffs, as released by sources
        GasSim sim = new GasSim(grid, new Box(8), new Random(14));
        for (int c = 1; c <= 200; c++) {
            int amount = grid.amountOf(4, 7, 4, GRAY);
            if (amount == 0) {
                grid.add(4, 7, 4, GRAY, 50);
            } else {
                GasSection section = grid.section(4, 7, 4);
                section.pending[section.slotOf(GasSection.index(4, 7, 4), GRAY)] += 50;
            }
            grid.tick++;
            sim.blow(grid.columns.values());
            for (GasGrid.Column column : grid.columns.values().toArray(new GasGrid.Column[0])) {
                sim.tickColumn(column, c);
            }
        }
        assertTrue(total() > 200 * 50 * 0.98, "left " + total() + " of " + 200 * 50);
        assertTrue(grid.cellTotal(4, 0, 4) > 0, "dense gas reaches the floor");
    }

    /** Runs a cycle every 5 ticks and a pressure pass every tick, like the game. */
    private void runTicks(GasSim sim, int ticks) {
        for (int t = 1; t <= ticks; t++) {
            grid.tick++;
            sim.blow(grid.columns.values());
            for (GasGrid.Column column : grid.columns.values().toArray(new GasGrid.Column[0])) {
                if (t % 5 == 0) {
                    sim.tickColumn(column, t / 5);
                }
                if (column.pressureActive) {
                    sim.tickPressure(column);
                }
            }
        }
    }

    /** Two rooms connected by a closed hole, with compressed gas in the lower one. */
    private Box pocketBelowEmptyChamber(int pressure) {
        Box box = new Box(10);
        for (int x = 0; x < 10; x++) {
            for (int z = 0; z < 10; z++) {
                box.extraSolid.add(Box.key(x, 4, z));
            }
        }
        fill(0, 0, 0, 9, 3, 9, GRAY, pressure);
        return box;
    }

    private int highestWithGas(int size) {
        for (int y = size - 1; y >= 0; y--) {
            for (int x = 0; x < size; x++) {
                for (int z = 0; z < size; z++) {
                    if (grid.cellTotal(x, y, z) > 0) {
                        return y;
                    }
                }
            }
        }
        return -1;
    }

    private int hottest() {
        int max = 0;
        for (GasGrid.Column column : grid.columns.values()) {
            for (GasSection section : column.sections.values()) {
                for (int i = 0; i < section.count; i++) {
                    max = Math.max(max, section.heat[i]);
                }
            }
        }
        return max;
    }

    @Test
    void hotHeavyGasRisesThenCoolsAndSinks() {
        GasProperties.heatCoolingShift = 6;
        GasSim sim = new GasSim(grid, new Box(10), new Random(19));
        grid.add(5, 0, 5, GRAY, 800, 600);
        grid.add(4, 0, 5, GRAY, 800, 600);
        long before = total();
        run(sim, 12);
        assertEquals(9, highestWithGas(10), "hot gas rises to the ceiling");
        run(sim, 2000);
        assertEquals(0, hottest(), "cools down to ambient");
        assertEquals(0, lowestY(10), "cold gas returns to the floor");
        assertEquals(before, total());
    }

    @Test
    void hotGasLeavesThroughChimney() {
        // A room of 7x5x7 with a shaft in the ceiling and a hot source on the floor
        Box box = new Box(12);
        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 12; z++) {
                if (x != 3 || z != 3) {
                    for (int y = 5; y < 12; y++) {
                        box.extraSolid.add(Box.key(x, y, z));
                    }
                }
            }
        }
        GasSim sim = new GasSim(grid, box, new Random(23));
        int duct = 0;
        for (int c = 1; c <= 120; c++) {
            if (grid.amountOf(3, 0, 3, GRAY) == 0) {
                grid.add(3, 0, 3, GRAY, 150, 300);
            } else {
                GasSection section = grid.section(3, 0, 3);
                int s = section.slotOf(GasSection.index(3, 0, 3), GRAY);
                section.pending[s] += 150;
                section.pendingHeat[s] += 150L * 300;
            }
            grid.tick++;
            sim.blow(grid.columns.values());
            for (GasGrid.Column column : grid.columns.values().toArray(new GasGrid.Column[0])) {
                sim.tickColumn(column, c);
            }
            for (int y = 5; y < 12; y++) {
                duct = Math.max(duct, grid.cellTotal(3, y, 3));
            }
        }
        assertTrue(duct > 0, "hot gas should enter the duct");
    }

    @Test
    void mistStaysInTheColdAndEvaporatesAsItWarms() {
        int mist = TestGases.id(TestGases.MIST);
        Box box = new Box(12);
        box.sky = true;
        box.cooledBy = 6f;
        GasSim sim = new GasSim(grid, box, new Random(5));
        fill(0, 0, 0, 11, 2, 11, mist, 120);
        int cells = 12 * 12 * 3;
        // Fades out gradually
        assertEquals(12, GasGrid.level(mist, 120));
        assertEquals(4, GasGrid.level(mist, 40));
        assertEquals(15, GasGrid.level(TestGases.id(TestGases.HEAVY), 1000));
        run(sim, 400);
        assertEquals(cells * 120L, volume(mist));
        assertEquals(cells, cells(mist));
        box.cooledBy = 1f;
        run(sim, 100);
        long slow = volume(mist);
        assertTrue(slow < cells * 120L && slow > cells * 90L, "1 degree past: " + slow);
        box.cooledBy = -5f;
        run(sim, 250);
        assertEquals(0L, volume(mist));
        assertEquals(cells * 120L, box.lost[GasWorld.LOST_TO_WARMTH]);
    }

    /** Returns the mean position of the gas. */
    private double[] center() {
        double[] sum = new double[3];
        for (GasGrid.Column column : grid.columns.values()) {
            for (GasSection section : column.sections.values()) {
                for (int i = 0; i < section.count; i++) {
                    double volume = section.amount[i] + section.pending[i];
                    sum[0] += volume * (section.sx << 4 | section.index[i] & 15);
                    sum[1] += volume * (section.sy << 4 | section.index[i] >> 8 & 15);
                    sum[2] += volume * (section.sz << 4 | section.index[i] >> 4 & 15);
                }
            }
        }
        double total = Math.max(1, total());
        return new double[] {sum[0] / total, sum[1] / total, sum[2] / total};
    }

    /** Returns how far heavy gas on the floor moves in 15 seconds. */
    private double[] blowPuddle(Box box, int gas, float windX, float windZ) {
        GasSim sim = new GasSim(grid, box, new Random(8));
        fill(30, 0, 30, 35, 0, 35, gas, 900);
        double[] before = center();
        box.windX = windX;
        box.windZ = windZ;
        run(sim, 60);
        double[] after = center();
        return new double[] {after[0] - before[0], after[2] - before[2]};
    }

    @Test
    void windCarriesTheCloudAtItsSpeed() {
        Box box = new Box(96);
        box.sky = true;
        double[] moved = blowPuddle(box, GRAY, 1f, -0.5f);
        assertEquals(15.0, moved[0], 1.5);
        assertEquals(-7.5, moved[1], 1.5);
        assertEquals(36 * 900L, total() + box.lost[GasWorld.LOST_TO_SKY] + box.lost[GasWorld.LOST_TO_AIR]);
    }

    /** Returns the number of cells and the largest volume after 15 seconds of wind. */
    private int[] blowWideCloud(float windX) {
        GasGrid cloud = new GasGrid();
        Box box = new Box(160);
        box.sky = true;
        box.windX = windX;
        GasSim sim = new GasSim(cloud, box, new Random(8));
        for (int x = 20; x < 60; x++) {
            for (int z = 20; z < 60; z++) {
                cloud.add(x, 0, z, GRAY, 400);
            }
        }
        for (int c = 1; c <= 60; c++) {
            cloud.tick++;
            sim.blow(cloud.columns.values());
            for (GasGrid.Column column : cloud.columns.values().toArray(new GasGrid.Column[0])) {
                sim.tickColumn(column, c);
            }
        }
        int cells = 0;
        int fullest = 0;
        int holes = 0;
        for (GasGrid.Column column : cloud.columns.values()) {
            for (GasSection section : column.sections.values()) {
                cells += section.count;
                for (int i = 0; i < section.count; i++) {
                    fullest = Math.max(fullest, section.amount[i] + section.pending[i]);
                }
            }
        }
        int shift = Math.round(windX * 15f);
        for (int x = 24 + shift; x < 56 + shift; x++) {
            for (int z = 24; z < 56; z++) {
                holes += cloud.cellTotal(x, 0, z) == 0 ? 1 : 0;
            }
        }
        return new int[] {cells, fullest, holes};
    }

    @Test
    void windKeepsTheCloudInOnePiece() {
        int[] still = blowWideCloud(0f);
        for (float wind : new float[] {1f, 3f}) {
            int[] blown = blowWideCloud(wind);
            String seen = "wind " + wind + ": still " + Arrays.toString(still) + ", blown " + Arrays.toString(blown);
            System.out.println(seen);
            assertTrue(blown[0] < still[0] * 1.25, seen);
            assertTrue(blown[1] < still[1] * 1.5, seen);
            assertTrue(blown[2] <= still[2] + 10, seen);
        }
    }

    @Test
    void shelteredGasStaysInPlace() {
        double[] moved = blowPuddle(new Box(96), GRAY, 3f, 3f);
        assertEquals(0.0, moved[0], 0.5);
        assertEquals(0.0, moved[1], 0.5);
    }

    @Test
    void cohesionSlowsTheGasDown() {
        Box box = new Box(96);
        box.sky = true;
        // With a cohesion of 0.8, it moves at a fifth of the wind speed
        double[] moved = blowPuddle(box, YELLOW, 2f, 0f);
        assertEquals(6.0, moved[0], 1.5);
    }

    @Test
    void windNeverMovesMoreThanOneBlockPerCycle() {
        Box box = new Box(128);
        box.sky = true;
        double[] moved = blowPuddle(box, GRAY, 40f, 0f);
        assertTrue(moved[0] <= 62.0 && moved[0] > 50.0, "moved " + moved[0]);
    }

    @Test
    void wallStopsTheWind() {
        Box box = new Box(40);
        box.sky = true;
        blowPuddle(box, GRAY, 4f, 0f);
        assertEquals(36 * 900L, total() + box.lost[GasWorld.LOST_TO_SKY] + box.lost[GasWorld.LOST_TO_AIR]);
        assertTrue(center()[0] > 34.0, "center " + center()[0]);
    }

    @Test
    void gasLeavesTheSimulatedAreaInsteadOfPilingUp() {
        Box box = new Box(96);
        box.sky = true;
        box.simulatedTo = 2;
        blowPuddle(box, GRAY, 4f, 0f);
        assertEquals(36 * 900L, total() + box.lost[GasWorld.LOST_TO_SKY] + box.lost[GasWorld.LOST_TO_AIR]);
        // Only gas that spreads by itself may leave
        assertTrue(total() < 36 * 900L / 10, "left " + total());
    }

    @Test
    void hotSmokeLeansWithTheWind() {
        Box box = new Box(160);
        box.sky = true;
        box.windX = 2f;
        GasSim sim = new GasSim(grid, box, new Random(4));
        for (int x = 20; x <= 22; x++) {
            for (int z = 20; z <= 22; z++) {
                grid.add(x, 1, z, GRAY, 400, 900);
            }
        }
        run(sim, 40);
        double[] now = center();
        double lean = (now[0] - 21.0) / (now[1] - 1.0);
        // Rises 4 blocks per second and drifts 2
        assertTrue(lean > 0.4 && lean < 0.75, "lean " + lean + " at " + now[0] + ", " + now[1]);
    }

    @Test
    void strongWindClearsTheMistWithoutMovingIt() {
        int mist = TestGases.id(TestGases.MIST);
        Box box = new Box(12);
        box.sky = true;
        box.cooledBy = 6f;
        box.windX = 1.5f;
        GasSim sim = new GasSim(grid, box, new Random(5));
        fill(0, 0, 0, 11, 2, 11, mist, 120);
        long before = volume(mist);
        run(sim, 200);
        assertEquals(before, volume(mist));
        assertEquals(5.5, center()[0], 0.01);
        box.windX = 3f;
        run(sim, 330);
        // 1.2 degrees above the limit: half in 83 seconds
        assertTrue(
                volume(mist) > before * 0.4 && volume(mist) < before * 0.6, "left " + volume(mist) + " of " + before);
        box.sky = false;
        long sheltered = volume(mist);
        run(sim, 200);
        assertEquals(sheltered, volume(mist));
    }

    private long volume(int gas) {
        long total = 0L;
        for (GasGrid.Column column : grid.columns.values()) {
            for (GasSection section : column.sections.values()) {
                for (int i = 0; i < section.count; i++) {
                    total += section.gas[i] == gas ? section.amount[i] + section.pending[i] : 0;
                }
            }
        }
        return total;
    }

    private int cells(int gas) {
        int total = 0;
        for (GasGrid.Column column : grid.columns.values()) {
            for (GasSection section : column.sections.values()) {
                for (int i = 0; i < section.count; i++) {
                    total += section.gas[i] == gas ? 1 : 0;
                }
            }
        }
        return total;
    }

    @Test
    void freshAirFadesWithoutTakingOtherGas() {
        // A closed shaft with gray below and a mix above
        Box box = new Box(3);
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                for (int y = 0; y < 3; y++) {
                    if (x != 1 || z != 1 || y > 1) {
                        box.extraSolid.add(Box.key(x, y, z));
                    }
                }
            }
        }
        int fresh = TestGases.id(TestGases.FADING);
        grid.add(1, 0, 1, GRAY, 1000);
        grid.add(1, 1, 1, GRAY, 800);
        grid.add(1, 1, 1, fresh, 400);
        GasSim sim = new GasSim(grid, box, new Random(24));
        runTicks(sim, 60);
        assertEquals(1800, totalOf(GRAY), "the gray must not vanish along");
        assertEquals(400, totalOf(fresh), "sealed away from plain air, fresh air stays");
    }

    @Test
    void cooledGasGoesBackToRest() {
        GasProperties.heatCoolingShift = 4;
        GasSim sim = new GasSim(grid, new Box(4), new Random(20));
        fill(0, 0, 0, 3, 0, 3, GRAY, 1000);
        grid.section(0, 0, 0).heat[0] = 100;
        run(sim, 400);
        assertEquals(0, hottest());
        GasSection section = grid.section(0, 0, 0);
        for (int i = 0; i < section.count; i++) {
            assertTrue(section.streak[i] > 0, "a cold cell should be at rest");
        }
    }

    @Test
    void hotFlammableGasIgnitesWithoutFlameButColdDoesNot() {
        int flammable = TestGases.id(TestGases.FLAMMABLE);
        GasSim cold = new GasSim(grid, new Box(4), new Random(21));
        fill(0, 0, 0, 3, 0, 3, flammable, 1000);
        long before = total();
        run(cold, 40);
        assertEquals(before, total(), "cold and without a flame it does not burn");

        GasSection section = grid.section(0, 0, 0);
        for (int i = 0; i < section.count; i++) {
            section.heat[i] = 1500;
        }
        run(cold, 40);
        assertTrue(total() < before, "above the ignition point it should burn by itself");
    }

    @Test
    void heatDoesNotChangeVolumeWhenGasesSwap() {
        GasSim sim = new GasSim(grid, new Box(8), new Random(22));
        fill(0, 0, 0, 7, 3, 7, LIGHT, 1000);
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                for (int y = 4; y < 8; y++) {
                    grid.add(x, y, z, GRAY, 1000, 500);
                }
            }
        }
        long before = total();
        runTicks(sim, 800);
        assertEquals(before, total());
    }

    @Test
    void pressurePassDoesNotCreateVolumeWhileGasesSwap() {
        // The pressure pass runs during the exchanges, which shouldn't create volume
        GasSim sim = new GasSim(grid, new Box(8), new Random(18));
        fill(0, 0, 0, 7, 3, 7, YELLOW, 1000);
        fill(0, 4, 0, 7, 7, 7, GRAY, 1000);
        fill(0, 0, 0, 7, 0, 7, LIGHT, 300);
        long before = total();
        runTicks(sim, 600);
        assertTrue(total() <= before, "grew from " + before + " to " + total());
        assertTrue(total() > before * 0.999, "left " + total() + " of " + before);
    }

    @Test
    void compressedPocketRestsWithoutWork() {
        Box box = pocketBelowEmptyChamber(3000);
        GasSim sim = new GasSim(grid, box, new Random(15));
        long before = total();
        runTicks(sim, 40);
        assertEquals(before, total());
        for (GasGrid.Column column : grid.columns.values()) {
            assertTrue(!column.pressureActive, "without a pressure difference the pass turns off");
        }
        assertEquals(0, box.leaks.size(), "at rest it makes no sound");
        assertEquals(3000, grid.cellTotal(5, 2, 5));
    }

    @Test
    void openingAbovePushesHeavyGasUpQuickly() {
        Box box = pocketBelowEmptyChamber(4000);
        GasSim sim = new GasSim(grid, box, new Random(16));
        runTicks(sim, 20);
        box.extraSolid.remove(Box.key(5, 4, 5));
        grid.wakeAround(5, 4, 5);
        runTicks(sim, 5);
        int above = grid.cellTotal(5, 5, 5) + grid.cellTotal(5, 6, 5) + grid.cellTotal(5, 4, 5);
        assertTrue(above > 1000, "in 5 ticks dense gas should have risen through the hole: " + above);
    }

    @Test
    void compressedGasEqualizesAndSoundGetsWeaker() {
        Box box = pocketBelowEmptyChamber(4000);
        GasSim sim = new GasSim(grid, box, new Random(17));
        box.extraSolid.remove(Box.key(5, 4, 5));
        grid.wakeAround(5, 4, 5);
        long before = total();
        runTicks(sim, 800);
        assertTrue(total() > before * 0.99, "left " + total() + " of " + before);
        // A hole of one block empties slowly
        int low = grid.cellTotal(1, 0, 1);
        int high = grid.cellTotal(1, 8, 1);
        assertTrue(low < 3000 && high >= 900, "below " + low + ", above " + high);
        assertTrue(box.leaks.size() > 2, "should have made a sound while venting");
        assertEquals(GasWorld.LEAK_DECOMPRESSION, (int) box.leaks.get(0), "starts at the decompression");
        assertTrue(box.leaks.get(box.leaks.size() - 1) < GasWorld.LEAK_DECOMPRESSION, "ends weaker");
        assertTrue(box.leaks.contains(GasWorld.LEAK_HISS), "gas hisses through a hole of one block");
    }

    @Test
    void excessPassesThroughFullLayerToFreeSpace() {
        // Two full layers of gray, and yellow above the maximum in the lower one
        GasSim sim = new GasSim(grid, new Box(6), new Random(12));
        fill(0, 0, 0, 5, 1, 5, GRAY, 1000);
        fill(0, 0, 0, 5, 0, 5, YELLOW, 300);
        long before = total();
        run(sim, 400);
        assertTrue(total() > before * 0.99, "left " + total() + " of " + before);
        for (int x = 0; x < 6; x++) {
            for (int z = 0; z < 6; z++) {
                assertTrue(grid.cellTotal(x, 0, z) <= 1050, "bottom with " + grid.cellTotal(x, 0, z));
            }
        }
    }

    @Test
    void differentDensityDifferenceChangesSwapSpeed() {
        // Yellow (1.1) and green (1.0) have similar densities, so they exchange slowly
        GasGrid slowGrid = new GasGrid();
        GasGrid fastGrid = new GasGrid();
        int green = TestGases.id(TestGases.POISON);
        for (int x = 0; x < 4; x++) {
            for (int z = 0; z < 4; z++) {
                for (int y = 0; y < 4; y++) {
                    slowGrid.add(x, y, z, green, 1000);
                    fastGrid.add(x, y, z, green, 1000);
                    slowGrid.add(x, y + 4, z, YELLOW, 1000);
                    fastGrid.add(x, y + 4, z, GRAY, 1000);
                }
            }
        }
        GasWorld world = new Box(4) {
            @Override
            public int kind(int x, int y, int z) {
                return x >= 0 && z >= 0 && x < 4 && z < 4 && y >= 0 && y < 8 ? AIR : BLOCKED;
            }
        };
        GasSim slow = new GasSim(slowGrid, world, new Random(11));
        GasSim fast = new GasSim(fastGrid, world, new Random(11));
        for (int c = 1; c <= 8; c++) {
            slowGrid.tick++;
            fastGrid.tick++;
            for (GasGrid.Column column : slowGrid.columns.values().toArray(new GasGrid.Column[0])) {
                slow.tickColumn(column, c);
            }
            for (GasGrid.Column column : fastGrid.columns.values().toArray(new GasGrid.Column[0])) {
                fast.tickColumn(column, c);
            }
        }
        assertTrue(
                fastGrid.amountOf(1, 0, 1, GRAY) > slowGrid.amountOf(1, 0, 1, YELLOW),
                "gray " + fastGrid.amountOf(1, 0, 1, GRAY) + " against yellow " + slowGrid.amountOf(1, 0, 1, YELLOW));
    }

    @Test
    void negativeCoordinatesCrossSectionBorders() {
        grid.add(-1, 0, -1, GRAY, 1000);
        assertEquals(GRAY, grid.gasAt(-1, 0, -1));
        assertEquals(0, grid.gasAt(0, 0, -1));
        GasSim sim = new GasSim(
                grid,
                new Box(8) {
                    @Override
                    public int kind(int x, int y, int z) {
                        return Math.abs(x) < 8 && Math.abs(z) < 8 && y == 0 ? AIR : BLOCKED;
                    }
                },
                new Random(7));
        run(sim, 10);
        assertTrue(grid.gasAt(0, 0, -1) != 0 || grid.gasAt(-1, 0, 0) != 0 || grid.gasAt(0, 0, 0) != 0);
    }
}
