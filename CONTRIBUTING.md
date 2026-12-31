# Contributing

Bug reports and suggestions go in the [issues](https://github.com/Snissac/volatile/issues).

## Pull requests

- Small fixes can go straight to a pull request. Every change is reviewed before it is merged.
- For new features or large changes, open an issue first, so we can agree on the approach before you spend time on it.
- You need to understand the code you send and be able to explain the technical reason for the change, with or without
  AI tools.
- Change one thing per pull request, and say how you tested it.

## Running

| Command | What it does |
|---|---|
| `./gradlew build` | Builds both loaders and the examples, and runs the tests |
| `./gradlew spotlessApply` | Formats the code. `build` fails if it isn't formatted |
| `./gradlew :forge-1.20.1:runClient` | Opens the game. Also `runServer`, and `:neoforge-1.21.1:` |
| `./gradlew :neoforge-1.21.1:benchmark` | Measures the simulation |

## Where the code goes

- Code that works on both loaders goes in `common`. It is compiled with each one, so it can only use what exists in both
  Minecraft versions.
- What is different goes in `forge-1.20.1` and `neoforge-1.21.1`, in classes with the same name. Most of them are in
  `core/platform`, and the code in `common` uses them without knowing the loader.
- [docs/architecture.md](docs/architecture.md) explains the simulation and the other packages.

## Rules

- **Don't break the public API.** Everything in `com.volatilelib.mod.api` is used by other mods. Add methods instead of
  changing or removing them. Types annotated with `@ApiStatus.Internal` are the exception.
- Document public members of the API with Javadoc. Other comments are only for what isn't clear from the code.
- `core/sim` can't use Minecraft classes, so that it can be tested without the game.
- Changes to the simulation need a test, and the benchmark results before and after.
