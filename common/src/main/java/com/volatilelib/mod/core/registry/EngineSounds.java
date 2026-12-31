package com.volatilelib.mod.core.registry;

import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.core.platform.Platform;
import com.volatilelib.mod.core.platform.Registrar;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;

/** Sounds of leaks, wind and explosions. */
public final class EngineSounds {
    public static final Registrar<SoundEvent> SOUNDS = new Registrar<>(Registries.SOUND_EVENT);

    public static final Supplier<SoundEvent> LEAK_BREEZE = fixed("gas.leak.breeze", 32f);
    public static final Supplier<SoundEvent> LEAK_WIND = fixed("gas.leak.wind", 40f);
    public static final Supplier<SoundEvent> LEAK_HISS = fixed("gas.leak.hiss", 40f);
    public static final Supplier<SoundEvent> LEAK_DECOMPRESSION = fixed("gas.leak.decompression", 64f);

    /** The variable range depends on the volume, and would be too short. */
    public static final Supplier<SoundEvent> EXPLOSION = fixed("gas.explosion", 96f);

    private static Supplier<SoundEvent> fixed(String name, float range) {
        return SOUNDS.add(name, () -> SoundEvent.createFixedRangeEvent(Platform.id(Volatile.MODID, name), range));
    }

    private EngineSounds() {}
}
