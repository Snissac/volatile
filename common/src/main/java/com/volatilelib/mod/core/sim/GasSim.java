package com.volatilelib.mod.core.sim;

import static com.volatilelib.mod.core.sim.CellPos.DX;
import static com.volatilelib.mod.core.sim.CellPos.DY;
import static com.volatilelib.mod.core.sim.CellPos.DZ;
import static com.volatilelib.mod.core.sim.CellPos.NONE;
import static com.volatilelib.mod.core.sim.CellPos.UP;

import com.volatilelib.mod.core.GasProperties;
import java.util.Random;

/**
 * Moves the gases of a {@link GasGrid}. Each gas in a cell is processed separately, and the free space is air.
 *
 * <ul>
 * <li>Received volume is pending until the next cycle of the cell.
 * <li>Gas moves in its preferred direction first, at a speed given by its density.
 * <li>If that is blocked, it spreads to the sides.
 * <li>Only volume above the maximum moves against the density.
 * <li>Cells that don't change are processed less often.
 * <li>Under open sky, the wind moves whole cells.
 * </ul>
 *
 * <p>This class decides which cells are processed and in which order. The rules are in {@link GasFlow},
 * {@link GasPressure}, {@link GasHeat}, {@link GasFire}, {@link GasLoss} and {@link GasDrift}, which share a
 * {@link CurrentCell}.
 */
public final class GasSim {
    /** Cells at rest are processed at least once every this many cycles. */
    private static final int MAX_BACKOFF = 20;

    private final GasGrid grid;
    private final GasWorld world;
    private final Random random;

    private final CurrentCell cell;
    private final GasFlow flow;
    private final GasPressure pressure;
    private final GasHeat heat;
    private final GasFire fire;
    private final GasLoss loss;
    private final GasDrift drift;

    private GasSection[] sectionBuffer = new GasSection[32];

    public GasSim(GasGrid grid, GasWorld world, Random random) {
        this.grid = grid;
        this.world = world;
        this.random = random;
        cell = new CurrentCell(grid, world);
        flow = new GasFlow(grid, cell, random);
        pressure = new GasPressure(grid, world, cell);
        heat = new GasHeat(grid, cell, random);
        fire = new GasFire(grid, world, cell, random);
        loss = new GasLoss(grid, world, cell, random);
        drift = new GasDrift(grid, world, cell);
        grid.world = world;
    }

    /** Processes the cells of a column. */
    public void tickColumn(GasGrid.Column column, long cycle) {
        int sections = copySections(column);
        for (int s = 0; s < sections; s++) {
            GasSection section = sectionBuffer[s];
            loss.startSection();
            // Backwards, to skip the cells created in this cycle
            for (int i = section.count - 1; i >= 0; i--) {
                if (i < section.count && section.born[i] != grid.tick && !resting(section, i, cycle)) {
                    cell.load(section, i);
                    processCell(cycle);
                }
            }
            sectionBuffer[s] = null;
        }
    }

    /** Moves compressed gas. Runs on every tick, but only in columns that have a cell above the normal pressure. */
    public void tickPressure(GasGrid.Column column) {
        int sections = copySections(column);
        boolean moved = false;
        for (int s = 0; s < sections; s++) {
            moved |= pressure.tick(sectionBuffer[s]);
            sectionBuffer[s] = null;
        }
        column.pressureActive = moved;
        // Allow a new decompression sound
        if (!moved) {
            for (GasSection section : column.sections.values()) {
                section.decompressed = false;
            }
        }
    }

    /** Moves gas under open sky with the wind. */
    public void blow(Iterable<GasGrid.Column> columns) {
        drift.blow(columns);
    }

    /** Ignites a cell. Returns whether it exploded. */
    public boolean igniteAt(int x, int y, int z) {
        GasSection section = grid.section(x, y, z);
        if (section == null) {
            return false;
        }
        for (int s = section.slot(x, y, z); s >= 0; s = section.next[s]) {
            cell.load(section, s);
            if (fire.ignite()) {
                return true;
            }
        }
        return false;
    }

    /** Moves the gas out of a cell that was blocked, up or to any free side. */
    public void displaceAt(int x, int y, int z) {
        GasSection section = grid.section(x, y, z);
        if (section == null) {
            return;
        }
        // Removing a gas changes the slots, so search again
        for (int s = section.slot(x, y, z); s >= 0; s = section.slot(x, y, z)) {
            cell.load(section, s);
            displace();
        }
    }

    /** Copies the sections of a column to the buffer, since they change while being processed. */
    private int copySections(GasGrid.Column column) {
        int count = column.sections.size();
        if (sectionBuffer.length < count) {
            sectionBuffer = new GasSection[count * 2];
        }
        int filled = 0;
        for (GasSection section : column.sections.values()) {
            sectionBuffer[filled++] = section;
        }
        return filled;
    }

    /** Returns whether a cell at rest can skip this cycle. */
    private static boolean resting(GasSection section, int slot, long cycle) {
        int streak = section.streak[slot];
        return section.pending[slot] == 0
                && (section.flags[slot] & GasSection.BURNING) == 0
                && section.heat[slot] == 0
                && streak > 0
                && cycle % Math.min(streak, MAX_BACKOFF) != 0
                && (cycle % GasLoss.EVAPORATION_CYCLES != 0 || !GasRegistry.evaporates(section.gas[slot]));
    }

