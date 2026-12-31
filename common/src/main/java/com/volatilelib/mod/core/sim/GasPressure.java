package com.volatilelib.mod.core.sim;

import static com.volatilelib.mod.core.sim.CellPos.DX;
import static com.volatilelib.mod.core.sim.CellPos.DY;
import static com.volatilelib.mod.core.sim.CellPos.DZ;
import static com.volatilelib.mod.core.sim.CellPos.NONE;
import static com.volatilelib.mod.core.sim.CellPos.unpackX;
import static com.volatilelib.mod.core.sim.CellPos.unpackY;
import static com.volatilelib.mod.core.sim.CellPos.unpackZ;

import com.volatilelib.mod.core.GasProperties;

/** Moves gas above the normal pressure, with its jets and sounds. */
final class GasPressure {
    /** Above this pressure, a cell is processed up to {@code FAST_RELIEF_PASSES} times per tick. */
    private static final float FAST_RELIEF_RATIO = 3f;

    private static final int FAST_RELIEF_PASSES = 4;

    /** Pressure where jets start, and where they reach their full strength. */
    private static final float JET_MIN_RATIO = 2f;

    private static final float JET_MAX_RATIO = 5f;

    /** Jets are up to twice as strong for this long after opening. */
    private static final int BURST_TICKS = 20;

    private static final float BURST_BOOST = 2f;

    private static final int LEAK_SOUND_TICKS = 20;
    private static final float LEAK_SOUND_MIN_RATIO = 1.1f;

    /** Highest pressure of the breeze sound. Above it, wind and then decompression. */
    private static final float BREEZE_MAX_RATIO = 1.5f;

    private static final float WIND_MAX_RATIO = 3f;

    /** Volume per tick that counts as strong flow in a passage. */
    private static final int STRONG_FLOW = 150;

    private final GasGrid grid;
    private final GasWorld world;
    private final CurrentCell cell;

    GasPressure(GasGrid grid, GasWorld world, CurrentCell cell) {
        this.grid = grid;
        this.world = world;
        this.cell = cell;
    }

    /** Moves the compressed gas of a section. Returns whether something moved. */
    boolean tick(GasSection section) {
        boolean moved = false;
        for (int i = section.count - 1; i >= 0; i--) {
            // Process cells with high pressure several times per tick
            for (int pass = 0; pass < FAST_RELIEF_PASSES && i < section.count && relieve(section, i); pass++) {
                moved = true;
                if (totalOf(section, i) < FAST_RELIEF_RATIO * GasProperties.maxAmount) {
                    break;
                }
            }
        }
        return moved;
    }

    /** Returns the volume of all gases in the cell of a slot, including pending gas. */
    private static int totalOf(GasSection section, int slot) {
        int total = 0;
        for (int s = section.slotAt(section.index[slot] & 0xFFFF); s >= 0; s = section.next[s]) {
            total += section.amount[s] + section.pending[s];
        }
        return total;
    }

    /**
     * Moves the volume above the maximum to neighbors with less pressure, in any direction. Returns whether something
     * moved.
     */
    private boolean relieve(GasSection section, int slot) {
        if (section.born[slot] == grid.tick || totalOf(section, slot) <= GasProperties.maxAmount) {
            return false;
        }
        cell.load(section, slot);
        // Empty cells are left by an exchange. The normal cycle will remove them
        if (!cell.holdsGas() || cell.amount + section.pending[slot] <= 0) {
            return false;
        }
        cell.commitPending();

        int total = cell.amount + cell.othersHere();
        int receivers = countReceivers(total);
        if (receivers == 0) {
            cell.store();
            return false;
        }

        int excess = total - GasProperties.maxAmount;
        float share = cell.amount / (float) total;
        int movedTotal = 0;
        // Gas moving inside the pocket makes no sound
        boolean intoOpen = false;
        for (int d = 0; d < 6 && excess > 0 && cell.amount > 0; d++) {
            long target = cell.resolve(d);
            if (target == NONE) {
                continue;
            }
            int neighborTotal = totalAt(target);
            int difference = total - neighborTotal;
            if (difference <= CurrentCell.deadband()) {
                continue;
            }
            int flow = Math.min(difference / (receivers + 1), excess);
            int moved = Math.min(Math.round(flow * share), cell.amount);
            if (moved > 0) {
                cell.moveTo(target, moved);
                intoOpen |= neighborTotal < GasProperties.maxAmount;
                grid.wake(unpackX(target), unpackY(target), unpackZ(target));
                movedTotal += moved;
                pushJet(d, total, moved, flow);
            }
            excess -= flow;
        }
        cell.store();
        if (movedTotal <= 0) {
            return false;
        }
        section.streak[slot] = 0;
        grid.wakeAround(cell.x, cell.y, cell.z);
        grid.markChanged(section);
        if (intoOpen || movedTotal >= STRONG_FLOW) {
            playLeak(total, intoOpen);
        }
        return true;
    }

