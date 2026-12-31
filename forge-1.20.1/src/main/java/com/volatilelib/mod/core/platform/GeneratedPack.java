package com.volatilelib.mod.core.platform;

import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.client.GasAssets;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraftforge.event.AddPackFindersEvent;

/** Forge version of the gas resource pack. */
public final class GeneratedPack extends GasAssets {
    private static final int FORMAT = 15;

    private GeneratedPack() {}

    public static void onAddPacks(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES
                || VolatileApi.gases().isEmpty()) {
            return;
        }
        GeneratedPack assets = new GeneratedPack();
        Pack.Info info = new Pack.Info(
                Component.literal("Models of the registered gases"), FORMAT, FORMAT, FeatureFlagSet.of(), true);
        event.addRepositorySource(packs -> packs.accept(Pack.create(
                ID,
                Component.literal("Gas models"),
                true,
                id -> assets,
                info,
                PackType.CLIENT_RESOURCES,
                Pack.Position.BOTTOM,
                false,
                PackSource.BUILT_IN)));
    }
}
