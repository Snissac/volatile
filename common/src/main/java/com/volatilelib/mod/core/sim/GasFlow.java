package com.volatilelib.mod.core.sim;

import static com.volatilelib.mod.core.sim.CellPos.DOWN;
import static com.volatilelib.mod.core.sim.CellPos.DX;
import static com.volatilelib.mod.core.sim.CellPos.DY;
import static com.volatilelib.mod.core.sim.CellPos.DZ;
import static com.volatilelib.mod.core.sim.CellPos.NONE;
import static com.volatilelib.mod.core.sim.CellPos.UP;
import static com.volatilelib.mod.core.sim.CellPos.pack;
import static com.volatilelib.mod.core.sim.CellPos.unpackX;
import static com.volatilelib.mod.core.sim.CellPos.unpackY;
import static com.volatilelib.mod.core.sim.CellPos.unpackZ;

import com.volatilelib.mod.core.GasProperties;
import java.util.Random;

/**
 * Moves the gas of the current cell by its density: falling, rising, spreading and mixing with other gases.
 *
 * <p>{@code against} is the direction opposite to where the gas wants to go, or -1 if it has the density of air.
 */
final class GasFlow {
    private static final float MIX_RATE = 0.125f;

    /** Gases this close to the density of air don't rise or fall. */
    private static final float NEUTRAL_BAND = 0.02f;

    /** Smallest density difference between two gases that trade places. */
    private static final float SINK_BAND = 0.05f;

    private final GasGrid grid;
    private final CurrentCell cell;
    private final GasSearch search;
    private final Random random;

    /** Reused buffers of {@link #spreadEvenly}: neighbors with only air, and neighbors with less of the same gas. */
    private final long[] spreadAir = new long[6];

    private final long[] spreadGas = new long[6];
    private final int[] spreadGasDiff = new int[6];
    private final int[] spreadGasRoom = new int[6];

    GasFlow(GasGrid grid, CurrentCell cell, Random random) {
        this.grid = grid;
        this.cell = cell;
        this.search = new GasSearch(cell);
        this.random = random;
    }

    /** Moves the gas. Returns whether it is falling slowly, and so is not at rest. */
    boolean move(long cycle, boolean evaporating) {
        int against = cell.density > 1f + NEUTRAL_BAND ? UP : cell.density < 1f - NEUTRAL_BAND ? DOWN : -1;
        if (against < 0) {
            moveNeutral(evaporating);
            return false;
        }
        int period = periodFor(Math.abs(cell.density - 1f));
        boolean canFall = favoredHasRoom(against);
        boolean falls = period <= 1 || cycle % period == 0;
        if (!canFall) {
            sinkThrough(against, cycle);
        } else if (falls) {
            transferFavored(against);
        }
        // If the gas can fall, spread at the same speed to avoid bridges in the air
        if (!canFall || falls) {
            moveSideways(against);
        }
        return canFall && period > 1;
    }

    private void moveNeutral(boolean evaporating) {
        if (cell.amount >= CurrentCell.thinLimit()) {
            spread(-1, -1);
            mixSideways(-1);
        } else if (!evaporating) {
            // Merging would turn thin mist into small balls
            joinRichest(-1, -1);
        }
    }

    private void moveSideways(int against) {
        int drainDir = search.towardsDrain(against);
        if (cell.amount < CurrentCell.thinLimit()) {
            joinRichest(against, drainDir);
            return;
        }
        boolean anySideHadRoom = spread(against, drainDir);
        int excess = cell.amount + cell.othersHere() - GasProperties.maxAmount;
        if (!anySideHadRoom && excess > 0) {
            transferOverflow(against, excess);
        }
        mixSideways(against);
    }

    /** Returns how many cycles the gas waits between moves. */
    private static int periodFor(float densityDifference) {
        float speed = Math.min(1f, GasProperties.diffusionRate * Math.min(1f, densityDifference));
        return speed <= 0f ? Integer.MAX_VALUE : Math.max(1, Math.round(1f / speed));
    }

    // ---------------------------------------------------------------- Vertical

