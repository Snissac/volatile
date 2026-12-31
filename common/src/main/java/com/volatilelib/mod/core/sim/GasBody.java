package com.volatilelib.mod.core.sim;

import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.Arrays;

/**
 * The solid blocks of a body and the world cells that they cover.
 *
 * <p>A world cell is covered if its center is inside a solid block. Rotated walls have no holes, because gas only moves
 * between cells that share a face.
 */
public final class GasBody {
    /** Smaller movements are ignored, so that a body at rest doesn't alternate between two positions. */
    private static final double STILL = 0.1;

    /** Avoids rounding differences for centers exactly between two blocks. */
    private static final double TIE = 1e-6;

    /** Number of sides that must be closed for a cell to count as inside. 5 allows a missing roof or an open door. */
    private static final int SURROUNDED = 5;

    public final int sizeX;
    public final int sizeY;
    public final int sizeZ;
    private final boolean[] solid;

    private final int[] room;

    /** Transforms between the box and the world. The rows are x, y and z, each with three factors and an offset. */
    double[] pose;

    private double[] back;
    double[] oldPose;
    private double[] oldBack;

    double[] turnedAt;

    /** The covered world cells, and the cells in rooms with their index in the box. */
    LongArrayList walls = new LongArrayList();

    LongArrayList inside = new LongArrayList();
    IntArrayList insideAt = new IntArrayList();
    LongArrayList oldWalls = new LongArrayList();
    LongArrayList oldInside = new LongArrayList();
    IntArrayList oldInsideAt = new IntArrayList();

    int minX;

    int minY;
    int minZ;
    int maxX;
    int maxY;
    int maxZ;
    private int[] top = new int[0];

    public GasBody(int sizeX, int sizeY, int sizeZ, boolean[] solid) {
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.solid = solid;
        this.room = rooms();
    }

    public int index(int x, int y, int z) {
        return (y * sizeZ + z) * sizeX + x;
    }

    public boolean hasBlocks(int sizeX, int sizeY, int sizeZ, boolean[] solid) {
        return this.sizeX == sizeX && this.sizeY == sizeY && this.sizeZ == sizeZ && Arrays.equals(this.solid, solid);
    }

    public boolean isSolid(int x, int y, int z) {
        return solid[index(x, y, z)];
    }

    private int[] rooms() {
        byte[] sides = new byte[solid.length];
        sweep(sides, sizeX, sizeY, sizeZ, 1, sizeX * sizeZ, sizeX);
        sweep(sides, sizeY, sizeX, sizeZ, sizeX * sizeZ, 1, sizeX);
        sweep(sides, sizeZ, sizeX, sizeY, sizeX, 1, sizeX * sizeZ);
        int[] found = new int[solid.length];
        IntArrayFIFOQueue queue = new IntArrayFIFOQueue();
        int rooms = 0;
        for (int start = 0; start < solid.length; start++) {
            if (solid[start] || sides[start] < SURROUNDED || found[start] != 0) {
                continue;
            }
            found[start] = ++rooms;
            queue.enqueue(start);
            while (!queue.isEmpty()) {
                int at = queue.dequeueInt();
                int x = at % sizeX;
                int z = at / sizeX % sizeZ;
                int y = at / sizeX / sizeZ;
                for (int d = 0; d < 6; d++) {
                    int next = local(x + CellPos.DX[d], y + CellPos.DY[d], z + CellPos.DZ[d]);
                    if (next >= 0 && !solid[next] && sides[next] >= SURROUNDED && found[next] == 0) {
                        found[next] = rooms;
                        queue.enqueue(next);
                    }
                }
            }
        }
        return found;
    }

    /** Counts, for each cell, the directions of this axis that have a wall. */
    private void sweep(byte[] sides, int length, int countA, int countB, int step, int stepA, int stepB) {
        for (int a = 0; a < countA; a++) {
            for (int b = 0; b < countB; b++) {
                int line = a * stepA + b * stepB;
                boolean seen = false;
                for (int i = 0; i < length; i++) {
                    int at = line + i * step;
                    sides[at] += seen ? 1 : 0;
                    seen |= solid[at];
                }
                seen = false;
                for (int i = length - 1; i >= 0; i--) {
                    int at = line + i * step;
                    sides[at] += seen ? 1 : 0;
                    seen |= solid[at];
                }
            }
        }
    }

