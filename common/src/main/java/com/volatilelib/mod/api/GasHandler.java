package com.volatilelib.mod.api;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Something that holds gas: a block in the world ({@link VolatileApi#cell}), a {@link GasTank}, or a block or item of
 * another mod ({@link GasCapabilities}).
 *
 * <pre>{@code
 * GasHandler.move(VolatileApi.cell(level, front), tank, 100);
 * }</pre>
 *
 * <p>Server thread only. With {@code simulate}, nothing is changed.
 */
public interface GasHandler {
    /** Returns a copy of the stored gases, in no particular order. */
    List<GasStack> gases();

    /** Returns the volume at which it is full, without compressing the gas. */
    int volume();

    /** Returns the largest volume it can hold, with the gas compressed. */
    int capacity();

    /** Inserts gas and returns how much was accepted. */
    int insert(GasStack stack, boolean simulate);

    /** Extracts gas and returns what was extracted. */
    GasStack extract(GasBehavior gas, int amount, boolean simulate);

    /** Extracts from all gases, in proportion to their volume. */
    default List<GasStack> extract(int amount, boolean simulate) {
        List<GasStack> out = new ArrayList<>();
        for (GasStack share : share(gases(), amount)) {
            GasStack taken = extract(share.gas(), share.amount(), simulate);
            if (!taken.isEmpty()) {
                out.add(taken);
            }
        }
        return out;
    }

    /** Returns the total volume of all gases. */
    default int total() {
        long total = 0L;
        for (GasStack stack : gases()) {
            total += stack.amount();
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    /** Returns the pressure, where 1 is full and higher values are compressed. */
    default float pressure() {
        return total() / (float) volume();
    }

    /**
     * Moves up to {@code amount} between two handlers and returns how much was moved. Gases that the target refuses are
     * skipped.
     */
    static int move(GasHandler from, GasHandler to, int amount) {
        return move(from, to, amount, gas -> true);
    }

    /** Moves only the gases that match the filter. */
    static int move(GasHandler from, GasHandler to, int amount, Predicate<GasBehavior> filter) {
        List<GasStack> wanted = new ArrayList<>();
        for (GasStack stack : from.gases()) {
            if (filter.test(stack.gas()) && to.insert(stack, true) > 0) {
                wanted.add(stack);
            }
        }
        int moved = 0;
        for (GasStack share : share(wanted, amount)) {
            int fits = to.insert(from.extract(share.gas(), share.amount(), true), true);
            if (fits > 0) {
                moved += to.insert(from.extract(share.gas(), fits, false), false);
            }
        }
        return moved;
    }

    /** Splits {@code amount} between the gases by volume. The remainder of the division is not lost. */
    private static List<GasStack> share(List<GasStack> gases, int amount) {
        long rest = 0L;
        for (GasStack stack : gases) {
            rest += stack.amount();
        }
        long left = Math.max(0L, Math.min(amount, rest));
        List<GasStack> out = new ArrayList<>(gases.size());
        for (GasStack stack : gases) {
            int part = rest == 0L ? 0 : (int) (left * stack.amount() / rest);
            left -= part;
            rest -= stack.amount();
            if (part > 0) {
                out.add(stack.withAmount(part));
            }
        }
        return out;
    }
}
