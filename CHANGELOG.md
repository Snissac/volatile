# Changelog

## 1.1.0
- First version for NeoForge 1.21.1.
- Create: moving contraptions hold gas like walls and their campfires leave smoke behind. Encased fans push gas and open pipes carry it.
- Sable (NeoForge 1.21.1): gas works on moving ships and planes. Closed cabins hold it, campfires and furnaces leave smoke behind, and fire on board lights flammable gas.
- Gas shows behind stained glass and ice.
- New `thickness` field, for smoke that blocks the view.
- New `volatile_lib:lights_gas` tag, to choose the blocks that light flammable gas.
- Java API: `VolatileApi.push` moves gas along a path, and `VolatileApi.blockCapacity` tells how much gas fills a block.
- The server and the players need the same version.

## 1.0.0
- First release.
- Gases that flow, rise, sink, mix, build up pressure, burn and explode.
- New gases from JSON files in `config/volatile_lib/gases`, with their own creative tab.
- Gas sources, gas reactions, chimneys and air temperature from datapacks and KubeJS.
- Gas pockets underground, with height, biome, size and pressure for each gas.
- Mist and other gases that only settle on low ground.
- Java API to register gases, read and release gas, and connect temperature and wind mods.
- Living Wind carries gas outdoors.
- `/volatile` and `/volatilevisual` commands.
