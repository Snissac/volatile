package com.volatilelib.mod.api;

import com.volatilelib.mod.core.sim.GasRegistry;
import com.volatilelib.mod.gas.IdList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * A block, fluid or fire that releases gas.
 *
 * <pre>{@code
 * GasSource.block("mymod:reactor").gas("mymod:steam").volume(300).celsius(120)
 * }</pre>
 *
 * <p>Volumes are per emission interval, which is 5 seconds by default. If several sources match a block, all of them
 * are used. Register with {@link VolatileApi#registerSource}, or with a datapack in {@code data/<mod>/gas_sources}.
 */
public final class GasSource {
    /** The kinds of source. */
    public enum Kind {
        /** A block. */
        BLOCK,

        /** A block while its {@code lit} property is true. */
        BURNER,

        /** A block while there is fire above or next to it. */
        FIRE,

        /** A fluid. */
        FLUID,

        /** The top block of the terrain or of trees. */
        SURFACE
    }

    /** Largest height of a surface layer, in blocks. */
    public static final int MAX_HEIGHT = 16;

    private final Kind kind;
    private final IdList from;
    private String gas = "";
    private IntSupplier volume = () -> 0;
    private IntSupplier heat = () -> 0;
    private boolean needsSky;
    private GasWhen when = GasWhen.ALWAYS;
    private float fill = 1f;
    private int height = 1;
    private float cover = 1f;
    private List<Day> days = List.of();
    private int gasId = -1;

    private GasSource(Kind kind, IdList from) {
        this.kind = kind;
        this.from = from;
    }

    static GasSource of(Kind kind, IdList from) {
        return new GasSource(kind, from);
    }

    private GasSource with(Consumer<GasSource> change) {
        GasSource copy = new GasSource(kind, from);
        copy.gas = gas;
        copy.volume = volume;
        copy.heat = heat;
        copy.needsSky = needsSky;
        copy.when = when;
        copy.fill = fill;
        copy.height = height;
        copy.cover = cover;
        copy.days = days;
        change.accept(copy);
        return copy;
    }

    /**
     * Creates a source for blocks, such as machines. Takes ids and tags, optionally with a state, such as
     * {@code mymod:reactor[active=true]}.
     */
    public static GasSource block(String... blocks) {
        return of(Kind.BLOCK, IdList.ofBlocks(blocks));
    }

    /** Creates a source for blocks that release gas while {@code lit}, such as furnaces and campfires. */
    public static GasSource burner(String... blocks) {
        return of(Kind.BURNER, IdList.ofBlocks(blocks));
    }

    /** Creates a source for blocks that release gas while burning. */
    public static GasSource fire(String... fuel) {
        return of(Kind.FIRE, IdList.ofBlocks(fuel));
    }

    /** Creates a source for fluids. The gas comes out of the surface, and larger lakes release more. */
    public static GasSource fluid(String... fluids) {
        return of(Kind.FLUID, IdList.of(fluids));
    }

    /**
     * Creates a source for common surface blocks, such as grass, leaves or water. The gas forms a layer around players.
     * See {@link #height(int)}, {@link #fill(float)} and {@link #cover(float)}.
     */
    public static GasSource surface(String... blocks) {
        return of(Kind.SURFACE, IdList.ofBlocks(blocks));
    }

    /** Sets the released gas. The name is resolved on use, so it may belong to another mod. */
    public GasSource gas(String gas) {
        return with(source -> source.gas = gas);
    }

    /** Sets the volume released per emission interval. 1000 fills a block. */
    public GasSource volume(int volume) {
        return volume(() -> volume);
    }

    /** Sets a volume that is read on every emission. */
    public GasSource volume(IntSupplier volume) {
        return with(source -> source.volume = volume);
    }

    /** Sets the temperature of the gas, in degrees Celsius. */
    public GasSource celsius(int celsius) {
        int degrees = Math.max(0, celsius - GasReading.AMBIENT_CELSIUS);
        return heat(() -> degrees);
    }

    /** Sets the degrees above ambient, read on every emission. */
    public GasSource heat(IntSupplier heat) {
        return with(source -> source.heat = heat);
    }

    /** Restricts the source to dimensions with a sky. Used for lava, which would otherwise fill the Nether. */
    public GasSource needsSky() {
        return with(source -> source.needsSky = true);
    }

    /** Sets the conditions of the source. */
    public GasSource when(GasWhen when) {
        return with(source -> source.when = when);
    }

    /**
     * Sets the share of the block that surface sources fill.
     *
     * <p>Gas with a cohesion of 1 stays in place up to 0.13. Above that it spreads.
     */
    public GasSource fill(float fill) {
        return with(source -> source.fill = fill);
    }

    /** Sets the height of the layer of surface sources, in blocks. */
    public GasSource height(int blocks) {
        return with(source -> source.height = Math.max(1, Math.min(MAX_HEIGHT, blocks)));
    }

    /**
     * Sets the share of the ground covered by surface sources. Below 1 the gas forms banks that change place every day.
     */
    public GasSource cover(float cover) {
        return with(source -> source.cover = cover);
    }

    /**
     * A variation of the source, picked at random each day.
     *
     * @param weight the weight on dry days
     * @param rainWeight the weight on days after rain
     * @param source the source to use on those days
     */
    public record Day(float weight, float rainWeight, GasSource source) {}

    /**
     * Adds a variation that is used on some days, such as a taller mist. {@code change} receives a copy of this source,
     * so call this method last.
     */
    public GasSource day(float weight, float rainWeight, UnaryOperator<GasSource> change) {
        if (!(weight >= 0f && rainWeight >= 0f)) {
            throw new IllegalArgumentException("Day weights cannot be negative: " + weight + ", " + rainWeight);
        }
        Day day = new Day(weight, rainWeight, change.apply(with(source -> source.days = List.of())));
        return with(source -> {
            source.days = new ArrayList<>(days);
            source.days.add(day);
        });
    }

    /** Returns the variations added with {@link #day}. */
    public List<Day> days() {
        return Collections.unmodifiableList(days);
    }

    /** Returns the source as it is on this day, or null if it is inactive. */
    @Nullable
    public GasSource today(long worldSeed, long dayTime, boolean afterRain) {
        double left = when.draw(worldSeed, dayTime, gas, afterRain);
        if (left < 0.0 || days.isEmpty()) {
            return left < 0.0 ? null : this;
        }
        double total = 0.0;
        for (Day day : days) {
            total += afterRain ? day.rainWeight() : day.weight();
        }
        left *= total;
        for (Day day : days) {
            left -= afterRain ? day.rainWeight() : day.weight();
            if (left < 0.0) {
                return day.source();
            }
        }
        return null;
    }

    /** Returns the kind of source. */
    public Kind kind() {
        return kind;
    }

    /** Returns the blocks or fluids that release the gas. */
    public IdList from() {
        return from;
    }

    /** Returns the name of the released gas. */
    public String gas() {
        return gas;
    }

    /** Returns the volume released per emission interval. */
    public int volume() {
        return volume.getAsInt();
    }

    /** Returns the degrees above ambient of the released gas. */
    public int heat() {
        return heat.getAsInt();
    }

    /** Returns whether it only works in dimensions with a sky. */
    public boolean onlyWithSky() {
        return needsSky;
    }

    /** Returns the conditions for the source to work. */
    public GasWhen when() {
        return when;
    }

    /** Returns the share of a block up to which the layer fills. */
    public float fill() {
        return fill;
    }

    /** Returns the height of the layer, in blocks. */
    public int height() {
        return height;
    }

    /** Returns the share of the ground that releases gas. */
    public float cover() {
        return cover;
    }

    /** Returns the numeric id of the gas, or 0 if it doesn't exist. */
    public int gasId() {
        if (gasId <= 0) {
            gasId = GasRegistry.id(gas);
        }
        return gasId;
    }
}