    private boolean favoredHasRoom(int against) {
        if (cell.amount <= 0) {
            return false;
        }
        long target = cell.resolve(against ^ 1);
        return target != NONE && cell.roomAt(target) > 0;
    }

    private void transferFavored(int against) {
        long target = cell.resolve(against ^ 1);
        if (target != NONE) {
            cell.moveTo(target, Math.min(cell.roomAt(target), cell.amount));
        }
    }

    private void transferOverflow(int against, int overflow) {
        long target = cell.resolve(against);
        if (target == NONE) {
            return;
        }
        // Pressure also moves through full cells, otherwise it would be trapped below them
        int pressure =
                (cell.amount + cell.othersHere() - grid.cellTotal(unpackX(target), unpackY(target), unpackZ(target)))
                        / 2;
        cell.moveTo(target, Math.min(Math.min(overflow, Math.max(cell.roomAt(target), pressure)), cell.amount));
    }

    /**
     * Exchanges volume with less dense gases in the preferred direction, faster for larger density differences. The
     * total of each cell stays the same.
     */
    private void sinkThrough(int against, long cycle) {
        if (!GasProperties.stratificationEnabled || cell.amount <= 0) {
            return;
        }
        int favored = against ^ 1;
        long target = cell.resolve(favored);
        if (target == NONE) {
            return;
        }
        int nx = unpackX(target);
        int ny = unpackY(target);
        int nz = unpackZ(target);
        GasSection other = grid.section(nx, ny, nz);
        if (other == null) {
            return;
        }
        float mine = cell.density;
        for (int s = other.slot(nx, ny, nz); s >= 0 && cell.amount > 0; s = other.next[s]) {
            float theirs = CurrentCell.densityAt(GasRegistry.behavior(other.gas[s]), other.heat[s]);
            if (!(favored == DOWN ? mine > theirs + SINK_BAND : mine < theirs - SINK_BAND)) {
                continue;
            }
            int period = periodFor(Math.abs(mine - theirs));
            if (period == Integer.MAX_VALUE || period > 1 && cycle % period != 0) {
                continue;
            }
            if (other.gas[s] == cell.gas) {
                // The same gas at different temperatures exchanges heat (convection)
                int theirHeat = other.heat[s];
                other.heat[s] = (short) cell.heat;
                other.streak[s] = 0;
                cell.heat = theirHeat;
                continue;
            }
            swap(other, s, nx, ny, nz, Math.min(cell.amount, other.amount[s] + other.pending[s]));
        }
    }

    /**
     * Exchanges the same volume of two gases between the current cell and a neighbor, as pending volume. Empty slots
     * are removed in their own cycle, to keep the indices valid.
     */
    private void swap(GasSection other, int otherSlot, int nx, int ny, int nz, int volume) {
        if (volume <= 0) {
            return;
        }
        int otherGas = other.gas[otherSlot];
        int otherHeat = other.heat[otherSlot];
        other.pending[otherSlot] -= volume;
        other.streak[otherSlot] = 0;
        cell.give(nx, ny, nz, cell.gas, volume, cell.heat);
        cell.give(cell.x, cell.y, cell.z, otherGas, volume, otherHeat);
        cell.amount -= volume;
        grid.markChanged(other);
    }

    // ---------------------------------------------------------------- Sideways

    /** Returns whether a direction is up or down, for gas that moves by density. */
    private static boolean isVertical(int dir, int against) {
        return against >= 0 && (dir == against || dir == (against ^ 1));
    }

    /** Smallest volume that can enter a cell without this gas. */
    private int birthMin() {
        return Math.max(
                2 * GasProperties.minAmount + 2, Math.round(2 * CurrentCell.thinLimit() * cell.behavior.cohesion()));
    }

    /** Evens out the gas with its neighbors. Returns whether some neighbor had space. */
    private boolean spread(int against, int drainDir) {
        if (GasProperties.evenSpreadEnabled) {
            return spreadEvenly(against, drainDir);
        }
        boolean anyRoom = false;
        for (int d = 0; d < 6 && cell.amount > 0; d++) {
            if (!isVertical(d, against) && transferSideways(d, d == drainDir)) {
                anyRoom = true;
            }
        }
        return anyRoom;
    }

