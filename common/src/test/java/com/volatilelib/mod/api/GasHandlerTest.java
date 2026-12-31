package com.volatilelib.mod.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.volatilelib.mod.core.sim.GasGrid;
import com.volatilelib.mod.core.sim.GasSim;
import com.volatilelib.mod.core.sim.GasWorld;
import com.volatilelib.mod.core.sim.TestGases;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class GasHandlerTest {
    private static final GasBehavior GRAY = TestGases.HEAVY;
    private static final GasBehavior GREEN = TestGases.POISON;
    private static final GasBehavior LIGHT = TestGases.LIGHT;
    private static final int GRAY_ID = TestGases.id(TestGases.HEAVY);

    /** A sealed room. */
    private static final class Room implements GasWorld {
        @Override
        public int kind(int x, int y, int z) {
            return Math.min(x, Math.min(y, z)) >= 0 && Math.max(x, Math.max(y, z)) < 4 ? AIR : BLOCKED;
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

    private final GasGrid grid = new GasGrid();
    private final GasWorld room = new Room();
    private final GasSim sim = new GasSim(grid, room, new Random(7));

    private GasCell cell(int x, int y, int z, float maxPressure) {
        return new GasCell(grid, room, x, y, z, maxPressure);
    }

    private void run(int cycles) {
        for (int c = 1; c <= cycles; c++) {
            grid.tick++;
            for (GasGrid.Column column : grid.columns.values().toArray(new GasGrid.Column[0])) {
                sim.tickColumn(column, c);
                if (column.pressureActive) {
                    sim.tickPressure(column);
                }
            }
        }
    }

    private int amountInRoom(GasBehavior gas) {
        int total = 0;
        for (int i = 0; i < 64; i++) {
            for (GasStack stack : cell(i & 3, i >> 2 & 3, i >> 4, 1f).gases()) {
                total += stack.gas() == gas ? stack.amount() : 0;
            }
        }
        return total;
    }

    @Test
    void tankFillsUpToItsPressure() {
        GasTank tank = new GasTank(1000, 2.5f);
        assertEquals(2500, tank.capacity());
        assertEquals(1500, tank.insert(GasStack.of(GRAY, 1500), true));
        assertEquals(0, tank.total());
        assertEquals(1500, tank.insert(GasStack.of(GRAY, 1500), false));
        assertEquals(1000, tank.insert(GasStack.of(GREEN, 4000), false));
        assertEquals(0, tank.insert(GasStack.of(GREEN, 1), false));
        assertEquals(2.5f, tank.pressure());
        assertEquals(0, tank.insert(GasStack.EMPTY, false));
        assertThrows(IllegalArgumentException.class, () -> GasStack.of(GRAY, -1));
        assertThrows(IllegalArgumentException.class, () -> new GasTank(0, 1f));
    }

    @Test
    void tankMixesTheTemperature() {
        GasTank tank = new GasTank(4000, 1f);
        tank.insert(new GasStack(GRAY, 300, 120), false);
        tank.insert(new GasStack(GREEN, 100, 20), false);
        // (300 * 100 + 100 * 0) / 400 = 75 above ambient
        assertEquals(95, tank.celsius());
        assertEquals(new GasStack(GRAY, 200, 95), tank.extract(GRAY, 200, false));
        assertEquals(95, tank.celsius());
        assertEquals(new GasStack(GREEN, 100, 95), tank.extract(GREEN, 999, false));
        assertEquals(GasStack.EMPTY, tank.extract(GREEN, 1, false));
        assertEquals(List.of(new GasStack(GRAY, 100, 95)), tank.gases());
        tank.setCelsius(-10);
        assertEquals(-10, tank.celsius());
    }

    @Test
    void tankSavesAndLoads() {
        GasTank tank = new GasTank(4000, 1f);
        tank.insert(new GasStack(GRAY, 333, 77), false);
        tank.insert(new GasStack(GREEN, 100, 20), false);
        GasTank copy = new GasTank(4000, 1f);
        copy.insert(GasStack.of(LIGHT, 5), false);
        copy.load(tank.save());
        assertEquals(tank.gases(), copy.gases());
        // Unknown gases are dropped
        var tag = tank.save();
        tag.getList("Gases", 10).getCompound(0).putString("Gas", "removed:gas");
        copy.load(tag);
        assertEquals(1, copy.gases().size());
        assertEquals(100, copy.total());
    }

    @Test
    void mixtureLeavesInProportion() {
        GasTank tank = new GasTank(4000, 1f);
        tank.insert(GasStack.of(GRAY, 600), false);
        tank.insert(GasStack.of(GREEN, 301), false);
        tank.insert(GasStack.of(LIGHT, 100), false);
        List<GasStack> out = tank.extract(100, true);
        assertEquals(100, out.stream().mapToInt(GasStack::amount).sum());
        assertEquals(1001, tank.total());
        out = tank.extract(5000, false);
        assertEquals(1001, out.stream().mapToInt(GasStack::amount).sum());
        assertEquals(0, tank.total());
        assertEquals(List.of(), tank.extract(10, false));
    }

    @Test
    void moveRespectsWhatTheOtherSideAccepts() {
        GasTank from = new GasTank(4000, 1f);
        from.insert(GasStack.of(GRAY, 1000), false);
        from.insert(GasStack.of(GREEN, 1000), false);
        // The refused gas shouldn't use part of the amount
        GasTank onlyGreen = new GasTank(1000, 1f).only(gas -> gas == GREEN);
        assertEquals(400, GasHandler.move(from, onlyGreen, 400));
        assertEquals(List.of(GasStack.of(GREEN, 400)), onlyGreen.gases());
        // Almost full
        assertEquals(600, GasHandler.move(from, onlyGreen, 5000));
        assertEquals(1000, from.total());
        assertEquals(0, GasHandler.move(from, onlyGreen, 5000));
        GasTank any = new GasTank(1000, 1f);
        assertEquals(0, GasHandler.move(from, any, 100, GasBehavior::flammable));
    }

    @Test
    void cellOnlyWorksInOpenBlocks() {
        assertEquals(0, cell(-1, 0, 0, 1f).insert(GasStack.of(GRAY, 100), false));
        assertEquals(1000, cell(0, 0, 0, 1f).insert(GasStack.of(GRAY, 5000), false));
        assertEquals(2000, cell(0, 0, 0, 3f).insert(GasStack.of(GREEN, 5000), false));
        assertEquals(3f, cell(0, 0, 0, 1f).pressure());
        assertTrue(cell(1, 0, 0, 1f).gases().isEmpty());
    }

    @Test
    void cellKeepsTheHeatOfWhatStays() {
        GasCell cell = cell(1, 1, 1, 1f);
        cell.insert(new GasStack(GRAY, 200, 120), false);
        // Pending gas: (200 * 100 + 300 * 200) / 500 = 160 above ambient
        cell.insert(new GasStack(GRAY, 300, 220), false);
        assertEquals(List.of(new GasStack(GRAY, 500, 180)), cell.gases());
        assertEquals(new GasStack(GRAY, 100, 180), cell.extract(GRAY, 100, false));
        assertEquals(List.of(new GasStack(GRAY, 400, 180)), cell.gases());
        // More than the pending volume
        assertEquals(new GasStack(GRAY, 350, 180), cell.extract(GRAY, 350, false));
        assertEquals(List.of(new GasStack(GRAY, 50, 180)), cell.gases());
        // Temperatures below ambient are not stored
        cell(2, 2, 2, 1f).insert(new GasStack(GREEN, 100, -50), false);
        assertEquals(20, cell(2, 2, 2, 1f).gases().get(0).celsius());
    }

    @Test
    void pumpingConservesTheGas() {
        for (int i = 0; i < 16; i++) {
            grid.add(i & 3, 0, i >> 2, GRAY_ID, 700);
        }
        GasTank tank = new GasTank(4000, 3f);
        for (int i = 0; i < 200; i++) {
            GasHandler.move(cell(0, 0, 0, 1f), tank, 150);
            run(1);
            assertEquals(16 * 700, amountInRoom(GRAY) + tank.total());
        }
        assertTrue(tank.total() > 9000, "bombeado: " + tank.total());
        int inTank = tank.total();
        for (int i = 0; i < 400 && tank.total() > 0; i++) {
            GasHandler.move(tank, cell(3, 3, 3, 1f), 150);
            run(1);
            assertEquals(16 * 700, amountInRoom(GRAY) + tank.total());
        }
        assertTrue(inTank > 0 && tank.total() == 0, "left in the tank: " + tank.total());
    }

    @Test
    void emptiedCellDisappears() {
        grid.add(1, 0, 1, GRAY_ID, 500);
        run(1);
        int total = amountInRoom(GRAY);
        for (int i = 0; i < 64; i++) {
            cell(i & 3, i >> 2 & 3, i >> 4, 1f).extract(GRAY, 1000, false);
        }
        assertEquals(500, total);
        assertEquals(0, amountInRoom(GRAY));
        run(2);
        assertFalse(grid.columns.values().stream().anyMatch(column -> !column.sections.isEmpty()));
    }
}
