package com.volatilelib.mod.api;

import javax.annotation.Nullable;

/** Searches for the nearest cell, on the server and on the client. */
final class CellSearch {
    interface Sections {
        /** Returns whether a section has gas, by section coordinates. */
        boolean hasGas(int sx, int sy, int sz);
    }

    interface Visitor<T> {
        /** Returns the result of the search, or null to continue. */
        T visit(int x, int y, int z, int distance);
    }

    private CellSearch() {}

    /** Visits the cells in cubic shells around the center, so the first match is the nearest. */
    @Nullable
    static <T> T nearest(int cx, int cy, int cz, int radius, Sections sections, Visitor<T> visitor) {
        if (!anySection(cx, cy, cz, radius, sections)) {
            return null;
        }
        for (int distance = 0; distance <= radius; distance++) {
            for (int dx = -distance; dx <= distance; dx++) {
                for (int dy = -distance; dy <= distance; dy++) {
                    // Only the two z ends are part of this shell
                    boolean face = Math.abs(dx) == distance || Math.abs(dy) == distance;
                    int step = face ? 1 : 2 * distance;
                    for (int dz = -distance; dz <= distance; dz += step) {
                        T found = visitor.visit(cx + dx, cy + dy, cz + dz, distance);
                        if (found != null) {
                            return found;
                        }
                    }
                }
            }
        }
        return null;
    }

    /** Lets the search skip empty areas without checking each cell. */
    private static boolean anySection(int cx, int cy, int cz, int radius, Sections sections) {
        for (int sx = cx - radius >> 4; sx <= cx + radius >> 4; sx++) {
            for (int sy = cy - radius >> 4; sy <= cy + radius >> 4; sy++) {
                for (int sz = cz - radius >> 4; sz <= cz + radius >> 4; sz++) {
                    if (sections.hasGas(sx, sy, sz)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
