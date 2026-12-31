package com.volatilelib.mod.api;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.core.platform.Platform;
import com.volatilelib.mod.core.registry.EngineBlocks;
import com.volatilelib.mod.core.sim.GasRegistry;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;

/**
 * Loads the gases of a modpack from {@code config/volatile_lib/gases}.
 *
 * <pre>{@code
 * <gas>.json          creates a gas, or edits one created here with the same name
 * <mod>/<gas>.json    edits the gas of another mod
 * }</pre>
 *
 * <p>The files are read at launch, because blocks can't be registered later.
 */
@ApiStatus.Internal
public final class GasFiles {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern NAME = Pattern.compile("[a-z0-9_]+");

    /** Namespace of the gases created by files. */
    private static final String NAMESPACE = Volatile.MODID;

    private static Path folder;
    private static final List<RegisteredGas> CREATED = new ArrayList<>();

    /** Gases created or edited by files. Their ids are checked once the registries are filled. */
    private static final Map<String, GasType> TOUCHED = new TreeMap<>();

    private GasFiles() {}

    /** Sets the folder. The files are read later, in {@link #apply}. */
    public static void useFolder(Path path) {
        folder = path;
    }

    /** Called after all mods registered their gases, before the registry closes. */
    static void apply() {
        List<Path> files;
        try {
            Files.createDirectories(folder);
            try (Stream<Path> walk = Files.walk(folder, 2)) {
                files = walk.filter(file -> file.getFileName()
                                        .toString()
                                        .toLowerCase(Locale.ROOT)
                                        .endsWith(".json")
                                && Files.isRegularFile(file))
                        .sorted()
                        .toList();
            }
        } catch (IOException e) {
            LOGGER.error("Could not read the gas files in {}", folder, e);
            return;
        }
        for (Path path : files) {
            String file = folder.relativize(path).toString().replace('\\', '/');
            List<String> problems = new ArrayList<>();
            apply(file, path, problems);
            report(file, problems);
        }
    }

    private static void apply(String file, Path path, List<String> problems) {
        String shortName = file.substring(0, file.length() - ".json".length()).replace('/', ':');
        for (String part : shortName.split(":")) {
            if (!NAME.matcher(part).matches()) {
                problems.add("file ignored: the name can only have a-z, 0-9 and _");
                return;
            }
        }
        JsonObject json;
        try {
            json = GasJson.parse(Files.readString(path), problems);
        } catch (CharacterCodingException e) {
            problems.add("the file must be saved as UTF-8");
            json = new JsonObject();
        } catch (IOException e) {
            problems.add("could not read the file: " + e);
            json = new JsonObject();
        }
        boolean addon = shortName.indexOf(':') >= 0;
        String name = addon ? shortName : NAMESPACE + ":" + shortName;
        GasBehavior existing = GasRegistry.find(name);
        if (existing instanceof GasType type) {
            GasJson.edit(json, type, problems);
            TOUCHED.put(file, type);
            LOGGER.info("Gas {} edited by {}", name, file);
            return;
        }
        if (existing != null || addon) {
            problems.add(
                    existing == null
                            ? "file ignored: there is no gas '" + name + "'"
                            : "file ignored: the gas '" + name + "' cannot be edited");
            return;
        }
        if (EngineBlocks.BLOCKS.has(shortName)) {
            problems.add("file ignored: the name '" + shortName + "' is already used by a block");
            return;
        }
        GasType.Builder gas = GasType.builder(name).name(shortName).canister();
        GasJson.apply(json, gas, GasJson.Use.CREATE, problems);
        GasType type = gas.build();
        CREATED.add(GasRegistrar.add(name, type, type.hasCanister()));
        TOUCHED.put(file, type);
        LOGGER.info("Gas {} created from {}", name, file);
    }

    /** Logs ids that don't exist. Called during common setup. */
    public static void checkIds() {
        TOUCHED.forEach((file, gas) -> {
            List<String> problems = GasDataPacks.missing(gas);
            if (gas.fluid() != null && !GasFluids.exists(gas.fluid())) {
                problems.add("there is no fluid '" + gas.fluid() + "'");
            }
            report(file, problems);
        });
    }

    /** Returns the gases created by files. */
    public static List<RegisteredGas> created() {
        return List.copyOf(CREATED);
    }

    private static void report(String file, List<String> problems) {
        for (String problem : problems) {
            LOGGER.error("Gas file {}: {}", file, problem);
            Platform.warnOnTitleScreen("message.volatile_lib.gas_file", file, problem);
        }
    }
}
