package com.volatilelib.mod.api;

import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.sim.GasGrid;
import com.volatilelib.mod.core.sim.GasRegistry;
import com.volatilelib.mod.core.sim.GasSection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;

/** API queries that only depend on the simulation grid. */
final class GasReader {
    private GasReader() {}

    static GasReading read(GasGrid grid, int x, int y, int z) {
        GasSection section = grid.section(x, y, z);
        int first = section == null ? -1 : section.slot(x, y, z);
        if (first < 0) {
            return GasReading.CLEAN;
        }
        List<GasReading.Gas> gases = new ArrayList<>(2);
        long total = 0L;
        long heat = 0L;
        for (int s = first; s >= 0; s = section.next[s]) {
            gases.add(gas(section, s));
            total += section.amount[s];
            heat += (long) section.amount[s] * section.heat[s];
        }
        int celsius = GasReading.AMBIENT_CELSIUS + (total == 0L ? 0 : (int) (heat / total));
        return new GasReading(List.copyOf(gases), Math.max(1f, total / (float) GasProperties.maxAmount), celsius);
    }

    /** Returns how many degrees the gas of a cell adds to the air. */
    static float heat(GasGrid grid, int x, int y, int z) {
        GasSection section = grid.section(x, y, z);
        long total = 0L;
        long heat = 0L;
        for (int s = section == null ? -1 : section.slot(x, y, z); s >= 0; s = section.next[s]) {
            total += section.amount[s];
            heat += (long) section.amount[s] * section.heat[s];
        }
        return heat / (float) Math.max(GasProperties.maxAmount, total);
    }

    static Optional<GasHit> nearest(GasGrid grid, BlockPos center, int radius, Predicate<GasHit> condition) {
        return Optional.ofNullable(CellSearch.nearest(
                center.getX(),
                center.getY(),
                center.getZ(),
                radius,
                (sx, sy, sz) -> grid.section(sx << 4, sy << 4, sz << 4) != null,
                (x, y, z, distance) -> {
                    GasSection section = grid.section(x, y, z);
                    for (int s = section == null ? -1 : section.slot(x, y, z); s >= 0; s = section.next[s]) {
                        GasHit hit = new GasHit(new BlockPos(x, y, z), distance, gas(section, s));
                        if (condition.test(hit)) {
                            return hit;
                        }
                    }
                    return null;
                }));
    }

    /** Returns all gas between two corners. */
    static List<GasStack> sum(GasGrid grid, BlockPos from, BlockPos to) {
        int minX = Math.min(from.getX(), to.getX());
        int minY = Math.min(from.getY(), to.getY());
        int minZ = Math.min(from.getZ(), to.getZ());
        int maxX = Math.max(from.getX(), to.getX());
        int maxY = Math.max(from.getY(), to.getY());
        int maxZ = Math.max(from.getZ(), to.getZ());
        // Volume and volume * degrees of each gas
        Map<Integer, long[]> totals = new TreeMap<>();
        for (int sx = minX >> 4; sx <= maxX >> 4; sx++) {
            for (int sz = minZ >> 4; sz <= maxZ >> 4; sz++) {
                GasGrid.Column column = grid.columns.get(GasGrid.columnKey(sx, sz));
                if (column == null) {
                    continue;
                }
                for (GasSection section : column.sections.values()) {
                    for (int s = 0; s < section.count; s++) {
                        int cell = section.index[s] & 0xFFFF;
                        int x = sx << 4 | cell & 15;
                        int y = section.sy << 4 | cell >> 8 & 15;
                        int z = sz << 4 | cell >> 4 & 15;
                        long amount = section.amount[s] + section.pending[s];
                        if (amount > 0 && x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ) {
                            long[] total = totals.computeIfAbsent((int) section.gas[s], key -> new long[2]);
                            total[0] += amount;
                            total[1] += amount * section.heat[s];
                        }
                    }
                }
            }
        }
        List<GasStack> gases = new ArrayList<>(totals.size());
        totals.forEach((id, total) -> gases.add(new GasStack(
                GasRegistry.behavior(id),
                (int) Math.min(Integer.MAX_VALUE, total[0]),
                GasReading.AMBIENT_CELSIUS + (int) (total[1] / total[0]))));
        return gases;
    }

    private static GasReading.Gas gas(GasSection section, int s) {
        int id = section.gas[s];
        return new GasReading.Gas(
                id,
                GasRegistry.name(id),
                GasRegistry.behavior(id),
                section.amount[s] / (float) GasProperties.maxAmount,
                GasReading.AMBIENT_CELSIUS + section.heat[s]);
    }
}
