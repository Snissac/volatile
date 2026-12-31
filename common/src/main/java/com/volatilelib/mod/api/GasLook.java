package com.volatilelib.mod.api;

/**
 * Color, opacity and fog of a gas.
 *
 * <p>A low {@code fullAt} suits thin gases such as mist. Use {@code thickness} for smoke that blocks the view, since a
 * normal block of gas hides at most a third of what is behind it.
 *
 * @param red red of the volume, from 0 to 1
 * @param green green of the volume, from 0 to 1
 * @param blue blue of the volume, from 0 to 1
 * @param opacity opacity of a full block, from 0 to 1
 * @param fogRed red of the fog, from 0 to 1
 * @param fogGreen green of the fog, from 0 to 1
 * @param fogBlue blue of the fog, from 0 to 1
 * @param fullAt the share of the block at which the gas looks full
 * @param thickness how many times denser the gas looks, from 1 to {@link #MAX_THICKNESS}
 */
public record GasLook(
        float red,
        float green,
        float blue,
        float opacity,
        float fogRed,
        float fogGreen,
        float fogBlue,
        float fullAt,
        float thickness) {
    /** Largest value of {@code thickness}. */
    public static final float MAX_THICKNESS = 4f;

    /** The look of gases that don't set one. */
    public static final GasLook DEFAULT = of(0.47f, 0.67f, 0.78f, 0.5f);

    /** Clamps the thickness. */
    public GasLook {
        thickness = Math.max(1f, Math.min(MAX_THICKNESS, thickness));
    }

    /** Creates a look with a thickness of 1. */
    public GasLook(
            float red,
            float green,
            float blue,
            float opacity,
            float fogRed,
            float fogGreen,
            float fogBlue,
            float fullAt) {
        this(red, green, blue, opacity, fogRed, fogGreen, fogBlue, fullAt, 1f);
    }

    /** Creates a look whose fog has the same color as the gas. */
    public static GasLook of(float red, float green, float blue, float opacity) {
        return new GasLook(red, green, blue, opacity, red, green, blue, 1f);
    }

    /** Sets the color of the fog, from 0 to 1. */
    public GasLook fog(float red, float green, float blue) {
        return new GasLook(this.red, this.green, this.blue, opacity, red, green, blue, fullAt, thickness);
    }

    /** Sets the share of the block at which the gas looks full. */
    public GasLook fullAt(float fraction) {
        return new GasLook(red, green, blue, opacity, fogRed, fogGreen, fogBlue, fraction, thickness);
    }

    /** Sets how many times denser the gas looks, from 1 to {@link #MAX_THICKNESS}. */
    public GasLook thickness(float times) {
        return new GasLook(red, green, blue, opacity, fogRed, fogGreen, fogBlue, fullAt, times);
    }
}
