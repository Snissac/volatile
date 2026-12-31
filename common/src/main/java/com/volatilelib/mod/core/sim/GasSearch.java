package com.volatilelib.mod.core.sim;

import static com.volatilelib.mod.core.sim.CellPos.EAST;
import static com.volatilelib.mod.core.sim.CellPos.NONE;
import static com.volatilelib.mod.core.sim.CellPos.NORTH;
import static com.volatilelib.mod.core.sim.CellPos.SOUTH;
import static com.volatilelib.mod.core.sim.CellPos.WEST;
import static com.volatilelib.mod.core.sim.CellPos.pack;
import static com.volatilelib.mod.core.sim.CellPos.unpackX;
import static com.volatilelib.mod.core.sim.CellPos.unpackY;
import static com.volatilelib.mod.core.sim.CellPos.unpackZ;

import com.volatilelib.mod.core.GasProperties;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;

/** Breadth-first searches from the current cell. Both return the direction of the first step, or -1. */
final class GasSearch {
    private static final int CLOUD_RANGE = 6;
    private static final int CLOUD_MAX_VISITS = 128;
    private static final int[] HORIZONTAL = {NORTH, EAST, SOUTH, WEST};
    private static final byte NO_STEP = -1;

    private final CurrentCell cell;

    /** Reused buffers. The simulation is single-threaded and searches are never nested. */
    private final LongArrayFIFOQueue queue = new LongArrayFIFOQueue();

    private final Long2ByteOpenHashMap firstStep = new Long2ByteOpenHashMap();

    GasSearch(CurrentCell cell) {
        this.cell = cell;
    }

    private void start() {
        queue.clear();
        firstStep.clear();
        firstStep.put(pack(cell.x, cell.y, cell.z), NO_STEP);
    }

    /** Searches for a cell on the same level where the gas can fall or rise. */
    int towardsDrain(int against) {
        start();
        for (int dir : HORIZONTAL) {
            long target = cell.resolve(dir);
            if (target == NONE) {
                continue;
            }
            if (isDrain(target, against)) {
                return dir;
            }
            if (!firstStep.containsKey(target)) {
                firstStep.put(target, (byte) dir);
                queue.enqueue(target);
            }
        }
        for (int depth = 2; depth <= GasProperties.drainSearchRange && !queue.isEmpty(); depth++) {
            for (int left = queue.size(); left > 0; left--) {
                long current = queue.dequeueLong();
                byte step = firstStep.get(current);
                for (int dir : HORIZONTAL) {
                    long target = cell.resolve(current, dir);
                    if (target == NONE || firstStep.containsKey(target)) {
                        continue;
                    }
                    firstStep.put(target, step);
                    if (isDrain(target, against)) {
                        return step;
                    }
                    queue.enqueue(target);
                }
            }
        }
        return -1;
    }

    private boolean isDrain(long pos, int against) {
        long below = cell.resolve(pos, against ^ 1);
        return below != NONE && cell.roomAt(below) > 0;
    }

    /** Searches for the nearest cell with more of the same gas. */
    int towardsCloud() {
        int threshold = cell.amount + CurrentCell.deadband();
        start();
        for (int d = 0; d < 6; d++) {
            long target = cell.resolve(d);
            if (target == NONE || firstStep.containsKey(target)) {
                continue;
            }
            firstStep.put(target, (byte) d);
            if (!hasGas(target)) {
                queue.enqueue(target);
            } else if (amountAt(target) > threshold) {
                return d;
            }
        }
        int visited = firstStep.size();
        for (int depth = 2; depth <= CLOUD_RANGE && !queue.isEmpty() && visited < CLOUD_MAX_VISITS; depth++) {
            for (int left = queue.size(); left > 0; left--) {
                long current = queue.dequeueLong();
                byte step = firstStep.get(current);
                for (int d = 0; d < 6; d++) {
                    long target = cell.resolve(current, d);
                    if (target == NONE || firstStep.containsKey(target)) {
                        continue;
                    }
                    firstStep.put(target, step);
                    visited++;
                    if (!hasGas(target)) {
                        queue.enqueue(target);
                    } else if (amountAt(target) > threshold) {
                        return step;
                    }
                }
            }
        }
        return -1;
    }

    private boolean hasGas(long pos) {
        return cell.sameGasAt(unpackX(pos), unpackY(pos), unpackZ(pos));
    }

    private int amountAt(long pos) {
        return cell.amountAt(unpackX(pos), unpackY(pos), unpackZ(pos));
    }
}
