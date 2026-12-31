package com.volatilelib.mod.core.platform;

import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Data saved with the dimension. */
public abstract class WorldData extends SavedData {
    protected abstract void write(CompoundTag tag);

    protected static <T extends WorldData> T find(
            ServerLevel level, String name, Supplier<T> create, Function<CompoundTag, T> load) {
        return level.getDataStorage()
                .computeIfAbsent(new Factory<>(create, (tag, registries) -> load.apply(tag)), name);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        write(tag);
        return tag;
    }
}
