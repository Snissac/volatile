package com.volatilelib.mod.core.sim;

import com.volatilelib.mod.api.GasEvaporation;
import com.volatilelib.mod.api.GasLook;
import com.volatilelib.mod.api.GasType;
import java.util.List;

/** Gases for the tests, registered directly in {@link GasRegistry}. */
public final class TestGases {
    public static final GasType LIGHT = gas("light").density(0.6f).build();
    public static final GasType EXPLOSIVE = gas("explosive")
            .density(1.1f)
            .flammable()
            .explosive(1f)
            .cohesion(0.8f)
            .build();
    public static final GasType FLAMMABLE =
            gas("flammable").density(1.8f).flammable().build();
    public static final GasType HEAVY =
            gas("heavy").density(1.8f).unbreathable().filterable().build();
    public static final GasType POISON =
            gas("poison").density(1f).toxicity(0.6f).cohesion(0.9f).filterable().build();
    public static final GasType LETHAL =
            gas("lethal").invisible().density(1.8f).lethality(9f).build();

    /** Disappears quickly in clean air. */
    public static final GasType FADING =
            gas("fading").density(1f).airFade(1f / 32f).build();

    /** Thin gas that doesn't move and evaporates in warm air. */
    public static final GasType MIST = gas("mist")
            .look(GasLook.of(0.86f, 0.89f, 0.92f, 0.08f).fullAt(0.15f))
            .density(1f)
            .cohesion(1f)
            .evaporates(GasEvaporation.whenCooledLessThan(2f, 100f).orInWindAbove(1.8f))
            .build();

    static {
        for (GasType gas : List.of(LIGHT, EXPLOSIVE, FLAMMABLE, HEAVY, POISON, LETHAL, FADING, MIST)) {
            GasRegistry.register(gas.id(), gas);
        }
        GasRegistry.freeze();
    }

    private TestGases() {}

    private static GasType.Builder gas(String name) {
        return GasType.builder("test:" + name);
    }

    public static int id(GasType gas) {
        return GasRegistry.id(gas);
    }
}
