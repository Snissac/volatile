package com.volatilelib.mod.core.client;

import java.util.Arrays;
import java.util.BitSet;

/**
 * Fades blocks in and out when gas moves, over {@code RISE_TICKS} and {@code FALL_TICKS}. Without this, rising smoke
 * flickers, because the simulation moves it one block at a time.
 *
 * <p>Values are RGBA with premultiplied alpha, and 0 is no gas. Only the rendering is affected.
 */
final class GasTrail {
    static final int CELLS = 4096;
    static final int RISE_TICKS = 5;
    static final int FALL_TICKS = 20;

    final int[] shown = new int[CELLS];

    /** Null if nothing is changing. */
    private BitSet moving;

    private int[] from;
    private int[] target;
    private long[] start;
    private long lastStep = Long.MIN_VALUE;

    void snap(int[] next) {
        System.arraycopy(next, 0, shown, 0, CELLS);
        stop();
    }

    void snap(int[] next, BitSet cells) {
        for (int i = cells.nextSetBit(0); i >= 0; i = cells.nextSetBit(i + 1)) {
            shown[i] = next[i];
            if (moving != null) {
                moving.clear(i);
            }
        }
    }

    /** Sets the target values. Only blocks that gained or lost gas are animated. */
    void aim(int[] next, long time) {
        for (int i = 0; i < CELLS; i++) {
            if (moving != null && moving.get(i)) {
                if ((target[i] == 0) == (next[i] == 0)) {
                    target[i] = next[i];
                    continue;
                }
            } else if ((shown[i] == 0) == (next[i] == 0)) {
                shown[i] = next[i];
                continue;
            }
            if (moving == null) {
                moving = new BitSet(CELLS);
                from = new int[CELLS];
                target = new int[CELLS];
                start = new long[CELLS];
            }
            moving.set(i);
            from[i] = shown[i];
            target[i] = next[i];
            start[i] = time;
        }
        lastStep = Long.MIN_VALUE;
    }

    boolean needsStep(long time) {
        return moving != null && lastStep != time;
    }

    /** Advances the transition. Based on time, since sections may skip ticks. */
    void step(long time) {
        lastStep = time;
        if (moving == null) {
            return;
        }
        for (int i = moving.nextSetBit(0); i >= 0; i = moving.nextSetBit(i + 1)) {
            float done = (Math.max(0L, time - start[i]) + 1) / (float) (target[i] == 0 ? FALL_TICKS : RISE_TICKS);
            if (done >= 1f) {
                shown[i] = target[i];
                moving.clear(i);
            } else {
                shown[i] = mix(from[i], target[i], done);
            }
        }
        if (moving.isEmpty()) {
            stop();
        }
    }

    boolean isEmpty() {
        return moving == null && Arrays.stream(shown).allMatch(texel -> texel == 0);
    }

    private void stop() {
        moving = null;
        from = null;
        target = null;
        start = null;
    }

    private static int mix(int from, int to, float done) {
        int mixed = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = from >>> shift & 255;
            int b = to >>> shift & 255;
            mixed |= Math.round(a + (b - a) * done) << shift;
        }
        return mixed;
    }
}
