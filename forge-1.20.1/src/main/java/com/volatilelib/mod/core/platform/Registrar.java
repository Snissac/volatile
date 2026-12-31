package com.volatilelib.mod.core.platform;

import com.volatilelib.mod.Volatile;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;

/** Registers objects in one of the vanilla registries. */
public final class Registrar<T> {
    private final DeferredRegister<T> register;
    private final Set<String> names = new HashSet<>();

    public Registrar(ResourceKey<? extends Registry<T>> registry) {
        register = DeferredRegister.create(registry, Volatile.MODID);
    }

    /** Adds an object. The supplier can only be used after registration. */
    public <V extends T> Supplier<V> add(String name, Supplier<V> create) {
        names.add(name);
        return register.register(name, create);
    }

    public boolean has(String name) {
        return names.contains(name);
    }

    public void attach(IEventBus bus) {
        register.register(bus);
    }
}