    private void processCell(long cycle) {
        // The cell was blocked without a block update
        if (!cell.holdsGas()) {
            displace();
            return;
        }
        if (world.nearWorldTop(cell.y)) {
            cell.reportLoss(cell.amount + cell.section.pending[cell.slot], GasWorld.LOST_TO_SKY);
            cell.remove();
            return;
        }
        if (cell.section.pending[cell.slot] != 0) {
            cell.commitPending();
            // Emptied by an exchange
            if (cell.amount <= 0) {
                discard();
                return;
            }
        }
        if (cell.heat > 0) {
            heat.cool();
        }
        // Burning gas is not lighter, so it stays in place
        cell.density = CurrentCell.densityAt(cell.behavior, cell.burning() ? 0 : cell.heat);

        int amountAtStart = cell.amount;
        if (cell.behavior.flammable()) {
            if (fire.tick()) {
                return;
            }
            if (cell.amount <= 0) {
                discard();
                return;
            }
        }
        // Gases without oxygen put out fire
        float smotherRatio = cell.behavior.smotherRatio();
        if (smotherRatio > 0f && cell.amount >= smotherRatio * GasProperties.maxAmount) {
            world.smother(cell.x, cell.y, cell.z);
        }
        int beforeEvaporation = cell.amount;
        boolean evaporating = loss.evaporate(cycle);
        if (cell.amount != beforeEvaporation) {
            // Evaporation shouldn't keep the cell awake
            amountAtStart -= beforeEvaporation - cell.amount;
            grid.markChanged(cell.section);
        }
        if (evaporating && cell.amount <= GasProperties.minAmount) {
            cell.reportLoss(cell.amount, GasWorld.LOST_TO_WARMTH);
            discard();
            return;
        }
        spawnParticles();
        boolean falling = flow.move(cycle, evaporating);

        boolean openSky = world.openToSky(cell.x, cell.y, cell.z);
        loss.disperse(openSky);
        cell.store();
        if (cell.amount <= 0 || cell.amount <= GasProperties.minAmount && !isTrace()) {
            if (cell.amount > 0) {
                handOffResidual();
                cell.reportLoss(cell.amount, openSky ? GasWorld.LOST_TO_SKY : GasWorld.LOST_TO_AIR);
            }
            discard();
            return;
        }
        updateRest(cell.amount == amountAtStart && !falling);
    }

    /** Counts the cycles without changes. See {@link #resting}. */
    private void updateRest(boolean unchanged) {
        GasSection section = cell.section;
        int slot = cell.slot;
        if (unchanged && section.pending[slot] == 0 && !cell.burning() && cell.heat == 0) {
            if (section.streak[slot] < Byte.MAX_VALUE) {
                section.streak[slot]++;
            }
        } else {
            section.streak[slot] = 0;
            grid.markChanged(section);
        }
    }

    /** Removes the current cell and its flames. */
    private void discard() {
        if (cell.burning()) {
            fire.putOut();
        }
        cell.remove();
    }

    /**
     * Returns whether the gas is a small amount in a cell with other gases, without neighbors of its own type. These
     * are kept, so that closed rooms don't lose volume.
     */
    private boolean isTrace() {
        return cell.othersHere() > 0 && !cell.hasSameGasNeighbor();
    }

    /** Gives the volume that is too small for a cell to the first neighbor with the same gas. */
    private void handOffResidual() {
        for (int d = 0; d < 6; d++) {
            int nx = cell.x + DX[d];
            int ny = cell.y + DY[d];
            int nz = cell.z + DZ[d];
            GasSection section = grid.section(nx, ny, nz);
            int s = section == null ? -1 : section.slotOf(GasSection.index(nx, ny, nz), cell.gas);
            if (s >= 0 && cell.opensTo(d)) {
                section.pending[s] += cell.amount;
                section.pendingHeat[s] += (long) cell.amount * cell.heat;
                cell.amount = 0;
                return;
            }
        }
    }

    private void displace() {
        int volume = cell.amount + cell.section.pending[cell.slot];
        cell.remove();
        if (volume <= 0) {
            return;
        }
        long target = cell.resolve(UP);
        for (int d = 0; target == NONE && d < 6; d++) {
            if (d != UP) {
                target = cell.resolve(d);
            }
        }
        if (target != NONE) {
            cell.give(target, volume);
        } else {
            cell.reportLoss(volume, GasWorld.LOST_TO_AIR);
        }
    }

    private void spawnParticles() {
        if (cell.amount <= 0 || GasProperties.particleIntensity <= 0f) {
            return;
        }
        double ratio = cell.amount / (double) GasProperties.maxAmount;
        double target = Math.max(0, 5.0 * (Math.log10(ratio) + 2.0) * GasProperties.particleIntensity);
        int count = (int) target;
        if (random.nextFloat() < (float) (target - count)) {
            count++;
        }
        if (count > 0) {
            world.gasParticles(cell.x, cell.y, cell.z, count);
        }
    }
}
