package com.volatilelib.mod.core.sim;

import static com.volatilelib.mod.core.sim.CellPos.EAST;
import static com.volatilelib.mod.core.sim.CellPos.NONE;
import static com.volatilelib.mod.core.sim.CellPos.NORTH;
import static com.volatilelib.mod.core.sim.CellPos.SOUTH;
import static com.volatilelib.mod.core.sim.CellPos.WEST;
import static com.volatilelib.mod.core.sim.CellPos.unpackX;
import static com.volatilelib.mod.core.sim.CellPos.unpackY;
import static com.volatilelib.mod.core.sim.CellPos.unpackZ;

import com.volatilelib.mod.core.GasProperties;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Moves gas under open sky with the wind. Whole cells move one block at a time, so clouds keep their shape. The speed
 * depends on the cohesion, and gas with a cohesion of 1 doesn't move.
 *
 * <p>Sections and cells are processed from the furthest downwind, so that each cell leaves space for the next one.
 */
final class GasDrift {
    private static final Comparator<GasSection> DOWNWIND_FIRST =
            Comparator.comparingInt((GasSection section) -> section.downwind).reversed();

    private final GasGrid grid;
    private final GasWorld world;
    private final CurrentCell cell;

    private final List<GasSection> windy = new ArrayList<>();

    /** Offset of the current section, before and after this pass. */
    private double driftX;

    private double driftZ;
    private double nextDriftX;
    private double nextDriftZ;

    /** Cells of the current section that can move, and the same cells in processing order. */
    private int[] blown = new int[64];

    private int[] blownSorted = new int[64];
    private final int[] blownStart = new int[257];

    GasDrift(GasGrid grid, GasWorld world, CurrentCell cell) {
        this.grid = grid;
        this.world = world;
        this.cell = cell;
    }

    void blow(Iterable<GasGrid.Column> columns) {
        windy.clear();
        for (GasGrid.Column column : columns) {
            for (GasSection section : column.sections.values()) {
                int x = section.sx << 4;
                int y = section.sy << 4;
                int z = section.sz << 4;
                float windX = world.windX(x, y, z);
                float windZ = world.windZ(x, y, z);
                if (windX != 0f || windZ != 0f) {
                    section.downwind = (int) (section.sx * Math.signum(windX) + section.sz * Math.signum(windZ));
                    windy.add(section);
                }
            }
        }
        windy.sort(DOWNWIND_FIRST);
        for (GasSection section : windy) {
            blow(section);
        }
        windy.clear();
    }

    private void blow(GasSection section) {
        int cornerX = section.sx << 4;
        int cornerY = section.sy << 4;
        int cornerZ = section.sz << 4;
        float windX = world.windX(cornerX, cornerY, cornerZ);
        float windZ = world.windZ(cornerX, cornerY, cornerZ);
        double speed = Math.sqrt(windX * windX + windZ * windZ);
        double blocks = Math.min(1.0, speed * GasProperties.tickInterval / 20.0) / speed;
        driftX = section.driftX;
        driftZ = section.driftZ;
        nextDriftX = grid.driftX = section.driftX += windX * blocks;
        nextDriftZ = grid.driftZ = section.driftZ += windZ * blocks;

        int found = findBlown(section);
        if (found == 0) {
            return;
        }
        sortDownwind(found, windX, windZ);
        for (int i = 0; i < found; i++) {
            int s = section.slotOf(blownSorted[i] & 0xFFF, blownSorted[i] >> 12);
            if (s >= 0) {
                cell.load(section, s);
                carry();
            }
        }
    }

