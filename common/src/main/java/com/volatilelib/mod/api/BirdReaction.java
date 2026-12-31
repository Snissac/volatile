package com.volatilelib.mod.api;

import java.util.Locale;

/**
 * How a caged parrot reacts to a gas.
 *
 * <pre>{@code
 * BirdReaction.lethal(10).senseRadius(8).panicAt(0.25f)
 * }</pre>
 *
 * <p>Set it with {@link GasType.Builder#bird} or by overriding {@link GasBehavior#birdReaction}.
 */
public final class BirdReaction {
    /** The kinds of reaction. */
    public enum Kind {
        /** The parrot ignores the gas. */
        IGNORE,

        /** The parrot gets restless near the gas and inside it. */
        RESTLESS,

        /** The parrot gets restless near the gas and agitated inside it, but never dies. */
        AGITATED,

        /** The parrot gets agitated inside the gas and then dies. */
        LETHAL
    }

    /** Default sense radius, in blocks. */
    public static final int DEFAULT_RADIUS = 4;

    /** Largest sense radius, in blocks. The scan covers a cube, so large values are expensive. */
    public static final int MAX_RADIUS = 8;

    /** Default share of the time to death after which the parrot panics. */
    public static final float DEFAULT_PANIC = 0.5f;

    private static final BirdReaction IGNORE = new BirdReaction(Kind.IGNORE, 0, 0, DEFAULT_PANIC);
    private static final BirdReaction RESTLESS = new BirdReaction(Kind.RESTLESS, 0, DEFAULT_RADIUS, DEFAULT_PANIC);
    private static final BirdReaction AGITATED = new BirdReaction(Kind.AGITATED, 0, DEFAULT_RADIUS, DEFAULT_PANIC);

    /** Shared instances for {@link GasBehavior#birdReaction}. */
    static final BirdReaction DEFAULT_LETHAL_GAS = lethal(5);

    static final BirdReaction DEFAULT_DANGEROUS_GAS = lethal(30);

    private final Kind kind;
    private final int seconds;
    private final int senseRadius;
    private final float panicAt;

    private BirdReaction(Kind kind, int seconds, int senseRadius, float panicAt) {
        this.kind = kind;
        this.seconds = seconds;
        this.senseRadius = senseRadius;
        this.panicAt = panicAt;
    }

    /** Creates a {@link Kind#IGNORE} reaction. */
    public static BirdReaction ignore() {
        return IGNORE;
    }

    /** Creates a {@link Kind#RESTLESS} reaction. */
    public static BirdReaction restless() {
        return RESTLESS;
    }

    /** Creates an {@link Kind#AGITATED} reaction. */
    public static BirdReaction agitated() {
        return AGITATED;
    }

    /** Creates a {@link Kind#LETHAL} reaction. The parrot dies after breathing the gas for this many seconds. */
    public static BirdReaction lethal(int seconds) {
        if (seconds < 1) {
            throw new IllegalArgumentException("BirdReaction.lethal: seconds must be at least 1, got " + seconds);
        }
        return new BirdReaction(Kind.LETHAL, seconds, DEFAULT_RADIUS, DEFAULT_PANIC);
    }

    /**
     * Sets how far the parrot senses the gas, up to {@link #MAX_RADIUS}. Walls don't block it. With 0 it only reacts
     * inside the gas.
     */
    public BirdReaction senseRadius(int blocks) {
        if (blocks < 0 || blocks > MAX_RADIUS) {
            throw new IllegalArgumentException(
                    "BirdReaction.senseRadius: must be between 0 and " + MAX_RADIUS + ", got " + blocks);
        }
        return kind == Kind.IGNORE ? this : new BirdReaction(kind, seconds, blocks, panicAt);
    }

    /** Sets the share of the time to death after which the parrot panics. Only for {@link Kind#LETHAL}. */
    public BirdReaction panicAt(float fraction) {
        if (kind != Kind.LETHAL) {
            throw new IllegalStateException("BirdReaction.panicAt only applies to lethal(seconds)");
        }
        if (!(fraction > 0f && fraction <= 1f)) {
            throw new IllegalArgumentException("BirdReaction.panicAt: must be above 0 and at most 1, got " + fraction);
        }
        return new BirdReaction(kind, seconds, senseRadius, fraction);
    }

    /** Returns the kind of reaction. */
    public Kind kind() {
        return kind;
    }

    /** Returns the seconds until the parrot dies, or 0 if the reaction is not lethal. */
    public int seconds() {
        return seconds;
    }

    /** Returns how far the parrot senses the gas, in blocks. */
    public int senseRadius() {
        return senseRadius;
    }

    /** Returns the share of the time to death after which the parrot panics. */
    public float panicAt() {
        return panicAt;
    }

    @Override
    public String toString() {
        return switch (kind) {
            case IGNORE -> "BirdReaction[ignore]";
            case RESTLESS, AGITATED -> "BirdReaction[" + kind.name().toLowerCase(Locale.ROOT) + ", radius "
                    + senseRadius + "]";
            case LETHAL -> "BirdReaction[lethal " + seconds + " s, radius " + senseRadius + ", panic at " + panicAt
                    + "]";
        };
    }
}
