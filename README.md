# Volatile

A gas physics library for Minecraft 1.20.1 (Forge) and 1.21.1 (NeoForge). Gases flow, rise, sink, mix, build up
pressure and burn. Add your own with Java, KubeJS or simple files.

- **Download:** [CurseForge](https://www.curseforge.com/minecraft/mc-mods/volatile-api)
- **Making gases with datapacks and KubeJS:** [Wiki](https://github.com/Snissac/volatile/wiki)
- **Bugs and suggestions:** [Issues](https://github.com/Snissac/volatile/issues)
- **Questions:** [Discord](https://discord.gg/g5FHyEmJHe)

## Using it in your mod

`build.gradle`

```gradle
repositories {
    maven {
        url = 'https://cursemaven.com'
        content { includeGroup('curse.maven') }
    }
}

dependencies {
    // Forge 1.20.1
    implementation fg.deobf('curse.maven:volatile-1906816:<file id>')
    // NeoForge 1.21.1
    implementation 'curse.maven:volatile-1906816:<file id>'
}
```

The file id is the number at the end of the address of each file on
[CurseForge](https://www.curseforge.com/minecraft/mc-mods/volatile-api/files).

Register a gas while your mod is being constructed. The gas block and the canister are created for you:

```java
public static final RegisteredGas SWAMP_GAS = VolatileApi.register(GasType.builder("mymod:swamp_gas")
        .name("Swamp Gas")
        .look(GasLook.of(0.55f, 0.65f, 0.25f, 0.4f))
        .density(0.7f)
        .unbreathable()
        .flammable()
        .canister()
        .build());
```

Make a block release it, in `data/mymod/gas_sources/mud.json`:

```json
{
  "gas": "mymod:swamp_gas",
  "block": "minecraft:mud",
  "volume": 1000
}
```

There is a complete addon for each loader in [examples](examples), with a gas, an item that detects it and a helmet that
protects from it. The [Java API](https://github.com/Snissac/volatile/wiki/Java-API) page covers tanks, pumps, events,
temperature and wind.

Only `com.volatilelib.mod.api` is public. Other packages can change in any version.

## Building

You need JDK 17 or 21 to start Gradle. It downloads the other one by itself.

```
./gradlew build
./gradlew :forge-1.20.1:runClient
./gradlew :neoforge-1.21.1:runClient
```

The jars are in `forge-1.20.1/build/libs` and `neoforge-1.21.1/build/libs`.

| Folder | What it has |
|---|---|
| `common` | The code, assets and tests shared by both loaders |
| `forge-1.20.1`, `neoforge-1.21.1` | What is different in each one |
| `examples` | An addon for each loader |
| `docs` | [How the simulation works](docs/architecture.md) |

To change the code, read [CONTRIBUTING.md](CONTRIBUTING.md).

## License

[MIT](LICENSE)
