package com.volatilelib.mod.core.sim;

import static com.volatilelib.mod.core.sim.CellPos.DX;
import static com.volatilelib.mod.core.sim.CellPos.DY;
import static com.volatilelib.mod.core.sim.CellPos.DZ;
import static com.volatilelib.mod.core.sim.CellPos.NONE;
import static com.volatilelib.mod.core.sim.CellPos.pack;
import static com.volatilelib.mod.core.sim.CellPos.unpackX;
import static com.volatilelib.mod.core.sim.CellPos.unpackY;
import static com.volatilelib.mod.core.sim.CellPos.unpackZ;

import com.volatilelib.mod.api.GasBehavior;
import com.volatilelib.mod.core.GasProperties;

/**
 * The gas of the cell being processed, shared by the parts of {@link GasSim}. A single instance is reused for all cells,
 * to avoid allocations.
 *
 * <p>{@link #amount} and {@link #heat} are working copies, written to the section by {@link #store}.
 */
final class CurrentCell {
    private static final int MAX_DECOR_SKIP = 3;

    private final GasGrid grid;
    private final GasWorld world;

    GasSection section;
    int slot;
    int x;
    int y;
    int z;
    int gas;
    GasBehavior behavior;
    int amount;
    int heat;

    /** Set by the normal cycle, after cooling. */
    float density;

    CurrentCell(GasGrid grid, GasWorld world) {
        this.grid = grid;
        this.world = world;
    }

    void load(GasSection section, int slot) {
        this.section = section;
        this.slot = slot;
        int cell = section.index[slot] & 0xFFFF;
        x = section.sx << 4 | (cell & 15);
        z = section.sz << 4 | (cell >> 4 & 15);
        y = section.sy << 4 | (cell >> 8 & 15);
        gas = section.gas[slot];
        behavior = GasRegistry.behavior(gas);
        amount = section.amount[slot];
        heat = section.heat[slot];
    }

    /** Writes the volume and heat. If the visible level changed, updates the clients and wakes the neighbors. */
    void store() {
        section.amount[slot] = amount;
        section.heat[slot] = (short) heat;
        byte level = GasGrid.level(gas, amount);
        if (section.shown[slot] != level) {
            section.shown[slot] = level;
            grid.markDirty(section, section.index[slot] & 0xFFFF);
            grid.wakeAround(x, y, z);
        }
    }

    void remove() {
        grid.remove(section, slot, x, y, z);
    }

    /** Adds the pending volume and mixes the heat. */
    void commitPending() {
        int pending = section.pending[slot];
        long energy = (long) amount * heat + section.pendingHeat[slot] + (long) Math.min(0, pending) * heat;
        amount += pending;
        heat = amount <= 0 ? 0 : (int) Math.max(0L, Math.min(GasSection.MAX_HEAT, energy / amount));
        section.pending[slot] = 0;
        section.pendingHeat[slot] = 0L;
        section.heat[slot] = (short) heat;
    }

    /** Removes volume from the simulation and reports it with one of the {@code LOST} causes. */
    void lose(int volume, int cause) {
        int gone = Math.min(amount, volume);
        amount -= gone;
        reportLoss(gone, cause);
    }

    void reportLoss(int volume, int cause) {
        if (volume > 0) {
            world.dissipated(x, y, z, gas, volume, cause);
        }
    }

    /** Moves up to {@code volume} to another cell. */
    void moveTo(long target, int volume) {
        if (volume > 0) {
            give(target, volume);
            amount -= volume;
        }
    }

    /** Adds volume to another cell, without removing it from this one. */
    void give(long target, int volume) {
        give(unpackX(target), unpackY(target), unpackZ(target), gas, volume, heat);
    }

    void give(int px, int py, int pz, int gasId, int volume, int degrees) {
        GasSection to = grid.section(px, py, pz);
        int s = to == null ? -1 : to.slotOf(GasSection.index(px, py, pz), gasId);
        if (s >= 0) {
            to.pending[s] += volume;
            to.pendingHeat[s] += (long) volume * degrees;
            grid.markChanged(to);
            return;
        }
        grid.add(px, py, pz, gasId, volume, degrees);
    }

    boolean burning() {
        return (section.flags[slot] & GasSection.BURNING) != 0;
    }

