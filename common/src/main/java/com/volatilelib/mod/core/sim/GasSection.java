package com.volatilelib.mod.core.sim;

import java.util.Arrays;
import java.util.BitSet;

/**
 * The gases of a 16x16x16 section.
 *
 * <p>Each slot is a gas in a cell, and gases in the same cell are linked by {@link #next}. Removing a slot moves the
 * last one to its place, so indices are only valid until the next removal.
 */
public final class GasSection {
    public static final byte BURNING = 1;

    /** Highest temperature, in degrees above ambient. */
    public static final int MAX_HEAT = 3000;

    public final int sx;
    public final int sy;
    public final int sz;
    public int count;

    public short[] index = new short[16];
    public short[] gas = new short[16];
    public int[] amount = new int[16];
    public int[] pending = new int[16];

    /** Degrees above ambient. {@code pendingHeat} is multiplied by the pending volume. */
    public short[] heat = new short[16];

    public long[] pendingHeat = new long[16];
    public byte[] streak = new byte[16];
    public byte[] flags = new byte[16];
    public byte[] shown = new byte[16];
    public int[] born = new int[16];

    /** The next gas in the same cell, or -1. */
    public short[] next = new short[16];

    private final short[] firstOf = new short[4096];

    /** Cells to send to clients. */
    public final BitSet dirty = new BitSet(4096);

    /** Dirty cells whose gas was moved by a body. Null if there are none. */
    public BitSet carried;

    public boolean queued;
    public int leakSoundTick = Integer.MIN_VALUE / 2;

    /** Whether the decompression sound was played, and when. */
    public boolean decompressed;

    public int burstTick = Integer.MIN_VALUE / 2;

    /** Distance moved by the wind, in blocks. See {@link GasSim#blow}. */
    double driftX;

    double driftZ;

    /** Order of the section along the wind. */
    int downwind;

    /** {@link GasWorld#kind} of the duct cells, and 0 for the others. Null if there are no ducts. */
    private short[] ducts;

    public GasSection(int sx, int sy, int sz) {
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        Arrays.fill(firstOf, (short) -1);
    }

    public static int index(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | (x & 15);
    }

    /** Returns the slot of the first gas of a cell, or -1. Use {@link #next} for the others. */
    public int slot(int x, int y, int z) {
        return firstOf[index(x, y, z)];
    }

    public int slotAt(int index) {
        return firstOf[index];
    }

    /** Returns the slot of a gas in a cell, or -1. */
    public int slotOf(int cell, int gasId) {
        for (int s = firstOf[cell]; s >= 0; s = next[s]) {
            if (gas[s] == gasId) {
                return s;
            }
        }
        return -1;
    }

    /** Returns whether the cell became a duct or stopped being one. */
    boolean setKind(int cell, int kind) {
        boolean duct = GasWorld.isDuct(kind);
        if (duct && ducts == null) {
            ducts = new short[4096];
        }
        if (ducts == null) {
            return false;
        }
        boolean changed = duct != isDuct(cell);
        ducts[cell] = (short) (duct ? kind : 0);
        return changed;
    }

    public boolean isDuct(int cell) {
        return ducts != null && ducts[cell] != 0;
    }

    /** Returns whether gas can leave the cell in this direction. */
    boolean opens(int cell, int dir) {
        return ducts == null || GasWorld.opens(ducts[cell], dir);
    }

    /** Returns volume * degrees, including pending gas. */
    long energy(int s) {
        return (long) (amount[s] + Math.min(0, pending[s])) * heat[s] + pendingHeat[s];
    }

    int add(int cell, int gasId, int volume, byte level, int tick) {
        if (count == index.length) {
            int size = count * 2;
            index = Arrays.copyOf(index, size);
            gas = Arrays.copyOf(gas, size);
            amount = Arrays.copyOf(amount, size);
            pending = Arrays.copyOf(pending, size);
            heat = Arrays.copyOf(heat, size);
            pendingHeat = Arrays.copyOf(pendingHeat, size);
            streak = Arrays.copyOf(streak, size);
            flags = Arrays.copyOf(flags, size);
            shown = Arrays.copyOf(shown, size);
            born = Arrays.copyOf(born, size);
            next = Arrays.copyOf(next, size);
        }
        int slot = count++;
        index[slot] = (short) cell;
        gas[slot] = (short) gasId;
        amount[slot] = volume;
        pending[slot] = 0;
        heat[slot] = 0;
        pendingHeat[slot] = 0L;
        streak[slot] = 0;
        flags[slot] = 0;
        shown[slot] = level;
        born[slot] = tick;
        next[slot] = firstOf[cell];
        firstOf[cell] = (short) slot;
        return slot;
    }

    void remove(int slot) {
        unlink(slot);
        int last = --count;
        if (slot != last) {
            // Update the reference to the slot that was moved
            int cell = index[last] & 0xFFFF;
            if (firstOf[cell] == last) {
                firstOf[cell] = (short) slot;
            } else {
                int s = firstOf[cell];
                while (next[s] != last) {
                    s = next[s];
                }
                next[s] = (short) slot;
            }
            index[slot] = index[last];
            gas[slot] = gas[last];
            amount[slot] = amount[last];
            pending[slot] = pending[last];
            heat[slot] = heat[last];
            pendingHeat[slot] = pendingHeat[last];
            streak[slot] = streak[last];
            flags[slot] = flags[last];
            shown[slot] = shown[last];
            born[slot] = born[last];
            next[slot] = next[last];
        }
    }

    private void unlink(int slot) {
        int cell = index[slot] & 0xFFFF;
        if (firstOf[cell] == slot) {
            firstOf[cell] = next[slot];
            return;
        }
        int s = firstOf[cell];
        while (next[s] != slot) {
            s = next[s];
        }
        next[s] = next[slot];
    }
}
