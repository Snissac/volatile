package com.volatilelib.mod.core.sim;

import static com.volatilelib.mod.core.sim.CellPos.DX;
import static com.volatilelib.mod.core.sim.CellPos.DY;
import static com.volatilelib.mod.core.sim.CellPos.DZ;

import com.volatilelib.mod.api.GasBehavior;
import com.volatilelib.mod.api.GasEvaporation;
import com.volatilelib.mod.core.GasProperties;
import java.util.Random;

/** Gas that disappears: evaporation, dispersal under open sky and contact with clean air. */
final class GasLoss {
    /** Evaporation is slow, so the loss of this many cycles is applied at once. */
    static final int EVAPORATION_CYCLES = 8;

    private final GasGrid grid;
    private final GasWorld world;
    private final CurrentCell cell;
    private final Random random;

    /** Wind of the current section, in blocks per second. Negative if not calculated yet. */
    private float windSpeed;

    GasLoss(GasGrid grid, GasWorld world, CurrentCell cell, Random random) {
        this.grid = grid;
        this.world = world;
        this.cell = cell;
        this.random = random;
    }

    /** Must be called before the cells of each section. */
    void startSection() {
        windSpeed = -1f;
    }

    /** Removes volume if the air is too warm or windy. Returns whether the gas is evaporating. */
    boolean evaporate(long cycle) {
        GasEvaporation evaporation = cell.behavior.evaporation();
        if (evaporation == null) {
            return false;
        }
        boolean byCooling = evaporation.byCooling();
        float loss = cell.amount
                * evaporation.lost(
                        byCooling ? 0f : world.airCelsius(cell.x, cell.y, cell.z),
                        byCooling ? world.airCooledBy(cell.x, cell.y, cell.z) : 0f,
                        windOn(evaporation),
                        EVAPORATION_CYCLES * GasProperties.tickInterval / 20f);
        if (loss > 0f && cycle % EVAPORATION_CYCLES == 0) {
            lose(loss, GasWorld.LOST_TO_WARMTH);
        }
        return loss > 0f;
    }

    /** Returns the wind that affects the evaporation of the current cell, or 0 if it is sheltered. */
    private float windOn(GasEvaporation evaporation) {
        if (evaporation.windLimit() == Float.POSITIVE_INFINITY) {
            return 0f;
        }
        if (windSpeed < 0f) {
            float windX = world.windX(cell.x, cell.y, cell.z);
            float windZ = world.windZ(cell.x, cell.y, cell.z);
            windSpeed = (float) Math.sqrt(windX * windX + windZ * windZ);
        }
        return windSpeed > evaporation.windLimit() && world.openToSky(cell.x, cell.y, cell.z) ? windSpeed : 0f;
    }

    /** Removes the volume lost under open sky or in contact with clean air. */
    void disperse(boolean openSky) {
        GasBehavior behavior = cell.behavior;
        float cohesion = behavior.cohesion();
        // Traces in another gas are kept, since they don't use an extra cell
        if (cell.amount < CurrentCell.thinLimit()
                && !dissolved()
                && openSky
                && (cohesion <= 0f || random.nextFloat() >= cohesion)) {
            cell.lose(GasProperties.dissipationRate, GasWorld.LOST_TO_SKY);
        } else if (openSky && cell.amount > 0 && behavior.openSkyDispersal() > 0f) {
            lose(cell.amount * (1f - cohesion) * behavior.openSkyDispersal(), GasWorld.LOST_TO_SKY);
        } else if (behavior.airFade() > 0f && cell.amount > 0 && touchesEmptyAir()) {
            lose(cell.amount * behavior.airFade(), GasWorld.LOST_TO_AIR);
        }
    }

    /** Removes a fractional volume. The fraction is the chance of one more unit. */
    private void lose(float volume, int cause) {
        int whole = (int) volume;
        cell.lose(whole + (random.nextFloat() < volume - whole ? 1 : 0), cause);
    }

    /** Returns whether the cell has another gas. Gases that evaporate are ignored. */
    private boolean dissolved() {
        GasSection section = cell.section;
        for (int s = section.slotAt(section.index[cell.slot] & 0xFFFF); s >= 0; s = section.next[s]) {
            if (s != cell.slot
                    && section.amount[s] + section.pending[s] > 0
                    && !GasRegistry.evaporates(section.gas[s])) {
                return true;
            }
        }
        return false;
    }

    private boolean touchesEmptyAir() {
        for (int d = 0; d < 6; d++) {
            int nx = cell.x + DX[d];
            int ny = cell.y + DY[d];
            int nz = cell.z + DZ[d];
            if (grid.cellTotal(nx, ny, nz) == 0 && world.kind(nx, ny, nz) == GasWorld.AIR) {
                return true;
            }
        }
        return false;
    }
}
