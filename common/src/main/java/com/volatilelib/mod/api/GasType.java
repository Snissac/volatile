package com.volatilelib.mod.api;

import com.volatilelib.mod.gas.IdList;
import javax.annotation.Nullable;
import org.jetbrains.annotations.ApiStatus;

/**
 * A gas with fixed properties. Create it with {@link #builder} and register it with
 * {@link VolatileApi#register(GasType)}.
 *
 * <p>Properties that are not set use the defaults of {@link GasBehavior}.
 */
public final class GasType implements GasBehavior {
    private final String id;

    /** Config files and datapacks replace the values and keep the instance, because gases are compared by identity. */
    private volatile Builder values;

    /** Values at launch. Datapack edits start from these. */
    private Builder launch;

    private GasType(Builder values) {
        id = values.id;
        this.values = values.copy();
    }

    /** Returns a builder with the values of this gas. */
    public Builder toBuilder() {
        return values.copy();
    }

    void edit(Builder edited) {
        values = edited.copy();
    }

    /** Stores the current values as the launch values. Called when the registry closes. */
    @ApiStatus.Internal
    public void rememberLaunch() {
        launch = values;
    }

    /** Returns the values without datapack edits. */
    Builder launchValues() {
        return (launch == null ? values : launch).copy();
    }

    /** Creates a builder for a gas with this id, such as {@code mymod:smoke}. */
    public static Builder builder(String id) {
        return new Builder(id);
    }

    /** Returns the id of the gas. */
    public String id() {
        return id;
    }

    /** Returns whether it was built with {@code .canister()}. */
    public boolean hasCanister() {
        return values.canister;
    }

    @Override
    public String displayName() {
        return values.name;
    }

    @Override
    public boolean nameWins() {
        return values.nameWins;
    }

    @Override
    public GasLook look() {
        return values.look;
    }

    @Override
    public float density() {
        return values.density;
    }

    @Override
    public boolean breathable() {
        return values.breathable;
    }

    @Override
    public float toxicity() {
        return values.toxicity;
    }

    @Override
    public boolean flammable() {
        return values.flammable;
    }

    @Override
    public float explosive() {
        return values.explosive;
    }

    @Override
    public float lethality() {
        return values.lethality;
    }

    @Override
    public float cohesion() {
        return values.cohesion;
    }

    @Override
    public boolean filterable() {
        return values.filterable;
    }

    @Override
    public float openSkyDispersal() {
        return values.openSkyDispersal;
    }

    @Override
    public float airFade() {
        return values.airFade;
    }

    @Override
    public GasEvaporation evaporation() {
        return values.evaporation;
    }

    @Override
    public float smotherRatio() {
        return values.smotherRatio < 0f ? GasBehavior.super.smotherRatio() : values.smotherRatio;
    }

    @Override
    public IdList entities() {
        return values.entities;
    }

    @Override
    public boolean dangerous() {
        return values.dangerous == null ? GasBehavior.super.dangerous() : values.dangerous;
    }

    @Override
    public java.util.List<GasEffect> effects() {
        return values.effects;
    }

    @Override
    public GasPockets pockets() {
        return values.pockets;
    }

    @Override
    public String fluid() {
        return values.fluid;
    }

    @Override
    public BirdReaction birdReaction() {
        return values.birdReaction == null ? GasBehavior.super.birdReaction() : values.birdReaction;
    }

