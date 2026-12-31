package com.volatilelib.mod.core.sim;

/** Cell positions packed in a long, and the directions between cells in the order of {@code Direction}. */
final class CellPos {
    static final int DOWN = 0;
    static final int UP = 1;
    static final int NORTH = 2;
    static final int SOUTH = 3;
    static final int WEST = 4;
    static final int EAST = 5;

    static final int[] DX = {0, 0, 0, 0, -1, 1};
    static final int[] DY = {-1, 1, 0, 0, 0, 0};
    static final int[] DZ = {0, 0, -1, 1, 0, 0};

    /** Returned instead of a position when there is none. */
    static final long NONE = Long.MIN_VALUE;

    private CellPos() {}

    static long pack(int x, int y, int z) {
        return (x & 0x3FFFFFFL) << 38 | (z & 0x3FFFFFFL) << 12 | (y & 0xFFFL);
    }

    static int unpackX(long pos) {
        return (int) (pos >> 38);
    }

    static int unpackY(long pos) {
        return (int) (pos << 52 >> 52);
    }

    static int unpackZ(long pos) {
        return (int) (pos << 26 >> 38);
    }
}
