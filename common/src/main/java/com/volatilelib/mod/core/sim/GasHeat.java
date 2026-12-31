package com.volatilelib.mod.core.sim;

import static com.volatilelib.mod.core.sim.CellPos.DOWN;
import static com.volatilelib.mod.core.sim.CellPos.DX;
import static com.volatilelib.mod.core.sim.CellPos.DY;
import static com.volatilelib.mod.core.sim.CellPos.DZ;

import com.volatilelib.mod.core.GasProperties;
import java.util.Random;

/** Cooling and heat exchange between neighbors. */
final class GasHeat {
    /** Cells below this many degrees above ambient can rest. */
    private static final int REST = 10;

    /** The share of the heat difference given to each cooler neighbor is 1 / this. */
    private static final int SHARE_DIVISOR = 16;

    private final GasGrid grid;
    private final CurrentCell cell;
    private final Random random;

    GasHeat(GasGrid grid, CurrentCell cell, Random random) {
        this.grid = grid;
        this.cell = cell;
        this.random = random;
    }

    /**
     * Cools the current cell and shares heat with cooler neighbors. Heat is only lost through sides without gas, so the
     * inside of a cloud stays hot. It isn't shared downwards, otherwise the cold gas on the ground would cool the whole
     * column.
     */
    void cool() {
        int heat = cell.heat;
        int exposed = 0;
        for (int d = 0; d < 6; d++) {
            int nx = cell.x + DX[d];
            int ny = cell.y + DY[d];
            int nz = cell.z + DZ[d];
            GasSection section = grid.section(nx, ny, nz);
            int first = section == null ? -1 : section.slot(nx, ny, nz);
            if (first < 0 || !cell.opensTo(d)) {
                exposed++;
                continue;
            }
            for (int s = d == DOWN ? -1 : first; s >= 0; s = section.next[s]) {
                int difference = heat - section.heat[s];
                if (difference > REST) {
                    int shared = difference / SHARE_DIVISOR;
                    section.heat[s] = (short) (section.heat[s] + shared);
                    section.streak[s] = 0;
                    heat -= shared;
                }
            }
        }
        // The fraction is random, because rounding up would cool too fast
        float loss = heat * Math.max(exposed, 0.5f) / 6f / (1 << GasProperties.heatCoolingShift);
        int whole = (int) loss;
        heat -= whole + (random.nextFloat() < loss - whole ? 1 : 0);
        cell.heat = heat < REST ? 0 : heat;
        cell.section.heat[cell.slot] = (short) cell.heat;
    }
}
