package com.volatilelib.mod.core.platform;

import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.client.GasAssets;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.flag.FeatureFlagSet;
import net.neoforged.neoforge.event.AddPackFindersEvent;

/** Forge version of the gas resource pack. */
public final class GeneratedPack extends GasAssets {
    private static final PackLocationInfo LOCATION =
            new PackLocationInfo(ID, Component.literal("Gas models"), PackSource.BUILT_IN, Optional.empty());

    private GeneratedPack() {}

    @Override
    public PackLocationInfo location() {
        return LOCATION;
    }

    public static void onAddPacks(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES
                || VolatileApi.gases().isEmpty()) {
            return;
        }
        GeneratedPack assets = new GeneratedPack();
        Pack.ResourcesSupplier supplier = new Pack.ResourcesSupplier() {
            @Override
            public PackResources openPrimary(PackLocationInfo location) {
                return assets;
            }

            @Override
            public PackResources openFull(PackLocationInfo location, Pack.Metadata metadata) {
                return assets;
            }
        };
        Pack.Metadata info = new Pack.Metadata(
                Component.literal("Models of the registered gases"),
                PackCompatibility.COMPATIBLE,
                FeatureFlagSet.of(),
                List.of(),
                true);
        event.addRepositorySource(packs -> packs.accept(
                new Pack(LOCATION, supplier, info, new PackSelectionConfig(true, Pack.Position.BOTTOM, false))));
    }
}
