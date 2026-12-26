# Strata 1.0.0

Slow geological erosion for Paper 26.3 servers. World generation stays vanilla; Strata treats the
generated world as a starting condition and keeps editing it. Rivers cut their beds and bend,
coasts round off, loose ground slumps to its angle of repose, and sediment settles into bars and
beaches near where it was eroded.

## Requirements

- **Paper 26.3** (compiled against `paper-api` `26.3.build.245-stable`)
- **JDK 25** to build
- **Maven** 3.10+

## Build

On the build machine `java` on `PATH` may not be JDK 25; the JDK sits flat in `D:\bin`:

```bash
cd "D:\ads\Old World\Villager Plugin\strata"
mvn -Dmaven.compiler.fork=true -Dmaven.compiler.executable=D:/bin/javac.exe clean package
```

Output: `target/strata-1.0.0.jar`. Copy it into the server's `plugins/` folder and restart.

`mvn test` runs the unit tests for the simulation and the stores (no server required). The
simulation itself lives in `dev.strata.sim` (`Grid`, `Hydro`, `Epoch`, `Cat`) and does not touch
the server, so the rules can be exercised headless.

`visualisation/coastal-60-epochs.html` is a step-through of 60 epochs of a real coastal tile,
produced from the current simulation classes. The
simulation itself lives in `dev.strata.sim` (`Grid`, `Hydro`, `Epoch`, `Cat`) and does not touch
the server, so the rules can be exercised headless.

`visualisation/coastal-60-epochs.html` is a step-through of 60 epochs of a real coastal tile,
produced from the current simulation classes.

## How it works

The clock works one square tile at a time: default 4×4 chunks plus a one-chunk margin that is read
for context but never edited. Each tile is read once into a height field, a number of **epochs** are
run over it, and only the blocks that actually differ are written back.

Each epoch:

1. **Drainage** — a priority-flood fill gives every cell a downstream neighbour and an upstream
   catchment size (D8). This is the river network.
2. **Hydraulic erosion** — stream beds cut down. A bed is a groove: ground rises on both sides of the
   flow direction, the catchment is above `river-threshold`, and the cell is not frozen. The cut
   material becomes suspended sediment.
3. **Meander migration** — where the channel bends, the outer bank is cut into the water and the
   inner point bar is raised back out of it. The channel shifts rather than only widening.
4. **Coastal erosion** — each epoch brings the wave in from the direction with the most open water
   against the shore. A shore column's rate grows with the run of open sea in front of it and with
   how soft its material is, so exposed headlands and sand retreat while rock and sheltered bays
   hold. A narrow river channel is not coast: it is left alone. A struck column is cut down to just
   below the water line and the sea moves in, so a cliff steps back one column at a time and a
   beach retreats into a new curve.
5. **Sediment** — eroded material travels downstream with the drainage and settles into coherent
   bars in shallow water near the channel rather than scattering across the floor.
6. **Slope relaxation** — loose material (sand 1:1, gravel 2:1, dirt 3:1) slumps downslope to its
   angle of repose. Stone holds its own cliffs. A cut bank collapses into a talus slope instead of
   a shaft. Slumping moves soil, not turf, so a sliding hillside never keeps its grass.

Grass never survives being uncovered: exposed soil shows dirt. Flooded ground keeps its material
under the water column; only grass dies to dirt. Erosion rates are drawn from smooth spatial noise
fields, so neighbouring cells move together and the result reads as geology rather than as
independent coin flips. Anything sitting on ground that erodes away (trunks, plants, cane) is
cleared with the columns above the old surface.

### The clock

The clock is a background process inside the server: it runs whether or not anyone is nearby, works
one tile per `epoch-seconds`, and only ever touches chunks that are already generated. With the
defaults (radius 16 chunks, tile 4 chunks, 20 s, 5 epochs per visit) a full sweep of the area around
spawn is 81 tiles ≈ 27 minutes, and each tile gets 5 epochs per sweep.

The clock keeps its place in `plugins/Strata/clock.txt` (cursor, sweep count, epoch counter and
totals), written after every tile, so a restart continues the sweep instead of starting over.

### Undo journal

Before a tile is written back, the original blocks of every column that erosion is about to change
are saved to `plugins/Strata/journal/<world>/<tileChunkX>_<tileChunkZ>.gz`. The first saved state of
a column wins, so the journal always holds the pre-Strata terrain. `/strata undo` restores the tile
you are in and `/strata undo all` restores every journaled tile in the world. Set
`undo-journal: false` to stop recording.

### Material classes

`STONE GRANITE ...` (all natural stone, deepslate, tuff, sandstone, terracotta, hardened clay) →
stone. `GRASS_BLOCK`, `DIRT`, `COARSE_DIRT`, `PODZOL`, `MUD`, `DIRT_PATH`, ... → soil.
`SAND`/`RED_SAND`, `GRAVEL`, `CLAY`, `SNOW_BLOCK`, `ICE` each have their own hardness and repose.
Anything else (`OTHER`, including player-built blocks such as planks or cobblestone) is never
eroded, and is not clonable as surface material.

### Protected regions

Admins can freeze a square of chunks with `/strata protect [radius]`, stored in
`plugins/Strata/protected.txt`. The clock skips every tile that overlaps a protected region, and
`/strata epoch` refuses a tile inside one. `/strata protected` lists them and `/strata unprotect`
clears them in the current world.

