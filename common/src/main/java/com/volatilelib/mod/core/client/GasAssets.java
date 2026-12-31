package com.volatilelib.mod.core.client;

import com.volatilelib.mod.api.RegisteredGas;
import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.platform.Platform;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.resources.IoSupplier;

/**
 * A resource pack with the blockstates and canister models of all gases, generated in memory.
 *
 * <p>Files that exist in the assets of the mod are skipped, and resource packs can override the generated ones.
 */
public abstract class GasAssets implements PackResources {
    protected static final String ID = "volatile_lib_generated";

    private final Map<ResourceLocation, byte[]> files = new HashMap<>();

    protected GasAssets() {
        for (RegisteredGas gas : VolatileApi.gases()) {
            add(
                    gas.blockId().withPath(path -> "blockstates/" + path + ".json"),
                    "{\"variants\":{\"\":{\"model\":\"minecraft:block/air\"}}}");
            if (gas.hasCanister()) {
                add(
                        gas.canisterId().withPath(path -> "models/item/" + path + ".json"),
                        "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"minecraft:item/bucket\"}}");
            }
        }
    }

    private void add(ResourceLocation id, String json) {
        if (!Platform.hasAsset(id)) {
            files.put(id, json.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Override
    public IoSupplier<InputStream> getRootResource(String... path) {
        return null;
    }

    @Override
    public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
        byte[] file = type == PackType.CLIENT_RESOURCES ? files.get(id) : null;
        return file == null ? null : () -> new ByteArrayInputStream(file);
    }

    @Override
    public void listResources(PackType type, String namespace, String folder, ResourceOutput output) {
        if (type == PackType.CLIENT_RESOURCES) {
            files.forEach((id, file) -> {
                if (id.getNamespace().equals(namespace) && id.getPath().startsWith(folder + "/")) {
                    output.accept(id, () -> new ByteArrayInputStream(file));
                }
            });
        }
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES
                ? files.keySet().stream().map(ResourceLocation::getNamespace).collect(Collectors.toSet())
                : Set.of();
    }

    @Override
    public <T> T getMetadataSection(MetadataSectionSerializer<T> section) {
        return null;
    }

    @Override
    public String packId() {
        return ID;
    }

    @Override
    public void close() {}
}