    /** Returns whether the block can still contain gas, and updates the duct sides. */
    boolean holdsGas() {
        int kind = world.kind(x, y, z);
        int cell = GasSection.index(x, y, z);
        if (section.setKind(cell, kind)) {
            grid.markDirty(section, cell);
        }
        return GasWorld.holdsGas(kind);
    }

    /** Returns the volume of the other gases in this cell. */
    int othersHere() {
        int total = 0;
        for (int s = section.slotAt(section.index[slot] & 0xFFFF); s >= 0; s = section.next[s]) {
            if (s != slot) {
                total += section.amount[s] + section.pending[s];
            }
        }
        return total;
    }

    /** Returns whether another cell has this gas. */
    boolean sameGasAt(int px, int py, int pz) {
        GasSection other = grid.section(px, py, pz);
        return other != null && other.slotOf(GasSection.index(px, py, pz), gas) >= 0;
    }

    /** Returns the volume of this gas in another cell, without pending gas. */
    int amountAt(int px, int py, int pz) {
        GasSection other = grid.section(px, py, pz);
        if (other == null) {
            return 0;
        }
        int s = other.slotOf(GasSection.index(px, py, pz), gas);
        return s < 0 ? 0 : other.amount[s];
    }

    /** Returns the volume of this gas in another cell, including pending gas. */
    int totalAt(int px, int py, int pz) {
        return grid.amountOf(px, py, pz, gas);
    }

    int roomAt(int px, int py, int pz) {
        return GasProperties.maxAmount - grid.cellTotal(px, py, pz);
    }

    int roomAt(long pos) {
        return roomAt(unpackX(pos), unpackY(pos), unpackZ(pos));
    }

    boolean hasSameGasNeighbor() {
        for (int d = 0; d < 6; d++) {
            if (sameGasAt(x + DX[d], y + DY[d], z + DZ[d]) && opensTo(d)) {
                return true;
            }
        }
        return false;
    }

    boolean opensTo(int dir) {
        int nx = x + DX[dir];
        int ny = y + DY[dir];
        int nz = z + DZ[dir];
        GasSection next = grid.section(nx, ny, nz);
        return section.opens(GasSection.index(x, y, z), dir)
                && (next == null || next.opens(GasSection.index(nx, ny, nz), dir ^ 1));
    }

    long resolve(int dir) {
        return resolve(x, y, z, dir);
    }

    long resolve(long from, int dir) {
        return resolve(unpackX(from), unpackY(from), unpackZ(from), dir);
    }

    /**
     * Finds the target cell in a direction, skipping up to {@code MAX_DECOR_SKIP} thin blocks. Doesn't check its free
     * space.
     */
    long resolve(int px, int py, int pz, int dir) {
        GasSection from = px == x && py == y && pz == z ? section : grid.section(px, py, pz);
        if (from != null && !from.opens(GasSection.index(px, py, pz), dir)) {
            return NONE;
        }
        int cx = px + DX[dir];
        int cy = py + DY[dir];
        int cz = pz + DZ[dir];
        for (int steps = 0; steps <= MAX_DECOR_SKIP; steps++) {
            GasSection occupied = grid.section(cx, cy, cz);
            if (occupied != null && occupied.slot(cx, cy, cz) >= 0) {
                return occupied.opens(GasSection.index(cx, cy, cz), dir ^ 1) ? pack(cx, cy, cz) : NONE;
            }
            int kind = world.kind(cx, cy, cz);
            if (GasWorld.holdsGas(kind)) {
                return GasWorld.opens(kind, dir ^ 1) ? pack(cx, cy, cz) : NONE;
            }
            if (kind == GasWorld.BLOCKED) {
                return NONE;
            }
            cx += DX[dir];
            cy += DY[dir];
            cz += DZ[dir];
        }
        return NONE;
    }

    /** Volume below which a cell is too thin to spread, and joins its neighbors instead. */
    static int thinLimit() {
        return Math.max(GasProperties.minAmount + 1, GasProperties.maxAmount / 15);
    }

    /** Smallest difference between two cells that is evened out. */
    static int deadband() {
        return Math.max(1, thinLimit() / 2);
    }

    /**
     * Returns the density at a temperature. As with an ideal gas, it falls with the absolute temperature, where ambient
     * is 300.
     */
    static float densityAt(GasBehavior behavior, int degrees) {
        return degrees <= 0 ? behavior.density() : behavior.density() * 300f / (300f + degrees);
    }
}