    /**
     * Moves volume to a neighbor to even them out, or everything that fits if it leads to a drain. Returns whether the
     * neighbor had space.
     */
    private boolean transferSideways(int dir, boolean drain) {
        long target = cell.resolve(dir);
        if (target == NONE) {
            return false;
        }
        int nx = unpackX(target);
        int ny = unpackY(target);
        int nz = unpackZ(target);
        int room = cell.roomAt(nx, ny, nz);
        if (room <= 0) {
            return false;
        }
        int amount = cell.amount;
        if (drain) {
            int wanted = Math.round(Math.min(amount, room) * GasProperties.diffusionRate);
            cell.moveTo(target, Math.min(wanted, Math.min(room, amount)));
            return true;
        }
        if (!cell.sameGasAt(nx, ny, nz)) {
            if (amount >= birthMin()) {
                cell.moveTo(target, Math.min(amount / 2, room));
            }
            return true;
        }
        int diff = amount - cell.totalAt(nx, ny, nz);
        if (diff > CurrentCell.deadband()) {
            int wanted = Math.round(diff / 2f * GasProperties.diffusionRate);
            cell.moveTo(target, Math.min(Math.min(wanted, diff / 2), Math.min(room, amount)));
        }
        return true;
    }

    /** Spreads to all neighbors at the same time, so that clouds grow round. */
    private boolean spreadEvenly(int against, int drainDir) {
        boolean anyRoom = drainDir >= 0 && transferSideways(drainDir, true);
        int airCount = 0;
        int gasCount = 0;
        int deadband = CurrentCell.deadband();
        for (int d = 0; d < 6; d++) {
            if (d == drainDir || isVertical(d, against)) {
                continue;
            }
            long target = cell.resolve(d);
            if (target == NONE) {
                continue;
            }
            int nx = unpackX(target);
            int ny = unpackY(target);
            int nz = unpackZ(target);
            // One lookup for everything, since this runs for each neighbor of each cell
            GasSection next = grid.section(nx, ny, nz);
            int same = -1;
            int room = GasProperties.maxAmount;
            for (int s = next == null ? -1 : next.slot(nx, ny, nz); s >= 0; s = next.next[s]) {
                room -= next.amount[s] + next.pending[s];
                if (next.gas[s] == cell.gas) {
                    same = s;
                }
            }
            if (room <= 0) {
                continue;
            }
            anyRoom = true;
            if (same < 0) {
                spreadAir[airCount++] = target;
                continue;
            }
            int diff = cell.amount - next.amount[same] - next.pending[same];
            if (diff > deadband) {
                spreadGas[gasCount] = target;
                spreadGasDiff[gasCount] = diff;
                spreadGasRoom[gasCount] = room;
                gasCount++;
            }
        }
        if (cell.amount > 0) {
            shareVolume(gasCount, pickAir(airCount));
        }
        return anyRoom;
    }

    /** Shuffles the neighbors with air and drops some of them. Returns how many are left. */
    private int pickAir(int airCount) {
        for (int i = airCount - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            long swap = spreadAir[i];
            spreadAir[i] = spreadAir[j];
            spreadAir[j] = swap;
        }
        if (!GasProperties.proportionalSpreadEnabled) {
            return airCount;
        }
        // Thin gas moves less often, so its border slows down gradually
        float chance = Math.min(1f, cell.amount / (float) GasProperties.maxAmount);
        int kept = 0;
        for (int i = 0; i < airCount; i++) {
            if (random.nextFloat() < chance) {
                spreadAir[kept++] = spreadAir[i];
            }
        }
        return kept;
    }