    /**
     * Returns a hash of all values that is the same on every computer. Used to compare the gases of the client and the
     * server.
     */
    public int fingerprint() {
        StringBuilder s = new StringBuilder();
        GasLook look = look();
        s.append(displayName()).append('|').append(nameWins()).append('|');
        if (look != null) {
            number(
                    s,
                    look.red(),
                    look.green(),
                    look.blue(),
                    look.opacity(),
                    look.fogRed(),
                    look.fogGreen(),
                    look.fogBlue(),
                    look.fullAt());
            // Keeps the hash of gases without thickness equal to 1.0.0
            if (look.thickness() != 1f) {
                number(s, look.thickness());
            }
        }
        s.append('|');
        number(
                s,
                density(),
                toxicity(),
                explosive(),
                lethality(),
                cohesion(),
                openSkyDispersal(),
                airFade(),
                smotherRatio());
        s.append(evaporation()).append('|');
        s.append(breathable()).append(flammable()).append(filterable()).append(pockets());
        s.append('|').append(entities()).append(dangerous()).append(effects());
        BirdReaction bird = birdReaction();
        s.append('|')
                .append(fluid())
                .append('|')
                .append(bird.kind())
                .append(bird.seconds())
                .append(',')
                .append(bird.senseRadius())
                .append(',');
        number(s, bird.panicAt());
        return s.toString().hashCode();
    }

    private static void number(StringBuilder s, float... values) {
        for (float value : values) {
            s.append(Integer.toHexString(Float.floatToIntBits(value))).append(',');
        }
    }

    @Override
    public String toString() {
        return "GasType[" + id + "]";
    }

    /** Builder of {@link GasType}. All properties are optional. */
    public static final class Builder {
        private final String id;
        private GasLook look = GasLook.DEFAULT;
        private float density = 1f;
        private boolean breathable = true;
        private float toxicity;
        private boolean flammable;
        private float explosive;
        private float lethality;
        private float cohesion;
        private boolean filterable;
        private float openSkyDispersal;
        private float airFade;

        /** Null if the gas doesn't evaporate. */
        private GasEvaporation evaporation;

        /** Negative for the default of {@link GasBehavior#smotherRatio}. */
        private float smotherRatio = -1f;

        /** Never modified in place, since copies of the builder share it. */
        private java.util.List<GasEffect> effects = java.util.List.of();

        private IdList entities = IdList.ANY;

        /** Null for the default of {@link GasBehavior#dangerous}. */
        private Boolean dangerous;

        private GasPockets pockets = GasPockets.NONE;

        /** Null for the default of {@link GasBehavior#birdReaction}. */
        private BirdReaction birdReaction;

        private String name;
        private boolean nameWins;
        private boolean canister;
        private String fluid;

        private Builder(String id) {
            this.id = id;
        }

        private Builder copy() {
            Builder b = new Builder(id);
            b.look = look;
            b.density = density;
            b.breathable = breathable;
            b.toxicity = toxicity;
            b.flammable = flammable;
            b.explosive = explosive;
            b.lethality = lethality;
            b.cohesion = cohesion;
            b.filterable = filterable;
            b.openSkyDispersal = openSkyDispersal;
            b.airFade = airFade;
            b.evaporation = evaporation;
            b.smotherRatio = smotherRatio;
            b.effects = effects;
            b.entities = entities;
            b.dangerous = dangerous;
            b.pockets = pockets;
            b.birdReaction = birdReaction;
            b.name = name;
            b.nameWins = nameWins;
            b.canister = canister;
            b.fluid = fluid;
            return b;
        }

        GasLook look() {
            return look;
        }

        Builder breathable(boolean breathable) {
            this.breathable = breathable;
            return this;
        }

        Builder flammable(boolean flammable) {
            this.flammable = flammable;
            return this;
        }

        Builder filterable(boolean filterable) {
            this.filterable = filterable;
            return this;
        }

        Builder canister(boolean canister) {
            this.canister = canister;
            return this;
        }

        Builder effects(java.util.List<GasEffect> effects) {
            this.effects = java.util.List.copyOf(effects);
            return this;
        }

        Builder entities(IdList entities) {
            this.entities = entities;
            return this;
        }

        Builder fixedName(String name) {
            this.name = name;
            this.nameWins = true;
            return this;
        }

        /** Sets the name. The translation of {@code block.<mod>.<gas>} has priority over it, if there is one. */
        public Builder name(String name) {
            this.name = name;
            return this;
        }