    /** Collects the cells that move in this pass, with the gas above bit 12. Returns how many. */
    private int findBlown(GasSection section) {
        int cornerX = section.sx << 4;
        int cornerY = section.sy << 4;
        int cornerZ = section.sz << 4;
        int found = 0;
        int lastGas = 0;
        boolean moves = false;
        for (int i = 0; i < section.count; i++) {
            if (section.gas[i] != lastGas) {
                lastGas = section.gas[i];
                float share = 1f - GasRegistry.behavior(lastGas).cohesion();
                moves = step(driftX, nextDriftX, share) != 0 || step(driftZ, nextDriftZ, share) != 0;
            }
            int index = section.index[i] & 0xFFFF;
            // Burning gas doesn't move
            if (moves
                    && (section.flags[i] & GasSection.BURNING) == 0
                    && world.openToSky(cornerX | index & 15, cornerY | index >> 8 & 15, cornerZ | index >> 4 & 15)) {
                if (found == blown.length) {
                    blown = Arrays.copyOf(blown, found * 2);
                    blownSorted = new int[found * 2];
                }
                blown[found++] = index | lastGas << 12;
            }
        }
        return found;
    }

    /** Counting sort by horizontal position, starting from the side the wind blows to. */
    private void sortDownwind(int found, float windX, float windZ) {
        int flip = (windX > 0f ? 15 : 0) | (windZ > 0f ? 15 << 4 : 0);
        Arrays.fill(blownStart, 0);
        for (int i = 0; i < found; i++) {
            blownStart[((blown[i] ^ flip) & 0xFF) + 1]++;
        }
        for (int i = 0; i < 256; i++) {
            blownStart[i + 1] += blownStart[i];
        }
        for (int i = 0; i < found; i++) {
            blownSorted[blownStart[(blown[i] ^ flip) & 0xFF]++] = blown[i];
        }
    }

    /** Returns how many blocks to move when the offset changes, for gas that follows this share of the wind. */
    private static int step(double before, double after, float share) {
        return (int) (Math.floor(after * share) - Math.floor(before * share));
    }

    /** Moves the current cell one block along the wind, possibly in both axes. */
    private void carry() {
        long target = findTarget();
        GasSection section = cell.section;
        int volume = cell.amount + section.pending[cell.slot];
        if (target == NONE || volume <= 0) {
            return;
        }
        int nx = unpackX(target);
        int ny = unpackY(target);
        int nz = unpackZ(target);
        int degrees = (int) Math.max(0L, Math.min(GasSection.MAX_HEAT, section.energy(cell.slot) / volume));
        // Gas that leaves the simulated area is lost, to avoid accumulating at its border
        if ((nx >> 4 != cell.x >> 4 || nz >> 4 != cell.z >> 4) && !world.simulates(nx >> 4, nz >> 4)) {
            cell.remove();
            cell.reportLoss(volume, GasWorld.LOST_TO_SKY);
            return;
        }
        int moved = Math.min(volume, cell.roomAt(nx, ny, nz));
        if (moved <= 0) {
            return;
        }
        boolean fresh = grid.amountOf(nx, ny, nz, cell.gas) == 0;
        // Add before removing, otherwise an empty section would be discarded
        grid.give(nx, ny, nz, cell.gas, moved, degrees);
        if (moved == volume) {
            cell.remove();
        } else {
            grid.take(cell.x, cell.y, cell.z, cell.gas, moved);
        }
        if (fresh) {
            // The cell still has to run its normal cycle
            GasSection to = grid.section(nx, ny, nz);
            to.born[to.slotOf(GasSection.index(nx, ny, nz), cell.gas)] = grid.tick - 1;
        }
    }

    private long findTarget() {
        float share = 1f - cell.behavior.cohesion();
        int stepX = step(driftX, nextDriftX, share);
        int stepZ = step(driftZ, nextDriftZ, share);
        long target = stepX == 0 ? NONE : cell.resolve(stepX > 0 ? EAST : WEST);
        if (stepZ == 0) {
            return target;
        }
        int dir = stepZ > 0 ? SOUTH : NORTH;
        long corner = target == NONE ? cell.resolve(dir) : cell.resolve(target, dir);
        return corner == NONE ? target : corner;
    }
}