    private int countReceivers(int total) {
        int receivers = 0;
        for (int d = 0; d < 6; d++) {
            long target = cell.resolve(d);
            if (target != NONE && total - totalAt(target) > CurrentCell.deadband()) {
                receivers++;
            }
        }
        return receivers;
    }

    private int totalAt(long pos) {
        return grid.cellTotal(unpackX(pos), unpackY(pos), unpackZ(pos));
    }

    private void pushJet(int dir, int total, int moved, int flow) {
        float push = (total / (float) GasProperties.maxAmount - JET_MIN_RATIO) / (JET_MAX_RATIO - JET_MIN_RATIO);
        if (push > 0f) {
            // Jets are stronger right after opening
            float burst = grid.tick - cell.section.burstTick < BURST_TICKS ? BURST_BOOST : 1f;
            world.gasJet(
                    cell.x,
                    cell.y,
                    cell.z,
                    DX[dir],
                    DY[dir],
                    DZ[dir],
                    Math.min(1f, push) * burst * moved / (float) flow);
        }
    }

    /** Plays a sound based on the pressure of the cell, at most once per section every {@code LEAK_SOUND_TICKS}. */
    private void playLeak(int total, boolean intoOpen) {
        GasSection section = cell.section;
        // Too weak to hear
        if (total < LEAK_SOUND_MIN_RATIO * GasProperties.maxAmount
                || grid.tick - section.leakSoundTick < LEAK_SOUND_TICKS) {
            return;
        }
        boolean corridor = inCorridor();
        // Inside the pocket, only a strong flow in a passage makes a sound
        if (!intoOpen && !corridor) {
            return;
        }
        section.leakSoundTick = grid.tick;
        float ratio = total / (float) GasProperties.maxAmount;
        if (corridor && ratio <= WIND_MAX_RATIO) {
            play(GasWorld.LEAK_HISS, Math.min(1f, (ratio - 1f) / (WIND_MAX_RATIO - 1f)));
        } else if (ratio <= BREEZE_MAX_RATIO) {
            play(GasWorld.LEAK_BREEZE, (ratio - 1f) / (BREEZE_MAX_RATIO - 1f));
        } else if (ratio <= WIND_MAX_RATIO) {
            play(GasWorld.LEAK_WIND, (ratio - BREEZE_MAX_RATIO) / (WIND_MAX_RATIO - BREEZE_MAX_RATIO));
        } else if (!section.decompressed) {
            // The decompression is only played once per opening
            section.decompressed = true;
            section.burstTick = grid.tick;
            play(GasWorld.LEAK_DECOMPRESSION, Math.min(1f, (ratio - WIND_MAX_RATIO) / 2f));
        } else {
            play(corridor ? GasWorld.LEAK_HISS : GasWorld.LEAK_WIND, 1f);
        }
    }

    private void play(int kind, float strength) {
        world.gasLeak(cell.x, cell.y, cell.z, kind, strength);
    }

    /** Returns whether the cell has only two open sides, opposite to each other. */
    private boolean inCorridor() {
        int open = 0;
        for (int d = 0; d < 6; d++) {
            if (world.kind(cell.x + DX[d], cell.y + DY[d], cell.z + DZ[d]) != GasWorld.BLOCKED) {
                open |= 1 << d;
            }
        }
        return open == 0b11 || open == 0b1100 || open == 0b110000;
    }
}
