package com.volatilelib.mod.api;

import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.sim.GasGrid;
import com.volatilelib.mod.core.sim.GasRegistry;
import com.volatilelib.mod.core.sim.GasSection;
import com.volatilelib.mod.core.sim.GasWorld;
import java.util.ArrayList;
import java.util.List;

/** Gas handler of a block in the world. Solid blocks and unloaded chunks accept and return nothing. */
record GasCell(GasGrid grid, GasWorld world, int x, int y, int z, float maxPressure) implements GasHandler {
    boolean isOpen() {
        return GasWorld.holdsGas(world.kind(x, y, z));
    }

    @Override
    public List<GasStack> gases() {
        List<GasStack> gases = new ArrayList<>(2);
        GasSection section = isOpen() ? grid.section(x, y, z) : null;
        for (int s = section == null ? -1 : section.slot(x, y, z); s >= 0; s = section.next[s]) {
            int id = section.gas[s];
            int amount = grid.amountOf(x, y, z, id);
            if (amount > 0) {
                gases.add(stack(id, amount));
            }
        }
        return gases;
    }

    private GasStack stack(int id, int amount) {
        return new GasStack(GasRegistry.behavior(id), amount, GasReading.AMBIENT_CELSIUS + grid.heatOf(x, y, z, id));
    }

    @Override
    public int volume() {
        return GasProperties.maxAmount;
    }

    @Override
    public int capacity() {
        return (int) Math.min(Integer.MAX_VALUE, (double) volume() * maxPressure);
    }

    @Override
    public int insert(GasStack stack, boolean simulate) {
        int id = stack.isEmpty() ? 0 : GasRegistry.id(stack.gas());
        if (id == 0 || !isOpen()) {
            return 0;
        }
        int fits = Math.min(stack.amount(), capacity() - grid.cellTotal(x, y, z));
        if (fits <= 0) {
            return 0;
        }
        if (!simulate) {
            grid.give(
                    x,
                    y,
                    z,
                    id,
                    fits,
                    Math.max(0, Math.min(GasSection.MAX_HEAT, stack.celsius() - GasReading.AMBIENT_CELSIUS)));
        }
        return fits;
    }

    @Override
    public GasStack extract(GasBehavior gas, int amount, boolean simulate) {
        int id = GasRegistry.id(gas);
        int taken = id == 0 || !isOpen() ? 0 : Math.min(amount, grid.amountOf(x, y, z, id));
        if (taken <= 0) {
            return GasStack.EMPTY;
        }
        GasStack out = stack(id, taken);
        if (!simulate) {
            grid.take(x, y, z, id, taken);
        }
        return out;
    }
}
