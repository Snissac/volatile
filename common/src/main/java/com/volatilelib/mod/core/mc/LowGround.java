package com.volatilelib.mod.core.mc;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntBinaryOperator;
import net.minecraft.world.level.ChunkPos;

/**
 * Finds the lowest ground around a position, for {@link com.volatilelib.mod.api.GasWhen#valley GasWhen.valley}. Cached
 * in squares of 4x4 blocks.
 */
final class LowGround {
    /** Returned by {@code ground} for unloaded chunks. */
    static final int UNKNOWN = Integer.MAX_VALUE;

    private static final int CELL_SHIFT = 2;
    private static final int KEEP_TICKS = 200;
    private static final int RINGS = 3;
    private static final int[] DX = {2, 1, 0, -1, -2, -1, 0, 1};
    private static final int[] DZ = {0, 1, 2, 1, 0, -1, -2, -1};

    /** Ignores the lowest points, so that wells and ravines don't count as valleys. */
    private static final int SKIP_LOWEST = 2;

    private final IntBinaryOperator ground;
    private final Map<Integer, Long2IntOpenHashMap> byRadius = new HashMap<>();
    private long madeAt = Long.MIN_VALUE;

    LowGround(IntBinaryOperator ground) {
        this.ground = ground;
    }

    /** Returns the height above the lowest ground, or 0 if it is unknown. */
    int rise(int x, int y, int z, int radius, long gameTime) {
        if (gameTime < madeAt || gameTime - madeAt >= KEEP_TICKS || madeAt == Long.MIN_VALUE) {
            byRadius.clear();
            madeAt = gameTime;
        }
        int cellX = x >> CELL_SHIFT;
        int cellZ = z >> CELL_SHIFT;
        int low = byRadius.computeIfAbsent(radius, r -> new Long2IntOpenHashMap())
                .computeIfAbsent(
                        ChunkPos.asLong(cellX, cellZ),
                        key -> lowest((cellX << CELL_SHIFT) + 2, (cellZ << CELL_SHIFT) + 2, radius));
        return low == UNKNOWN ? 0 : Math.max(0, y - low);
    }

    private int lowest(int x, int z, int radius) {
        int[] low = new int[SKIP_LOWEST + 1];
        Arrays.fill(low, UNKNOWN);
        for (int ring = 1; ring <= RINGS; ring++) {
            for (int side = 0; side < DX.length; side++) {
                // Shorter diagonals, so that the points form a circle
                float step = radius * ring / (float) RINGS * (DX[side] != 0 && DZ[side] != 0 ? 0.7071f : 0.5f);
                int found = ground.applyAsInt(x + Math.round(DX[side] * step), z + Math.round(DZ[side] * step));
                for (int i = 0; i < low.length; i++) {
                    if (found < low[i]) {
                        int pushed = low[i];
                        low[i] = found;
                        found = pushed;
                    }
                }
            }
        }
        return low[SKIP_LOWEST];
    }
}