        /** Adds a canister item with the id {@code <gas>_canister}. */
        public Builder canister() {
            this.canister = true;
            return this;
        }

        /** Adds a fluid with the same id, for the pipes and tanks of other mods. See {@link GasFluids}. */
        public Builder fluid() {
            this.fluid = id;
            return this;
        }

        /** Uses the fluid of another mod, such as {@code othermod:hydrogen}. Ignored if that mod is not installed. */
        public Builder fluid(@Nullable String fluid) {
            this.fluid = fluid;
            return this;
        }

        /** Sets the color, opacity and fog. */
        public Builder look(GasLook look) {
            this.look = look;
            return this;
        }

        /** Makes the gas invisible. */
        public Builder invisible() {
            this.look = null;
            return this;
        }

        /** Sets the weight relative to air, which is 1. Heavier gas sinks and lighter gas rises. */
        public Builder density(float density) {
            this.density = density;
            return this;
        }

        /** Makes entities suffocate in the gas. */
        public Builder unbreathable() {
            this.breathable = false;
            return this;
        }

        /** Sets the strength of the poison, from 0 to 1. */
        public Builder toxicity(float toxicity) {
            this.toxicity = toxicity;
            return this;
        }

        /** Makes the gas flammable. */
        public Builder flammable() {
            this.flammable = true;
            return this;
        }

        /** Sets the strength of the explosion, from 0 to 1. Also makes the gas flammable. */
        public Builder explosive(float explosive) {
            this.explosive = explosive;
            return this;
        }

        /** Sets the damage per second, in half hearts. */
        public Builder lethality(float lethality) {
            this.lethality = lethality;
            return this;
        }

        /** Sets how much the gas stays together, from 0 to 1. */
        public Builder cohesion(float cohesion) {
            this.cohesion = cohesion;
            return this;
        }

        /** Allows mask filters to stop this gas. */
        public Builder filterable() {
            this.filterable = true;
            return this;
        }

        /** Sets the share of the volume lost per cycle under open sky. */
        public Builder openSkyDispersal(float fraction) {
            this.openSkyDispersal = fraction;
            return this;
        }

        /** Sets the share of the volume lost per cycle when it touches clean air. */
        public Builder airFade(float fraction) {
            this.airFade = fraction;
            return this;
        }

        /** Makes the gas evaporate. */
        public Builder evaporates(GasEvaporation evaporation) {
            this.evaporation = evaporation;
            return this;
        }

        /** Sets the share of the block needed to put out fire, or 0 for never. */
        public Builder smothers(float minRatio) {
            this.smotherRatio = minRatio;
            return this;
        }

        /** Sets the affected entities, by id or tag. Prefix an entry with {@code !} to exclude it. */
        public Builder entities(String... entities) {
            return entities(IdList.of(entities));
        }

        /** Adds an effect on entities that breathe the gas. */
        public Builder effect(GasEffect effect) {
            java.util.List<GasEffect> more = new java.util.ArrayList<>(effects);
            more.add(effect);
            return effects(more);
        }

        /** Overrides whether alarms and parrots treat the gas as dangerous. */
        public Builder dangerous(boolean dangerous) {
            this.dangerous = dangerous;
            return this;
        }

        /** Sets the world generation weights of sealed and open pockets. */
        public Builder pockets(int sealedWeight, int openWeight) {
            return pockets(GasPockets.of(sealedWeight, openWeight));
        }

        /** Sets the world generation settings. */
        public Builder pockets(GasPockets pockets) {
            this.pockets = java.util.Objects.requireNonNull(pockets);
            return this;
        }

        /** Sets how a caged parrot reacts to the gas. */
        public Builder bird(BirdReaction reaction) {
            this.birdReaction = java.util.Objects.requireNonNull(reaction);
            return this;
        }

        /** Builds the gas. */
        public GasType build() {
            return new GasType(this);
        }
    }
}
