package com.volatilelib.mod.core.worldgen;

/**
 * Deterministic random numbers for world generation. The bits are mixed with the SplitMix64 finalizer, because
 * {@code RandomSource} returns similar values for similar seeds.
 */
public final class WorldgenHash {
    public static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    /** Returns a float in [0, 1). */
    public static float unitFloat(long seed, long key) {
        return (mix64(seed ^ mix64(key)) >>> 40) / (float) (1 << 24);
    }

    private WorldgenHash() {}
}
