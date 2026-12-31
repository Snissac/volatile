package com.volatilelib.mod.core.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.volatilelib.mod.api.GasType;
import org.junit.jupiter.api.Test;

class GasRegistryTest {
    @Test
    void idsFollowTheNamesAndNotTheOrderOfArrival() {
        int base = GasRegistry.count();
        GasType late = GasType.builder("zeta:gas").build();
        GasType early = GasType.builder("alpha:gas").build();
        GasRegistry.register(late.id(), late);
        GasRegistry.register(early.id(), early);
        assertSame(late, GasRegistry.find("zeta:gas"));
        assertThrows(IllegalArgumentException.class, () -> GasRegistry.register("zeta:gas", late));
        GasRegistry.freeze();
        assertEquals(base, GasRegistry.id("alpha:gas"));
        assertEquals(base + 1, GasRegistry.id("zeta:gas"));
        assertThrows(IllegalStateException.class, () -> GasRegistry.register("beta:gas", early));
    }
}
