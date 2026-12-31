# Examples

The same addon for each loader. It adds:

- a gas that rises and burns, with its canister (`GasAddon`);
- mud that releases it, and cobblestone that turns mossy in contact with it (`data/gasaddon`);
- an item that finds the nearest flammable gas (`GasDetectorItem`);
- a protection: the turtle helmet blocks gases that can be filtered (`GasAddon`).

```
./gradlew :examples:forge-1.20.1:runClient
./gradlew :examples:neoforge-1.21.1:runClient
```

To start your own mod from it, copy the folder of your loader. The comments in `build.gradle` tell what to change there.
