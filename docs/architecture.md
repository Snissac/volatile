# How Volatile works

Gas isn't made of blocks. Each level has a grid with the volume of gas in each block position, and a simulation moves
that volume around. The world only sees the result: clients receive what changed and draw it.

This has three advantages. Moving gas causes no block updates and no chunk rebuilds, a position can have several gases
at once, and gas shares the space with thin blocks such as torches and flowers.

## Packages

| Package | What it does |
|---|---|
| `api` | The public API. Start at `VolatileApi` |
| `core/sim` | The simulation. Doesn't use Minecraft classes |
| `core/mc` | Connects the simulation to the level: blocks, sources, reactions, climate, effects and saving |
| `core/client` | Rendering, sounds and screen effects |
| `core/net` | Packets, all from the server to the client |
| `core/worldgen` | Gas pockets underground |
| `core/compat` | Create and Living Wind |
| `core/platform` | What is different between Forge and NeoForge |

## The grid

- 1000 of volume fills a block. More than that is gas under pressure.
- `GasGrid` has one column per chunk, and `GasSection` has the gas of a 16x16x16 section. Sections without gas don't
  exist.
- A section stores its gases in arrays, with one slot per gas in a cell. Slots of the same cell are linked.
- Each slot has a volume, a temperature above the air, and a counter of how long it has been at rest.

## A tick

`GasStore` is the gas of a level. On each server tick it:

1. Updates the walls of moving bodies, such as Create contraptions and Sable ships.
2. Every 5 ticks, moves the gas that is under open sky with the wind, if a mod provides wind.
3. Runs the normal cycle of some chunks. Each chunk runs every 5 ticks, and they are spread over those ticks.
4. Moves gas under pressure. This happens on every tick, but only in chunks that have some.
5. Pushes entities that are in a jet of gas.
6. Lets sources release gas, and gas react with blocks.
7. Sends the cells that changed to the players who see the chunk.

Only chunks that are loaded and ticking are simulated.

## The normal cycle

`GasSim` goes through the cells of a chunk. Each gas in a cell is processed separately, in this order:

1. If the cell was blocked, the gas moves out. If it is at the top of the world, it is removed.
2. The volume received since the last cycle is added.
3. Hot gas cools down (`GasHeat`).
4. Flammable gas may ignite, burn or explode (`GasFire`).
5. Mist evaporates (`GasLoss`).
6. The gas moves (`GasFlow`).
7. Gas under open sky or in contact with clean air may be lost (`GasLoss`).

Received volume waits for the next cycle of the cell. Without this, the same volume could cross many blocks in one
cycle, depending on the order of the cells.

A cell that doesn't change is processed less and less, down to once every 20 cycles. It goes back to normal when its
volume or a neighbor changes.

## How gas moves

**Up or down first.** The density of air is 1. Heavier gas falls and lighter gas rises, and the further from 1, the
faster. From 0.5 of difference on, it moves one block per cycle, which is 4 blocks per second. Heat makes gas lighter,
as in a real gas: `density * 300 / (300 + degrees above the air)`.

**Then to the sides.** What didn't fit there spreads to the neighbors until they are even. If there is a place up to 4
blocks away where the gas can keep falling, or rising, it goes there first. This is how gas finds holes and stairs.

**Against its density only when there is no other way.** If a cell has more than a block of gas and no side has space,
the rest goes back up, or down. This is how a room fills.

**Two gases trade places** when the next cell is full and the gas there is lighter than the one falling, or heavier than
the one rising. Each cell keeps its total.

**Thin gas joins the nearest cloud.** Below about 7% of a block, gas doesn't spread anymore. It joins the neighbor
with the most of the same gas. Otherwise clouds would become a wide layer of gas too thin to see.

Gas goes through thin blocks, and `GasWorld.kind` tells which blocks stop it. Ducts, such as chimneys, only have some
open sides.

## Pressure

A cell can have more gas than fits in a block. The excess goes to all neighbors with less, in any direction, without
looking at the density. It is shared by the difference between them, so gas leaves fast through a hole and slows down
as the room empties.

The strongest flows push entities and make a sound that depends on the pressure and on the shape of the opening.

## Heat, fire and wind

- **Heat** is mostly lost through sides without gas, so the inside of a cloud stays hot longer. It is shared to the
  sides and up, but not down. If it were, the cold gas on the ground would cool the whole column.
- **Fire** starts next to a flame, or when the gas is hot enough. Burning gas loses volume, places flames on top and
  ignites its neighbors. Explosive gas explodes instead, if the cell is concentrated enough. Up to 64 connected cells
  make one explosion, and the rest of the cloud burns.
- **Wind** moves whole cells, one block at a time, so clouds keep their shape. The cells at the front move first, to
  leave space for the next ones.

## Moving bodies

Blocks of a Sable ship or a Create contraption aren't where the player sees them. Their gas stays in the grid of the
level, and the body only blocks the cells that its walls cover on the screen. When it moves, `GasBodies` carries the
gas inside its rooms and pushes the gas in front of it. The total volume stays the same.

## On the client

The server doesn't send volumes, only how strong each gas looks, from 1 to 15. `GasVolumeRenderer` keeps them in a 3D
texture with one texel per block, and a shader follows the ray of each pixel through it, adding up the gas. There are
no faces or transparent blocks to sort.

The texture covers 112 blocks to each side and 48 up and down. Moving the camera only updates the sections that come
into range.

## Saving

Gas is saved with the chunk, under `volatile_lib_gas`. Gases are saved by name, so adding or removing mods doesn't mix
them up. Cells of a gas that no longer exists are discarded.

World generation can't use the grid, because the chunk isn't loaded yet. It places gas blocks, and each one becomes
gas in the grid on its first tick. `/setblock` and `/fill` work the same way.

## Changing the simulation

- It runs only on the server thread. Buffers and the current cell (`CurrentCell`) are reused, to avoid allocations.
- Volume can't appear or disappear. Everything that is lost goes through `CurrentCell.reportLoss` or
  `GasWorld.dissipated`, and the tests check the totals.
- `GasWorld` is everything the simulation knows about the world. The tests implement it with a small box, so they run
  without the game.
- `./gradlew :neoforge-1.21.1:benchmark` measures six scenes. Run it before and after your change, on the same
  computer.