    private int local(int x, int y, int z) {
        return x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ ? -1 : index(x, y, z);
    }

    int roomOf(int at) {
        return at < 0 ? 0 : room[at];
    }

    private static double row(double[] pose, int row, double x, double y, double z) {
        return pose[row] * x + pose[row + 1] * y + pose[row + 2] * z + pose[row + 3];
    }

    /** Returns the index of the block at the center of a world cell, or -1. */
    public int at(int x, int y, int z) {
        return pose == null ? -1 : at(back, x, y, z);
    }

    private int at(double[] back, int x, int y, int z) {
        double px = x + 0.5;
        double py = y + 0.5;
        double pz = z + 0.5;
        return local(
                (int) Math.floor(row(back, 0, px, py, pz) + TIE),
                (int) Math.floor(row(back, 4, px, py, pz) + TIE),
                (int) Math.floor(row(back, 8, px, py, pz) + TIE));
    }

    public boolean isPlaced() {
        return pose != null;
    }

    /** Returns the pose relative to the corner of another box of the same body. */
    static double[] shifted(double[] pose, int dx, int dy, int dz) {
        double[] moved = pose.clone();
        for (int row = 0; row < 12; row += 4) {
            moved[row + 3] = row(pose, row, dx, dy, dz);
        }
        return moved;
    }

    /**
     * Returns the largest movement of a corner between two poses. With {@code turnOnly} the translation is ignored.
     */
    private double farthest(double[] a, double[] b, boolean turnOnly) {
        double most = 0.0;
        for (int corner = 0; corner < 8; corner++) {
            double x = (corner & 1) == 0 ? 0 : sizeX;
            double y = (corner & 2) == 0 ? 0 : sizeY;
            double z = (corner & 4) == 0 ? 0 : sizeZ;
            if (turnOnly) {
                x -= sizeX / 2.0;
                y -= sizeY / 2.0;
                z -= sizeZ / 2.0;
            }
            double sum = 0.0;
            for (int row = 0; row < 12; row += 4) {
                double moved = row(a, row, x, y, z) - row(b, row, x, y, z) - (turnOnly ? a[row + 3] - b[row + 3] : 0.0);
                sum += moved * moved;
            }
            most = Math.max(most, sum);
        }
        return Math.sqrt(most);
    }

    boolean isStill(double[] next) {
        return pose != null && farthest(pose, next, false) < STILL;
    }

    double turned(double[] from, double[] to) {
        return farthest(from, to, true);
    }

    void middle(double[] pose, int[] cell) {
        double x = sizeX / 2 + 0.5;
        double y = sizeY / 2 + 0.5;
        double z = sizeZ / 2 + 0.5;
        for (int i = 0; i < 3; i++) {
            cell[i] = (int) Math.floor(row(pose, i * 4, x, y, z));
        }
    }

    /** Stores how far the body moved at this cell since the last pose. */
    void motion(int x, int y, int z, double[] motion) {
        double px = x + 0.5;
        double py = y + 0.5;
        double pz = z + 0.5;
        double lx = row(back, 0, px, py, pz);
        double ly = row(back, 4, px, py, pz);
        double lz = row(back, 8, px, py, pz);
        motion[0] = px - row(oldPose, 0, lx, ly, lz);
        motion[1] = py - row(oldPose, 4, lx, ly, lz);
        motion[2] = pz - row(oldPose, 8, lx, ly, lz);
    }

    int roomIn(int x, int y, int z) {
        return roomOf(at(back, x, y, z));
    }

    int roomBefore(int x, int y, int z) {
        return roomOf(at(oldBack, x, y, z));
    }

