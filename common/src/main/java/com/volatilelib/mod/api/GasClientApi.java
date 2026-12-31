package com.volatilelib.mod.api;

import com.volatilelib.mod.core.client.ClientGasGrid;
import com.volatilelib.mod.core.platform.Bodies;
import com.volatilelib.mod.core.sim.GasRegistry;
import com.volatilelib.mod.core.sim.GasSection;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * Client-side gas queries, for rendering, sounds and screens. This class must not be loaded on a dedicated server.
 *
 * <p>Game logic should use {@link VolatileApi} on the server.
 */
public final class GasClientApi {
    private GasClientApi() {}

    /** Returns the visible gases at this position, strongest first. */
    public static List<VisibleGas> gasesAt(BlockPos pos) {
        pos = Bodies.inWorld(Minecraft.getInstance().level, pos);
        return gasesAt(pos.getX(), pos.getY(), pos.getZ());
    }

    /** Returns the nearest gas that matches the condition. See {@link VolatileApi#nearestGas}. */
    public static Optional<VisibleGas.Hit> nearestGas(
            BlockPos center, int radius, Predicate<VisibleGas.Hit> condition) {
        VolatileApi.checkRadius(radius);
        center = Bodies.inWorld(Minecraft.getInstance().level, center);
        return Optional.ofNullable(CellSearch.nearest(
                center.getX(),
                center.getY(),
                center.getZ(),
                radius,
                (sx, sy, sz) -> ClientGasGrid.section(sx, sy, sz) != null,
                (x, y, z, distance) -> {
                    for (VisibleGas gas : gasesAt(x, y, z)) {
                        VisibleGas.Hit hit = new VisibleGas.Hit(new BlockPos(x, y, z), distance, gas);
                        if (condition.test(hit)) {
                            return hit;
                        }
                    }
                    return null;
                }));
    }

    private static List<VisibleGas> gasesAt(int x, int y, int z) {
        ClientGasGrid.Cells section = ClientGasGrid.section(x >> 4, y >> 4, z >> 4);
        int cell = GasSection.index(x, y, z);
        if (section == null || section.first[cell] == 0) {
            return List.of();
        }
        short[] others = section.others.get(cell);
        if (others == null) {
            return List.of(gas(section.first[cell]));
        }
        List<VisibleGas> gases = new ArrayList<>(1 + others.length);
        gases.add(gas(section.first[cell]));
        for (short other : others) {
            gases.add(gas(other));
        }
        return List.copyOf(gases);
    }

    private static VisibleGas gas(int value) {
        int id = ClientGasGrid.gasOf(value);
        return new VisibleGas(
                id, GasRegistry.name(id), GasRegistry.behavior(id), Math.round(ClientGasGrid.amountOf(value)));
    }
}
