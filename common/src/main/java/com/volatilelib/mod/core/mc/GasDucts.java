package com.volatilelib.mod.core.mc;

import com.volatilelib.mod.api.GasDuct;
import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.sim.GasWorld;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** Caches the duct sides of each block state. */
final class GasDucts {
    static final int NOT_A_DUCT = -1;
    private static final int UNKNOWN = -2;
    private static final int ALL_SIDES = 63;

    /** Cleared when datapacks or tags change. */
    private static final Reference2IntOpenHashMap<BlockState> KNOWN = new Reference2IntOpenHashMap<>();

    static {
        KNOWN.defaultReturnValue(UNKNOWN);
    }

    private GasDucts() {}

    static void forgetKnown() {
        KNOWN.clear();
    }

    static int kind(BlockState state) {
        if (VolatileApi.ducts().isEmpty()) {
            return NOT_A_DUCT;
        }
        int known = KNOWN.getInt(state);
        if (known == UNKNOWN) {
            known = find(state);
            KNOWN.put(state, known);
        }
        return known;
    }

    private static int find(BlockState state) {
        List<GasDuct> ducts = VolatileApi.ducts().stream()
                .filter(duct -> duct.blocks().has(state))
                .toList();
        // Waterlogged ducts are full of water
        if (ducts.isEmpty() || !state.getFluidState().isEmpty()) {
            return NOT_A_DUCT;
        }
        int sides = 0;
        for (Direction side : Direction.values()) {
            if (ducts.stream().anyMatch(duct -> duct.isOpen(state, side))) {
                sides |= 1 << side.ordinal();
            }
        }
        return sides == 0 ? GasWorld.BLOCKED : sides == ALL_SIDES ? GasWorld.AIR : GasWorld.duct(sides);
    }
}