### Player builds

- `BlockPlaceEvent` (and piston / bucket placements) records the column (world + x,z) in
  `plugins/Strata/authored.txt`; each new column is appended immediately.
- Columns with an authored block are *frozen*: they are skipped as sources and targets by every
  process, so builds are never eroded out from under their owners. The frozen column still counts
  as ground for its neighbours.
- If support is removed elsewhere and a player's structure ends up floating, it stays floating — the
  same as vanilla Minecraft when you remove the ground under a stone tower.
- Set `respect-player-blocks: false` to let erosion touch player-placed columns.

## Configuration (`plugins/Strata/config.yml`)

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Run the clock at all |
| `tile-chunks` | `4` | Width of one working tile in chunks (1–8) |
| `epoch-seconds` | `20` | Real seconds between tiles (at least 5) |
| `epochs-per-visit` | `5` | Epochs run on a tile each visit (1–200) |
| `radius-chunks` | `16` | How far from the world spawn the clock wanders |
| `erosion-strength` | `1.0` | Global multiplier on per-epoch rates |
| `hydraulic-strength` | `1.0` | Per-process multiplier for stream bed incision |
| `meander-strength` | `1.0` | Per-process multiplier for bend migration |
| `coastal-strength` | `1.0` | Per-process multiplier for coastal retreat |
| `river-threshold` | `30.0` | Upstream catchment needed before a stream cuts |
| `hydraulic` | `true` | River bed incision |
| `meander` | `true` | Bend migration |
| `coastal` | `true` | Wave erosion at open water's edge |
| `slope-relaxation` | `true` | Loose ground slumps to its repose angle |
| `max-slope-moves` | `400` | Cap on slumping blocks per tile per epoch |
| `respect-player-blocks` | `true` | Freeze columns with player-placed blocks |
| `undo-journal` | `true` | Save original columns before editing so `/strata undo` works |
| `worlds` | `[]` | Worlds to run in; empty = all normal overworlds |
| `bridge.protect-territory` | `true` | Freeze claimed settlement chunks |
| `bridge.protect-structures` | `true` | Freeze published structure/farmland boxes |

## Commands

`/strata` (aliases `/geo`, `/geology`) — permission `strata.admin` (OP). Strata is a background
plugin: command output is written to the server console (plugin log), nothing is sent to a player's
chat.

| Command | Effect |
|---|---|
| `/strata` / `/strata status` | Clock state, sweep position, last tile, speeds, counters |
| `/strata epoch [n]` | Run `n` epochs now on the tile you stand in (default `epochs-per-visit`); refuses a protected tile |
| `/strata inspect [x z]` | Surface, water and protection of a column (yours, or the given coordinates) |
| `/strata set <key> <value>` | Change any config key live (writes `config.yml` and reloads) |
| `/strata protect [radius]` | Protect a square of chunks around you (default radius 2 chunks) |
| `/strata unprotect` | Clear protected regions in your world |
| `/strata protected` | List protected regions |
| `/strata undo [radius\|all]` | Restore journaled tiles to their pre-Strata blocks |
| `/strata journal` | How many tiles and columns can be restored in your world |
| `/strata bridge` | Settlement-claim bridge status (territory / structures / farmland) |
| `/strata pause` / `resume` | Pause or resume the clock |
| `/strata reload` | Re-read `config.yml` |
| `/strata help` | Command list |

`/strata set` accepts: `enabled`, `tile-chunks`, `epoch-seconds`, `epochs-per-visit`,
`radius-chunks`, `erosion-strength`, `hydraulic`, `meander`, `coastal`, `slope-relaxation`,
`hydraulic-strength`, `meander-strength`, `coastal-strength`, `river-threshold`, `max-slope-moves`,
`respect-player-blocks`, `undo-journal`. Tabbing completes keys and booleans.

## Data files (`plugins/Strata/`)

| File | Contents |
|---|---|
| `config.yml` | Settings above |
| `authored.txt` | Columns with player-placed blocks (`world x z` per line) |
| `protected.txt` | Admin-protected chunk squares (`world chunkX chunkZ radius`) |
| `clock.txt` | Persisted clock cursor, sweeps, epoch counter and totals |
| `journal/<world>/<cx>_<cz>.gz` | Original blocks of changed columns for `/strata undo` |

## Bridge (PolityCraft)

Strata exposes `dev.strata.bridge.TerrainChangedEvent` plus a registered `TerrainListener` callback
for every tile pass, and accepts settlement claims with `StrataPlugin#publishClaims(source,
payload)`. Claimed territory chunks and structure/farmland boxes are frozen exactly like
player-placed columns and counted as `protectedColumns=` in the tile log. `/strata bridge` shows
the claim summary; `/strata inspect <x> <z>` shows which rule protects a column. See `BRIDGE.md`
in the parent project for the full contract.

## Notes

- Vanilla water does not get block updates from Strata, so meander-cut channels hold their water
  without flowing back. When a player later disturbs an edge, vanilla physics takes over from there.
- Sediment and water columns are changed through `Block#setBlockData(data, false)`; falling-block
  entities are not used.
- The simulation is deterministic per tile: same grid, same epoch counter, same result.
