package com.volatilelib.mod.core.sim;

import com.volatilelib.mod.core.GasProperties;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

/**
 * Measures the simulation without the game. Run it with {@code gradlew :neoforge-1.21.1:benchmark}, before and after a
 * change.
 *
 * <p>Each scene is run several times with the same random seed, and the median is printed.
 */
public final class GasSimBenchmark {
    private static final int WARMUP_ROUNDS = 6;
    private static final int ROUNDS = 9;
    private static final int TICKS = 400;
    private static final int WIDTH = 40;
    private static final int HEIGHT = 28;

    private enum Scene {
        /** A cloud that falls and spreads over the ground. */
        FALL,
        /** Two gases that trade places. */
        MIX,
        /** Compressed gas released in the open. */
        PRESSURE,
        /** Hot gas that rises while it cools. */
        HEAT,
        /** A cloud carried by the wind. */
        WIND,
        /** Burning gas. */
        FIRE
    }

    private GasSimBenchmark() {}

    /** Flat ground with some blocks in the air. */
    private static final class World implements GasWorld {
        private final boolean[] solid = new boolean[WIDTH * WIDTH * HEIGHT];
        private float wind;
        private boolean flame;

        World() {
            Random random = new Random(42);
            Arrays.fill(solid, 0, WIDTH * WIDTH, true);
            for (int i = 0; i < 500; i++) {
                solid[random.nextInt(solid.length)] = true;
            }
        }

        @Override
        public int kind(int x, int y, int z) {
            boolean inside = x >= 0 && y >= 0 && z >= 0 && x < WIDTH && y < HEIGHT && z < WIDTH;
            return inside && !solid[(y * WIDTH + z) * WIDTH + x] ? AIR : BLOCKED;
        }

        @Override
        public boolean ignitionNear(int x, int y, int z, int range) {
            return flame && x == WIDTH / 2 && z == WIDTH / 2;
        }

        @Override
        public boolean openToSky(int x, int y, int z) {
            return wind > 0f;
        }

        @Override
        public float windX(int x, int y, int z) {
            return wind;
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

    /** Adds gas to a square area in the middle of the world. */
    private static void fill(GasGrid grid, World world, int margin, int fromY, int toY, int gas, int amount, int heat) {
        for (int x = margin; x < WIDTH - margin; x++) {
            for (int z = margin; z < WIDTH - margin; z++) {
                for (int y = fromY; y < toY; y++) {
                    if (world.kind(x, y, z) == GasWorld.AIR) {
                        grid.add(x, y, z, gas, amount, heat);
                    }
                }
            }
        }
    }

    private static void prepare(Scene scene, GasGrid grid, World world) {
        int heavy = TestGases.id(TestGases.HEAVY);
        switch (scene) {
            case FALL -> fill(grid, world, 4, 10, 18, heavy, 700, 0);
            case MIX -> {
                fill(grid, world, 4, 1, 7, TestGases.id(TestGases.LIGHT), 1000, 0);
                fill(grid, world, 4, 7, 12, heavy, 1000, 0);
            }
            case PRESSURE -> fill(grid, world, 13, 2, 12, heavy, 6000, 0);
            case HEAT -> fill(grid, world, 6, 1, 8, heavy, 600, 400);
            case WIND -> {
                world.wind = 2f;
                fill(grid, world, 8, 1, 8, TestGases.id(TestGases.POISON), 600, 0);
            }
            case FIRE -> {
                world.flame = true;
                fill(grid, world, 6, 1, 5, TestGases.id(TestGases.FLAMMABLE), 900, 0);
            }
        }
    }

    private static int countCells(GasGrid grid) {
        int cells = 0;
        for (GasGrid.Column column : grid.columns.values()) {
            for (GasSection section : column.sections.values()) {
                cells += section.count;
            }
        }
        return cells;
    }

    /** Runs a scene as {@code GasStore} does. Returns the milliseconds per tick and the mean number of cells. */
    private static double[] run(Scene scene) {
        GasGrid grid = new GasGrid();
        World world = new World();
        GasSim sim = new GasSim(grid, world, new Random(7));
        prepare(scene, grid, world);
        long nanos = 0;
        long cells = 0;
        int interval = GasProperties.tickInterval;
        for (int tick = 1; tick <= TICKS; tick++) {
            cells += countCells(grid);
            long start = System.nanoTime();
            grid.tick++;
            if (tick % interval == 0) {
                sim.blow(grid.columns.values());
            }
            for (GasGrid.Column column : grid.columns.values().toArray(new GasGrid.Column[0])) {
                int shifted = tick + Math.floorMod(column.cx * 31 + column.cz, interval);
                if (shifted % interval == 0) {
                    sim.tickColumn(column, shifted / interval);
                }
                if (column.pressureActive) {
                    sim.tickPressure(column);
                }
            }
            nanos += System.nanoTime() - start;
            for (GasSection section : grid.dirtySections) {
                section.dirty.clear();
                section.queued = false;
            }
            grid.dirtySections.clear();
        }
        return new double[] {nanos / 1e6 / TICKS, cells / (double) TICKS};
    }

    public static void main(String[] args) {
        for (int i = 0; i < WARMUP_ROUNDS; i++) {
            for (Scene scene : Scene.values()) {
                run(scene);
            }
        }
        System.out.println("scene       cells   ms per tick");
        for (Scene scene : Scene.values()) {
            double[] times = new double[ROUNDS];
            double cells = 0;
            for (int i = 0; i < ROUNDS; i++) {
                double[] result = run(scene);
                times[i] = result[0];
                cells = result[1];
            }
            Arrays.sort(times);
            System.out.printf(Locale.ROOT, "%-9s %7.0f %13.3f%n", scene, cells, times[ROUNDS / 2]);
        }
    }
}
