package com.volatilelib.mod.core.sim;

/** Everything the simulation needs from the world. Tests implement it without the game. */
public interface GasWorld {
    int AIR = 0;

    /** A thin block, such as a sign. Gas skips its cell. */
    int THIN = 1;

    /** A solid block, a liquid or an unloaded chunk. */
    int BLOCKED = 2;

    /** A hollow block. The other bits are its open sides, in the order of {@link CellPos}. */
    int DUCT = 4;

    static int duct(int sides) {
        return DUCT | sides << 3;
    }

    static boolean isDuct(int kind) {
        return (kind & DUCT) != 0;
    }

    static boolean holdsGas(int kind) {
        return kind == AIR || isDuct(kind);
    }

    /** Returns whether gas can go through this side. */
    static boolean opens(int kind, int dir) {
        return kind == AIR || isDuct(kind) && (kind >> 3 + dir & 1) != 0;
    }

    int kind(int x, int y, int z);

    boolean ignitionNear(int x, int y, int z, int range);

    /** Returns whether no block above stops gas. */
    boolean openToSky(int x, int y, int z);

    /** Returns whether gas is close enough to the top of the world to be removed. */
    default boolean nearWorldTop(int y) {
        return false;
    }

    int LEAK_BREEZE = 0;
    int LEAK_WIND = 1;

    /** Gas in a narrow passage. */
    int LEAK_HISS = 2;

    int LEAK_DECOMPRESSION = 3;

    int LOST_TO_SKY = 0;
    int LOST_TO_AIR = 1;
    int LOST_TO_FIRE = 2;
    int LOST_TO_WARMTH = 3;

    /** Air temperature, and how far it is below the mean of the day. Used for evaporation. */
    default float airCelsius(int x, int y, int z) {
        return 20f;
    }

    default float airCooledBy(int x, int y, int z) {
        return 0f;
    }

    /** Wind in blocks per second. Doesn't check for shelter, see {@link #openToSky}. */
    default float windX(int x, int y, int z) {
        return 0f;
    }

    default float windZ(int x, int y, int z) {
        return 0f;
    }

    default boolean simulates(int cx, int cz) {
        return true;
    }

    default void dissipated(int x, int y, int z, int gasId, int volume, int cause) {}

    /** Called when gas escapes under pressure. {@code strength} goes from 0 to 1. */
    void gasLeak(int x, int y, int z, int kind, float strength);

    default void smother(int x, int y, int z) {}

    /** Called when gas under pressure moves in a direction. {@code strength} goes from 0 to 1. */
    default void gasJet(int x, int y, int z, int dx, int dy, int dz, float strength) {}

    void explode(int x, int y, int z, float power);

    void placeFire(int x, int y, int z);

    void removeFire(int x, int y, int z);

    void smoke(int x, int y, int z);

    void gasParticles(int x, int y, int z, int count);
}
