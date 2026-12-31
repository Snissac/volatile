package com.volatilelib.mod.core.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.volatilelib.mod.core.GasProperties;
import java.util.Random;
import org.junit.jupiter.api.Test;

class GasBodiesTest {
    private static final int GRAY = TestGases.id(TestGases.HEAVY);
    private static final int LIGHT = TestGases.id(TestGases.LIGHT);

    private final GasGrid grid = new GasGrid();
    private final World world = new World();
    private final GasSim sim = new GasSim(grid, world, new Random(7));
    private final GasBodies bodies = new GasBodies(grid, world);

    /** Air with a floor at y = 0. */
    private final class World implements GasWorld {
        long lost;

        @Override
        public int kind(int x, int y, int z) {
            return y < 0 || y > 200 || bodies.isWall(x, y, z) ? BLOCKED : AIR;
        }

        @Override
        public boolean ignitionNear(int x, int y, int z, int range) {
            return false;
        }

        @Override
        public boolean openToSky(int x, int y, int z) {
            return false;
        }

        @Override
        public void dissipated(int x, int y, int z, int gasId, int volume, int cause) {
            lost += volume;
        }

        @Override
        public void gasLeak(int x, int y, int z, int kind, float strength) {}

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

    /** A hollow box, without a roof if {@code open}. */
    private static GasBody cabin(int sizeX, int sizeY, int sizeZ, boolean open) {
        boolean[] solid = new boolean[sizeX * sizeY * sizeZ];
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    solid[(y * sizeZ + z) * sizeX + x] =
                            x == 0 || z == 0 || y == 0 || x == sizeX - 1 || z == sizeZ - 1 || y == sizeY - 1 && !open;
                }
            }
        }
        return new GasBody(sizeX, sizeY, sizeZ, solid);
    }

    /** The pose of a body at x, y, z, rotated around its center by yaw and then roll. */
    private static double[] pose(GasBody body, double x, double y, double z, double yaw, double roll) {
        double cy = Math.cos(yaw);
        double sy = Math.sin(yaw);
        double cr = Math.cos(roll);
        double sr = Math.sin(roll);
        double[] r = {cy, sy * sr, sy * cr, 0, 0, cr, -sr, 0, -sy, cy * sr, cy * cr, 0};
        double hx = body.sizeX / 2.0;
        double hy = body.sizeY / 2.0;
        double hz = body.sizeZ / 2.0;
        double[] at = {x + hx, y + hy, z + hz};
        for (int i = 0; i < 3; i++) {
            r[i * 4 + 3] = at[i] - (r[i * 4] * hx + r[i * 4 + 1] * hy + r[i * 4 + 2] * hz);
        }
        return r;
    }

    private void run(int cycles) {
        for (int c = 1; c <= cycles; c++) {
            grid.tick++;
            for (GasGrid.Column column : grid.columns.values().toArray(new GasGrid.Column[0])) {
                sim.tickColumn(column, c);
            }
            for (GasGrid.Column column : grid.columns.values().toArray(new GasGrid.Column[0])) {
                sim.tickPressure(column);
            }
        }
    }

    /** Returns the volume inside the body, or the total if it is null. */
    private long volume(GasBody body) {
        long sum = 0;
        for (GasGrid.Column column : grid.columns.values()) {
            for (GasSection section : column.sections.values()) {
                for (int i = 0; i < section.count; i++) {
                    int cell = section.index[i] & 0xFFFF;
                    if (body == null
                            || body.roomIn(
                                            section.sx << 4 | cell & 15,
                                            section.sy << 4 | cell >> 8,
                                            section.sz << 4 | cell >> 4 & 15)
                                    > 0) {
                        sum += section.amount[i] + section.pending[i];
                    }
                }
            }
        }
        return sum;
    }

    private long inWalls() {
        long sum = 0;
        for (GasGrid.Column column : grid.columns.values()) {
            for (GasSection section : column.sections.values()) {
                for (int i = 0; i < section.count; i++) {
                    int cell = section.index[i] & 0xFFFF;
                    if (bodies.isWall(
                            section.sx << 4 | cell & 15,
                            section.sy << 4 | cell >> 8,
                            section.sz << 4 | cell >> 4 & 15)) {
                        sum += section.amount[i] + section.pending[i];
                    }
                }
            }
        }
        return sum;
    }

    private void fill(GasBody body, int gas, int each) {
        for (int i = 0; i < body.inside.size(); i++) {
            long cell = body.inside.getLong(i);
            grid.give(CellPos.unpackX(cell), CellPos.unpackY(cell), CellPos.unpackZ(cell), gas, each, 0);
        }
    }

    @Test
    void closedCabinHoldsGasAtAnyAngle() {
        for (int step = 0; step < 24; step++) {
            GasBody body = cabin(7, 6, 9, false);
            bodies.add(body, pose(body, 20.3 + step * 0.17, 40.21 + step * 0.31, 20.77, step * 0.29, step * 0.13));
            fill(body, step % 2 == 0 ? GRAY : LIGHT, 1000);
            long before = volume(null);
            assertTrue(before > 100_000, "inner cells: " + body.inside.size());
            run(60);
            assertEquals(before, volume(body), "angle " + step);
            assertEquals(before, volume(null));
            for (GasGrid.Column column : grid.columns.values().toArray(new GasGrid.Column[0])) {
                grid.columns.remove(GasGrid.columnKey(column.cx, column.cz));
            }
            grid.section(0, 0, 0);
            bodies.remove(body);
        }
        assertTrue(bodies.isEmpty());
        assertFalse(bodies.isWall(20, 40, 20));
    }

    @Test
    void outsideGasStaysOutOfAClosedCabin() {
        GasBody body = cabin(7, 6, 7, false);
        bodies.add(body, pose(body, 20.4, 0.3, 20.2, 0.6, 0));
        for (int x = 14; x < 34; x++) {
            for (int z = 14; z < 34; z++) {
                if (world.kind(x, 0, z) == GasWorld.AIR && body.roomIn(x, 0, z) == 0) {
                    grid.give(x, 0, z, GRAY, 3000, 0);
                }
            }
        }
        run(80);
        assertEquals(0, volume(body));
    }

    @Test
    void movingCabinCarriesItsGas() {
        // 2, 10, 24 and 50 m/s
        for (double speed : new double[] {0.1, 0.5, 1.2, 2.5}) {
            GasBody body = cabin(8, 6, 7, false);
            bodies.add(body, pose(body, 20.3, 40.1, 20.2, 0, 0));
            fill(body, GRAY, 600);
            long before = volume(null);
            for (int t = 1; t <= 200; t++) {
                bodies.move(body, pose(body, 20.3 + t * speed, 40.1 + t * speed * 0.3, 20.2 - t * speed * 0.5, 0, 0));
                assertEquals(before, volume(body), "tick " + t + ", speed " + speed);
                if (t % 5 == 0) {
                    run(1);
                }
                assertEquals(before, volume(null));
            }
            grid.columns.clear();
            grid.section(1_000_000, 0, 0);
            bodies.remove(body);
        }
    }

    @Test
    void turningCabinCarriesItsGas() {
        GasBody body = cabin(12, 6, 7, false);
        bodies.add(body, pose(body, 20.3, 40.1, 20.2, 0, 0));
        fill(body, GRAY, 500);
        long before = volume(null);
        for (int t = 1; t <= 600; t++) {
            bodies.move(
                    body,
                    pose(
                            body,
                            20.3 + t * 0.3,
                            40.1,
                            20.2 + Math.sin(t * 0.05) * 4,
                            t * 0.03,
                            Math.sin(t * 0.08) * 0.4));
            if (t % 5 == 0) {
                run(1);
            }
            assertEquals(before, volume(null), "tick " + t);
            assertEquals(before, volume(body), "tick " + t);
            assertEquals(0, inWalls(), "tick " + t);
        }
        assertEquals(0, world.lost);
    }

    @Test
    void carriedGasKeepsItsPlaceInTheCabin() {
        GasBody body = cabin(9, 7, 9, false);
        bodies.add(body, pose(body, 20.3, 40.1, 20.2, 0, 0));
        grid.give(22, 41, 23, GRAY, 700, 0);
        for (int t = 1; t <= 40; t++) {
            bodies.move(body, pose(body, 20.3 + t * 0.25, 40.1 + t * 0.5, 20.2, 0, 0));
        }
        assertEquals(700, grid.amountOf(32, 61, 23, GRAY));
    }

    @Test
    void openHullCarriesGasAndSpillsNothingWhileStill() {
        GasBody body = cabin(9, 4, 7, true);
        bodies.add(body, pose(body, 20.3, 40.1, 20.2, 0, 0));
        for (int x = 21; x < 28; x++) {
            for (int z = 21; z < 26; z++) {
                grid.give(x, 41, z, GRAY, 900, 0);
            }
        }
        long before = volume(null);
        for (int t = 1; t <= 100; t++) {
            bodies.move(body, pose(body, 20.3 + t * 0.4, 40.1, 20.2, 0, 0));
            if (t % 5 == 0) {
                run(1);
            }
        }
        assertTrue(volume(body) > before * 0.95, volume(body) + " of " + before);
    }

    @Test
    void hullPushesTheCloudAside() {
        for (double yaw : new double[] {0, 0.5}) {
            GasBody body = cabin(8, 6, 7, false);
            bodies.add(body, pose(body, 0.3, 40.1, 20.2, yaw, 0));
            for (int x = 16; x < 40; x++) {
                for (int y = 36; y < 50; y++) {
                    for (int z = 14; z < 34; z++) {
                        grid.give(x, y, z, LIGHT, 800, 0);
                    }
                }
            }
            long before = volume(null);
            int most = 0;
            for (int t = 1; t <= 150; t++) {
                bodies.move(body, pose(body, 0.3 + t * 0.5, 40.1, 20.2, yaw, 0));
                assertEquals(before, volume(null), "tick " + t);
                assertEquals(0, volume(body), "tick " + t);
                assertEquals(0, inWalls(), "tick " + t);
                for (GasGrid.Column column : grid.columns.values()) {
                    for (GasSection section : column.sections.values()) {
                        for (int i = 0; i < section.count; i++) {
                            most = Math.max(most, section.amount[i] + section.pending[i]);
                        }
                    }
                }
            }
            assertTrue(most <= GasProperties.maxAmount, "fullest cell " + most);
            grid.columns.clear();
            grid.section(1_000_000, 0, 0);
            bodies.remove(body);
        }
    }

    @Test
    void openingAWallLetsTheGasOut() {
        GasBody body = cabin(7, 6, 7, false);
        bodies.add(body, pose(body, 20.3, 0, 20.2, 0, 0));
        fill(body, GRAY, 1000);
        long before = volume(body);
        run(40);
        assertEquals(before, volume(body));
        // Open front
        boolean[] solid = new boolean[7 * 6 * 7];
        for (int i = 0; i < solid.length; i++) {
            int x = i % 7;
            int z = i / 7 % 7;
            int y = i / 49;
            solid[i] = x == 0 || z == 0 || y == 0 || z == 6 || y == 5;
        }
        GasBody opened = new GasBody(7, 6, 7, solid);
        bodies.reshape(body, opened, 0, 0, 0);
        run(60);
        assertTrue(volume(opened) < before * 0.8, volume(opened) + " of " + before);
        assertEquals(1, bodies.placed().size());
    }

    @Test
    void jitterDoesNotMoveCells() {
        GasBody body = cabin(5, 5, 5, false);
        bodies.add(body, pose(body, 20.5, 40.5, 20.5, 0, 0));
        Random random = new Random(3);
        for (int t = 0; t < 200; t++) {
            assertFalse(bodies.move(
                    body,
                    pose(
                            body,
                            20.5 + random.nextDouble() * 0.04 - 0.02,
                            40.5 + random.nextDouble() * 0.04 - 0.02,
                            20.5,
                            0,
                            0)));
        }
    }

    @Test
    void twoBodiesCanShareACell() {
        GasBody one = cabin(5, 5, 5, false);
        GasBody two = cabin(5, 5, 5, false);
        bodies.add(one, pose(one, 20, 40, 20, 0, 0));
        bodies.add(two, pose(two, 24, 40, 20, 0, 0));
        assertTrue(bodies.isWall(24, 42, 22));
        bodies.remove(one);
        assertTrue(bodies.isWall(24, 42, 22));
        assertFalse(bodies.isWall(20, 42, 22));
        assertTrue(bodies.covers(26, 42, 22));
        assertFalse(bodies.covers(26, 45, 22));
        assertFalse(bodies.covers(22, 42, 22));
    }
}
