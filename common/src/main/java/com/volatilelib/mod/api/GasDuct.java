package com.volatilelib.mod.api;

import com.volatilelib.mod.gas.IdList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * A hollow block, such as a chimney or a pipe, that lets gas through some of its sides.
 *
 * <pre>{@code
 * GasDuct.vertical("#forge:chimneys")
 * GasDuct.sides(List.of(Direction.DOWN, Direction.NORTH), "mymod:elbow[facing=north]")
 * }</pre>
 *
 * <p>If several ducts match a block, their open sides are combined. Register with {@link VolatileApi#registerDuct}, or
 * with a datapack in {@code data/<mod>/gas_ducts}.
 *
 * @param blocks the blocks of the duct
 * @param open which sides are open
 * @param sides the open sides, for {@link Open#VERTICAL} and {@link Open#SIDES}
 */
public record GasDuct(IdList blocks, Open open, List<Direction> sides) {
    /** The open sides of a duct. */
    public enum Open {
        /** The top and bottom. */
        VERTICAL,

        /** Both ends of the {@code axis} property of the block. */
        AXIS,

        /** The sides whose property ({@code north}, {@code up} and so on) is true. */
        CONNECTED,

        /** A fixed list of sides. */
        SIDES
    }

    private static final List<Direction> UP_AND_DOWN = List.of(Direction.DOWN, Direction.UP);

    static GasDuct of(IdList blocks, Open open) {
        return new GasDuct(blocks, open, open == Open.VERTICAL ? UP_AND_DOWN : List.of());
    }

    static GasDuct of(IdList blocks, List<Direction> sides) {
        return new GasDuct(blocks, Open.SIDES, List.copyOf(sides));
    }

    /** Creates a duct open at the top and bottom. Takes block ids and tags, optionally with a state. */
    public static GasDuct vertical(String... blocks) {
        return of(IdList.ofBlocks(blocks), Open.VERTICAL);
    }

    /** Creates a duct open at both ends of the {@code axis} property of the block. */
    public static GasDuct axis(String... blocks) {
        return of(IdList.ofBlocks(blocks), Open.AXIS);
    }

    /**
     * Creates a duct open at its connected sides, from the {@code north}, {@code up} and similar properties of the
     * block.
     */
    public static GasDuct connected(String... blocks) {
        return of(IdList.ofBlocks(blocks), Open.CONNECTED);
    }

    /** Creates a duct open at the given sides. */
    public static GasDuct sides(List<Direction> sides, String... blocks) {
        return of(IdList.ofBlocks(blocks), sides);
    }

    /** Returns whether gas can go through this side of the block. */
    public boolean isOpen(BlockState state, Direction side) {
        return switch (open) {
            case VERTICAL, SIDES -> sides.contains(side);
            case AXIS -> side.getAxis().getName().equals(value(state, "axis"));
            case CONNECTED -> {
                String value = value(state, side.getName());
                yield value != null && !value.equals("none") && !value.equals("false");
            }
        };
    }

    private static String value(BlockState state, String property) {
        Property<?> found = state.getBlock().getStateDefinition().getProperty(property);
        return found == null ? null : name(state, found);
    }

    private static <T extends Comparable<T>> String name(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
