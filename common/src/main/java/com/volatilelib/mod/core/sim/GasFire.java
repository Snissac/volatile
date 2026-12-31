package com.volatilelib.mod.core.sim;

import static com.volatilelib.mod.core.sim.CellPos.DX;
import static com.volatilelib.mod.core.sim.CellPos.DY;
import static com.volatilelib.mod.core.sim.CellPos.DZ;
import static com.volatilelib.mod.core.sim.CellPos.pack;
import static com.volatilelib.mod.core.sim.CellPos.unpackX;
import static com.volatilelib.mod.core.sim.CellPos.unpackY;
import static com.volatilelib.mod.core.sim.CellPos.unpackZ;

import com.volatilelib.mod.core.GasProperties;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Random;

/** Ignition, burning and explosions. */
final class GasFire {
    /** Volume burned in each cycle. */
    private static final int BURN_RATE = 60;

    private static final int BURN_HEAT = 600;

    /** Degrees given to other gases next to a burning cell, in each cycle. */
    private static final int BURN_WARMING = 40;

    private static final int EXPLOSION_CELLS = 64;
    private static final int DEFLAGRATION_CELLS = 2048;

    private final GasGrid grid;
    private final GasWorld world;
    private final CurrentCell cell;
    private final Random random;

    GasFire(GasGrid grid, GasWorld world, CurrentCell cell, Random random) {
        this.grid = grid;
        this.world = world;
        this.cell = cell;
        this.random = random;
    }

    /** Ignites or burns the current cell. Returns whether it exploded, in which case the cell no longer exists. */
    boolean tick() {
        if (!cell.burning() && isExposed() && shouldIgnite() && ignite()) {
            return true;
        }
        if (cell.burning()) {
            burn();
        }
        return false;
    }

    private boolean isExposed() {
        for (int d = 0; d < 6; d++) {
            if (!cell.sameGasAt(cell.x + DX[d], cell.y + DY[d], cell.z + DZ[d])) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns whether the cell ignites in this cycle. The chance grows with the temperature. Without a flame nearby,
     * the gas has to be above its ignition temperature.
     */
    private boolean shouldIgnite() {
        float scale = cell.heat / (float) GasProperties.autoIgnitionHeat;
        if (world.ignitionNear(cell.x, cell.y, cell.z, Math.max(1, GasProperties.volatility))) {
            return random.nextFloat() < 0.5f + 0.5f * Math.min(1f, scale);
        }
        return scale >= 1f && random.nextFloat() < Math.min(1f, 0.1f + scale - 1f);
    }

    /** Ignites the current cell. Returns whether it exploded. */
    boolean ignite() {
        if (cell.burning() || !cell.behavior.flammable()) {
            return false;
        }
        if (cell.behavior.explosive() > 0f && cell.amount >= GasProperties.explosionThreshold) {
            explode();
            return true;
        }
        cell.section.flags[cell.slot] |= GasSection.BURNING;
        grid.markChanged(cell.section);
        return false;
    }

    /** Consumes the gas, places flames on its surface and spreads to the neighbors. */
    private void burn() {
        cell.lose(BURN_RATE, GasWorld.LOST_TO_FIRE);
        cell.heat = Math.max(cell.heat, BURN_HEAT);
        cell.store();
        int top = topOfColumn();
        if (grid.gasAt(cell.x, top, cell.z) == 0 && world.kind(cell.x, top, cell.z) == GasWorld.AIR) {
            world.placeFire(cell.x, top, cell.z);
        }
        world.smoke(cell.x, cell.y, cell.z);
        for (int d = 0; d < 6; d++) {
            int nx = cell.x + DX[d];
            int ny = cell.y + DY[d];
            int nz = cell.z + DZ[d];
            GasSection section = grid.section(nx, ny, nz);
            if (section == null || !cell.opensTo(d)) {
                continue;
            }
            // The same gas ignites, and other gases are heated
            for (int s = section.slot(nx, ny, nz); s >= 0; s = section.next[s]) {
                if (section.gas[s] == cell.gas) {
                    section.flags[s] |= GasSection.BURNING;
                } else {
                    section.heat[s] = (short) Math.min(GasSection.MAX_HEAT, section.heat[s] + BURN_WARMING);
                    section.streak[s] = 0;
                }
            }
        }
    }

    /** Removes the flames above the current cell. */
    void putOut() {
        world.removeFire(cell.x, topOfColumn(), cell.z);
    }

    private int topOfColumn() {
        int top = cell.y + 1;
        for (int scanned = 0; scanned < 32 && cell.sameGasAt(cell.x, top, cell.z); scanned++) {
            top++;
        }
        return top;
    }

    /**
     * Explodes the connected cells as a single explosion. Its strength depends on their volume and concentration.
     */
    private void explode() {
        LongOpenHashSet pocket = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        pocket.add(pack(cell.x, cell.y, cell.z));
        queue.enqueue(pack(cell.x, cell.y, cell.z));
        long total = cell.amount;
        while (!queue.isEmpty() && pocket.size() < EXPLOSION_CELLS) {
            long current = queue.dequeueLong();
            for (int d = 0; d < 6; d++) {
                int nx = unpackX(current) + DX[d];
                int ny = unpackY(current) + DY[d];
                int nz = unpackZ(current) + DZ[d];
                if (cell.sameGasAt(nx, ny, nz) && pocket.add(pack(nx, ny, nz))) {
                    queue.enqueue(pack(nx, ny, nz));
                    total += cell.amountAt(nx, ny, nz);
                }
            }
        }
        burnAround(pocket, queue);
        for (long pos : pocket) {
            int px = unpackX(pos);
            int py = unpackY(pos);
            int pz = unpackZ(pos);
            GasSection section = grid.section(px, py, pz);
            int s = section == null ? -1 : section.slotOf(GasSection.index(px, py, pz), cell.gas);
            if (s >= 0) {
                world.dissipated(px, py, pz, cell.gas, section.amount[s] + section.pending[s], GasWorld.LOST_TO_FIRE);
                grid.remove(section, s, px, py, pz);
            }
        }
        float concentration = Math.min(1f, total / (float) (pocket.size() * GasProperties.maxAmount));
        float volume = Math.min(8f, 1f + total / (float) GasProperties.maxAmount);
        world.explode(cell.x, cell.y, cell.z, cell.behavior.explosive() * volume * concentration);
    }

    /** Burns the cells connected to an explosion, to avoid a chain of explosions. */
    private void burnAround(LongOpenHashSet pocket, LongArrayFIFOQueue queue) {
        LongOpenHashSet lit = new LongOpenHashSet();
        while (!queue.isEmpty() && lit.size() < DEFLAGRATION_CELLS) {
            long current = queue.dequeueLong();
            for (int d = 0; d < 6; d++) {
                int nx = unpackX(current) + DX[d];
                int ny = unpackY(current) + DY[d];
                int nz = unpackZ(current) + DZ[d];
                long pos = pack(nx, ny, nz);
                if (pocket.contains(pos) || !cell.sameGasAt(nx, ny, nz) || !lit.add(pos)) {
                    continue;
                }
                queue.enqueue(pos);
                GasSection section = grid.section(nx, ny, nz);
                int s = section.slotOf(GasSection.index(nx, ny, nz), cell.gas);
                section.flags[s] |= GasSection.BURNING;
                section.heat[s] = (short) Math.max(section.heat[s], BURN_HEAT);
                section.streak[s] = 0;
                grid.markChanged(section);
            }
        }
    }
}