    private static double[] inverse(double[] m) {
        double[] back = new double[12];
        double det = m[0] * (m[5] * m[10] - m[6] * m[9])
                - m[1] * (m[4] * m[10] - m[6] * m[8])
                + m[2] * (m[4] * m[9] - m[5] * m[8]);
        back[0] = (m[5] * m[10] - m[6] * m[9]) / det;
        back[1] = (m[2] * m[9] - m[1] * m[10]) / det;
        back[2] = (m[1] * m[6] - m[2] * m[5]) / det;
        back[4] = (m[6] * m[8] - m[4] * m[10]) / det;
        back[5] = (m[0] * m[10] - m[2] * m[8]) / det;
        back[6] = (m[2] * m[4] - m[0] * m[6]) / det;
        back[8] = (m[4] * m[9] - m[5] * m[8]) / det;
        back[9] = (m[1] * m[8] - m[0] * m[9]) / det;
        back[10] = (m[0] * m[5] - m[1] * m[4]) / det;
        for (int row = 0; row < 12; row += 4) {
            back[row + 3] = -(back[row] * m[3] + back[row + 1] * m[7] + back[row + 2] * m[11]);
        }
        return back;
    }

    /**
     * Updates the covered cells and keeps the previous ones in the {@code old} fields. Returns false if they didn't
     * change.
     */
    boolean place(double[] next) {
        LongArrayList walls = oldWalls;
        LongArrayList inside = oldInside;
        IntArrayList insideAt = oldInsideAt;
        oldWalls = this.walls;
        oldInside = this.inside;
        oldInsideAt = this.insideAt;
        this.walls = walls;
        this.inside = inside;
        this.insideAt = insideAt;
        walls.clear();
        inside.clear();
        insideAt.clear();

        oldPose = pose;
        oldBack = back;
        pose = next;
        back = inverse(next);
        double[] low = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        double[] high = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int corner = 0; corner < 8; corner++) {
            for (int i = 0; i < 3; i++) {
                double at = row(
                        next,
                        i * 4,
                        (corner & 1) == 0 ? 0 : sizeX,
                        (corner & 2) == 0 ? 0 : sizeY,
                        (corner & 4) == 0 ? 0 : sizeZ);
                low[i] = Math.min(low[i], at);
                high[i] = Math.max(high[i], at);
            }
        }
        minX = (int) Math.floor(low[0]);
        minY = (int) Math.floor(low[1]);
        minZ = (int) Math.floor(low[2]);
        maxX = (int) Math.floor(high[0]);
        maxY = (int) Math.floor(high[1]);
        maxZ = (int) Math.floor(high[2]);
        int width = maxX - minX + 1;
        int area = width * (maxZ - minZ + 1);
        top = top.length < area ? new int[area] : top;
        Arrays.fill(top, 0, area, Integer.MIN_VALUE);
        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                double lx = row(back, 0, minX + 0.5, y + 0.5, z + 0.5) + TIE;
                double ly = row(back, 4, minX + 0.5, y + 0.5, z + 0.5) + TIE;
                double lz = row(back, 8, minX + 0.5, y + 0.5, z + 0.5) + TIE;
                for (int x = minX; x <= maxX; x++, lx += back[0], ly += back[4], lz += back[8]) {
                    if (lx < 0 || ly < 0 || lz < 0 || lx >= sizeX || ly >= sizeY || lz >= sizeZ) {
                        continue;
                    }
                    int at = index((int) lx, (int) ly, (int) lz);
                    if (solid[at]) {
                        walls.add(CellPos.pack(x, y, z));
                        top[(z - minZ) * width + x - minX] = y;
                    } else if (room[at] > 0) {
                        inside.add(CellPos.pack(x, y, z));
                        insideAt.add(at);
                    }
                }
            }
        }
        return !walls.equals(oldWalls) || !inside.equals(oldInside);
    }

    /** Returns whether a wall covers a higher cell of the same column. */
    boolean covers(int x, int y, int z) {
        return x >= minX
                && x <= maxX
                && z >= minZ
                && z <= maxZ
                && y < maxY
                && top[(z - minZ) * (maxX - minX + 1) + x - minX] > y;
    }
}
