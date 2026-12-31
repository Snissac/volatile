package com.volatilelib.mod.api;

import com.volatilelib.mod.gas.IdList;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Properties of a gas.
 *
 * <p>{@link GasType} covers most cases. Implement this interface only if a value has to change during the game.
 */
public interface GasBehavior {
    /** Returns the weight relative to air, which is 1. Heavier gas sinks and lighter gas rises. */
    float density();

    /** Returns whether entities can breathe in this gas. */
    boolean breathable();

    /** Returns the strength of the poison, from 0 to 1. */
    float toxicity();

    /** Returns whether the gas can burn. */
    boolean flammable();

    /** Returns the strength of the explosion, from 0 to 1. With 0 the gas burns without exploding. */
    float explosive();

    /**
     * Returns whether the gas is dangerous to breathe or to stand near. Used by gas alarms and by the default reaction
     * of parrots.
     */
    default boolean dangerous() {
        return !breathable()
                || toxicity() > 0f
                || lethality() > 0f
                || flammable()
                || explosive() > 0f
                || effects().stream().anyMatch(effect -> effect.damage() > 0f || effect.fireSeconds() > 0);
    }

    /**
     * Returns the entities affected by the gas. An empty list means every living entity, except those in the
     * {@code volatile_lib:immune_to_gas} tag.
     */
    default IdList entities() {
        return IdList.ANY;
    }

    /** Returns the color, opacity and fog of the gas, or null if it is invisible. */
    @Nullable
    default GasLook look() {
        return GasLook.DEFAULT;
    }

    /** Returns the name to use if the block has no translation, or null for none. */
    @Nullable
    default String displayName() {
        return null;
    }

    /** Returns whether {@link #displayName} overrides the translation of the block. True for names set by modpacks. */
    default boolean nameWins() {
        return false;
    }

    /** Returns whether mask filters stop this gas. It is up to each {@link GasProtection} to check this. */
    default boolean filterable() {
        return false;
    }

    /** Returns the share of the volume lost per cycle under open sky. Cohesion reduces it. */
    default float openSkyDispersal() {
        return 0f;
    }

    /** Returns the share of the volume lost per cycle when the cell touches clean air. */
    default float airFade() {
        return 0f;
    }

    /** Returns how the gas evaporates, or null if it doesn't. */
    @Nullable
    default GasEvaporation evaporation() {
        return null;
    }

    /**
     * Returns the share of a full cell at which the gas puts out fire, torches, campfires and candles, or 0 for never.
     * By default, half a cell for gases that are neither breathable nor flammable.
     */
    default float smotherRatio() {
        return !breathable() && !flammable() ? 0.5f : 0f;
    }

    /** Returns the potions, damage and fire applied to entities that breathe the gas. */
    default List<GasEffect> effects() {
        return List.of();
    }

    /** Returns the world generation settings of the gas. */
    default GasPockets pockets() {
        return GasPockets.NONE;
    }

    /**
     * Returns how a caged parrot reacts to the gas. By default it dies in 5 seconds in lethal gas, in 30 seconds in
     * other dangerous gases, and ignores the rest.
     */
    default BirdReaction birdReaction() {
        if (lethality() > 0f) {
            return BirdReaction.DEFAULT_LETHAL_GAS;
        }
        return dangerous() ? BirdReaction.DEFAULT_DANGEROUS_GAS : BirdReaction.ignore();
    }

    /**
     * Returns the id of the fluid of this gas, or null for none. If it is the id of the gas itself, the fluid is
     * created by the library.
     */
    @Nullable
    default String fluid() {
        return null;
    }

    /** Returns the damage per second, in half hearts. */
    default float lethality() {
        return 0f;
    }

    /**
     * Returns how much the gas stays together, from 0 to 1.
     *
     * <p>Cohesive gas stops spreading before it gets too thin, so small clouds last longer.
     */
    default float cohesion() {
        return 0f;
    }
}