    private void shareVolume(int gasCount, int airCount) {
        int minShare = (birthMin() + 1) / 2;
        while (airCount > 0 && cell.amount / (gasCount + airCount + 1) < minShare) {
            airCount--;
        }
        int receivers = gasCount + airCount;
        if (receivers == 0) {
            return;
        }
        int airShare = Math.min(cell.amount / (receivers + 1), GasProperties.maxAmount);
        float rate = Math.min(1f, GasProperties.diffusionRate);
        for (int i = 0; i < gasCount; i++) {
            int wanted = Math.round(spreadGasDiff[i] / (float) (receivers + 1) * rate);
            cell.moveTo(spreadGas[i], Math.min(Math.min(wanted, spreadGasRoom[i]), cell.amount));
        }
        for (int i = 0; i < airCount && cell.amount >= airShare; i++) {
            // Other gases also use space
            cell.moveTo(spreadAir[i], Math.min(airShare, cell.roomAt(spreadAir[i])));
        }
    }

    /**
     * Mixes gases that are side by side in full cells. Each gas then follows its own density, so the denser one ends up
     * below.
     */
    private void mixSideways(int against) {
        int deadband = CurrentCell.deadband();
        int minimum = (birthMin() + 1) / 2;
        for (int d = 0; d < 6 && cell.amount > 0; d++) {
            if (isVertical(d, against)) {
                continue;
            }
            long target = cell.resolve(d);
            if (target == NONE) {
                continue;
            }
            int nx = unpackX(target);
            int ny = unpackY(target);
            int nz = unpackZ(target);
            GasSection other = grid.section(nx, ny, nz);
            int first = other == null ? -1 : other.slot(nx, ny, nz);
            // Most cells have no other gas
            if (first < 0 || other.next[first] < 0 && other.gas[first] == cell.gas || cell.roomAt(nx, ny, nz) > 0) {
                continue;
            }
            int diff = cell.amount - cell.totalAt(nx, ny, nz);
            for (int s = first; s >= 0 && diff > deadband; s = other.next[s]) {
                if (other.gas[s] == cell.gas) {
                    continue;
                }
                int theirs = other.amount[s] + other.pending[s];
                int theirDiff = theirs - grid.amountOf(cell.x, cell.y, cell.z, other.gas[s]);
                if (theirDiff <= deadband) {
                    continue;
                }
                int moved = Math.min(Math.round(Math.min(diff, theirDiff) * MIX_RATE), Math.min(cell.amount, theirs));
                if (moved >= minimum) {
                    swap(other, s, nx, ny, nz, moved);
                    diff -= 2 * moved;
                }
            }
        }
    }

    /** Moves all the gas of a thin cell to the drain, or to the neighbor with the most of the same gas. */
    private void joinRichest(int against, int drainDir) {
        if (drainDir >= 0) {
            long target = cell.resolve(drainDir);
            if (target != NONE) {
                cell.moveTo(target, Math.min(cell.amount, cell.roomAt(target)));
            }
            return;
        }
        long best = NONE;
        int bestAmount = cell.amount + CurrentCell.deadband();
        int bestRoom = 0;
        for (int d = 0; d < 6; d++) {
            if (d == against) {
                continue;
            }
            int nx = cell.x + DX[d];
            int ny = cell.y + DY[d];
            int nz = cell.z + DZ[d];
            if (!cell.sameGasAt(nx, ny, nz) || !cell.opensTo(d)) {
                continue;
            }
            int neighbor = cell.totalAt(nx, ny, nz);
            int room = cell.roomAt(nx, ny, nz);
            if (neighbor > bestAmount && room > 0) {
                best = pack(nx, ny, nz);
                bestAmount = neighbor;
                bestRoom = room;
            }
        }
        if (best != NONE) {
            cell.moveTo(best, Math.min(cell.amount, bestRoom));
        } else if (cell.behavior.cohesion() > 0f && !cell.hasSameGasNeighbor()) {
            walkToCloud();
        }
    }

    /** Moves cohesive gas towards the nearest cloud of the same gas. */
    private void walkToCloud() {
        int dir = search.towardsCloud();
        long target = dir < 0 ? NONE : cell.resolve(dir);
        if (target != NONE) {
            cell.give(target, cell.amount);
            cell.amount = 0;
        }
    }
}
